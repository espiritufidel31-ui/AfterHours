package app.afterhours.playback

import android.os.SystemClock
import androidx.room.withTransaction
import app.afterhours.AppGraph
import app.afterhours.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.time.*
import java.util.UUID

/** Service-owned actor. UI lifetime, screen locks, and recomposition cannot create plays. */
class PlaybackLedger(private val graph:AppGraph) {
    private sealed interface Op {
        data class Begin(val id:String,val newReplay:Boolean,val online:Boolean):Op
        data class Sample(val position:Long,val duration:Long,val playing:Boolean,val online:Boolean,val now:Long=System.currentTimeMillis(),val monotonic:Long=SystemClock.elapsedRealtime()):Op
        data class Clear(val done:CompletableDeferred<Unit>):Op
    }
    private val ops=Channel<Op>(Channel.UNLIMITED)
    private var attempt:AttemptEntity?=null
    private var coverage=ListeningCoverage()
    private var session:SessionEntity?=null
    private var last:Op.Sample?=null
    private var evaluationAt=0L
    private val job=graph.scope.launch {
        for(op in ops) try {
            when(op) {
                is Op.Begin -> begin(op)
                is Op.Sample -> sample(op)
                is Op.Clear -> { attempt?.let { graph.dao.putAttempt(it.copy(ended=true)) }; attempt=null; session=null; last=null; op.done.complete(Unit) }
            }
        } catch(e:Exception) { android.util.Log.e("AfterHoursLedger","Could not persist listening progress",e) }
    }
    fun begin(id:String,newReplay:Boolean,online:Boolean) { ops.trySend(Op.Begin(id,newReplay,online)) }
    fun sample(position:Long,duration:Long,playing:Boolean,online:Boolean) { ops.trySend(Op.Sample(position,duration,playing,online)) }
    suspend fun clear() { val done=CompletableDeferred<Unit>(); ops.send(Op.Clear(done)); done.await() }
    fun finish() { ops.close() } // Actor drains pending events, including the last tick.

    private suspend fun begin(op:Op.Begin) {
        if(attempt?.trackId==op.id && !op.newReplay) { last=null; return }
        attempt?.let { graph.dao.putAttempt(it.copy(ended=true)) }
        val track=graph.dao.track(op.id) ?: return
        if(!track.playable) { attempt=null; last=null; return }
        val now=System.currentTimeMillis()
        val previous=graph.dao.lastSession()
        session=previous?.takeIf { now-it.lastActiveAt in 0..30*60_000 } ?: SessionEntity(UUID.randomUUID().toString(),now,now)
        graph.dao.putSession(session!!)
        val existing=if(op.newReplay) null else graph.dao.unfinished(op.id)
        val time=ZonedDateTime.now()
        attempt=existing?.copy(sessionId=session!!.id) ?: AttemptEntity(UUID.randomUUID().toString(),track.id,track.title,track.artist,session!!.id,now,durationMs=track.durationMs,offline=!op.online,day=time.toLocalDate().toString(),hour=time.hour,weekend=time.dayOfWeek in listOf(DayOfWeek.SATURDAY,DayOfWeek.SUNDAY))
        coverage=ListeningCoverage(attempt!!.ranges)
        graph.dao.putAttempt(attempt!!)
        last=null
    }
    private suspend fun sample(op:Op.Sample) {
        var a=attempt ?: return
        val previous=last
        last=if(previous?.playing==false && op.playing && op.position in 0..150 && coverage.covered==0L) op.copy(position=0) else op
        val oldOffline=a.offline
        val oldDuration=a.durationMs
        a=a.copy(durationMs=op.duration.takeIf { it>0 } ?: a.durationMs,offline=if(a.completed) a.offline else a.offline && !op.online)
        attempt=a
        if(previous==null) { graph.dao.putAttempt(a); return }
        // A pause/end event can close a genuinely advancing interval. The preceding state
        // must have been playing; position and monotonic deltas still reject seeks/stalls.
        val heard=ListeningRules.validAdvance(previous.position,op.position,op.monotonic-previous.monotonic,previous.playing)
        if(heard<=0) { if(a.offline!=oldOffline || a.durationMs!=oldDuration) graph.dao.putAttempt(a); return }
        coverage.add(previous.position,op.position)
        val completed=!a.completed && coverage.covered>=ListeningRules.threshold(a.durationMs)
        val time=Instant.ofEpochMilli(op.now).atZone(ZoneId.systemDefault())
        // Award time categories at qualification, rather than at the initial tap.
        a=a.copy(listenedMs=a.listenedMs+heard,ranges=coverage.encode(),completed=a.completed || completed,
            day=if(completed) time.toLocalDate().toString() else a.day,hour=if(completed) time.hour else a.hour,
            weekend=if(completed) time.dayOfWeek==DayOfWeek.SATURDAY || time.dayOfWeek==DayOfWeek.SUNDAY else a.weekend)
        var s=session ?: return
        if(op.now-s.lastActiveAt>30*60_000) s=SessionEntity(UUID.randomUUID().toString(),op.now,op.now)
        s=s.copy(lastActiveAt=op.now,listenedMs=s.listenedMs+heard,plays=s.plays+if(completed) 1 else 0)
        a=a.copy(sessionId=s.id)
        val day=time.toLocalDate().toString()
        val key="$day:${time.hour}:${!op.online}"
        graph.db.withTransaction {
            val bucket=graph.dao.bucket(key)
            graph.dao.putBucket(ListeningBucket(key,day,time.hour,!op.online,(bucket?.listenedMs ?: 0)+heard))
            graph.dao.putAttempt(a); graph.dao.putSession(s)
        }
        attempt=a; session=s
        if(completed || op.now-evaluationAt>=15_000) { graph.achievements.evaluate(); evaluationAt=op.now }
    }
}
