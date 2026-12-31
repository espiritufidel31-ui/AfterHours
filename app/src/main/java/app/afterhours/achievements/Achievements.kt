package app.afterhours.achievements

import app.afterhours.data.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow

data class Achievement(val id: String, val title: String, val description: String, val target: Long, val rarity: String, val icon: String, val value: (Counters)->Long)
object AchievementCatalog {
    private val milestones=listOf(1L to "First Note",10L to "Getting Started",50L to "Music Explorer",100L to "Rhythm Rookie",250L to "Sound Wanderer",500L to "Playlist Warrior",1000L to "Certified Music Addict",2500L to "Midnight Listener",5000L to "Sound Legend",10000L to "Eternal Echo",25000L to "Beyond the Noise",50000L to "The Sound Never Dies")
    val all: List<Achievement> = milestones.map { (n,title)-> Achievement("plays_$n",title,"Complete ${"%,d".format(n)} song plays",n,when { n>=10000->"Legendary"; n>=1000->"Epic"; n>=100->"Rare"; else->"Common" },"♪") { it.total } } + listOf(
        Achievement("night","Night Owl","Complete 50 plays between midnight and 5 AM",50,"Rare","☾") { it.night },
        Achievement("repeat","On Repeat","Complete 20 plays of the same song",20,"Common","↻") { it.maxSong },
        Achievement("loyal","Loyal Listener","Complete 100 plays by one artist",100,"Rare","♡") { it.maxArtist },
        Achievement("marathon","Marathon Mode","Listen for 5 cumulative hours",5*3600_000L,"Rare","◷") { it.timeMs },
        Achievement("weekend","Weekend Warrior","Complete 100 plays on weekends",100,"Rare","✦") { it.weekend },
        Achievement("collector","Collector","Keep 100 songs in your library",100,"Rare","▣") { it.library },
        Achievement("architect","Playlist Architect","Create 10 playlists",10,"Common","≡") { it.playlists },
        Achievement("survivor","Offline Survivor","Complete 100 plays without internet throughout the attempt",100,"Epic","↧") { it.offline },
        Achievement("one_more","One More Song","Complete 25 plays in one session",25,"Rare","＋") { it.maxSessionPlays },
        Achievement("thousand","The Thousandth Hour","Listen for 1,000 cumulative hours",1000*3600_000L,"Legendary","∞") { it.timeMs }
    )
}
class AchievementEngine(private val dao: MusicDao) {
    val events=MutableSharedFlow<Achievement>(extraBufferCapacity=24,onBufferOverflow=BufferOverflow.DROP_OLDEST)
    suspend fun counters(): Counters {
        val t=dao.totalsOnce()
        return Counters(t.plays,t.night,t.weekend,t.offline,dao.maxSong(),dao.maxArtist(),dao.timeOnce(),dao.maxSessionPlays(),dao.libraryCount(),dao.playlistCount())
    }
    suspend fun evaluate(): Counters {
        val c=counters()
        AchievementCatalog.all.filter { it.value(c)>=it.target }.forEach { a ->
            if(dao.unlock(UnlockEntity(a.id)) != -1L) events.tryEmit(a)
        }
        return c
    }
}
