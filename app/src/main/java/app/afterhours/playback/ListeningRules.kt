package app.afterhours.playback

/** Pure policy: threshold is based on covered audio, never on seek distance. */
object ListeningRules {
    fun threshold(durationMs: Long): Long = if (durationMs <= 0) Long.MAX_VALUE else maxOf(durationMs / 2, 30_000).coerceAtMost(durationMs)
    fun validAdvance(previous: Long, current: Long, elapsed: Long, playing: Boolean): Long {
        if (!playing || elapsed <= 0 || elapsed > 5_000) return 0
        val advance = current - previous
        return if (advance in 1..(elapsed + 400)) minOf(advance, elapsed) else 0
    }
}

/** Sorted disjoint coverage survives process recreation; overlaps cannot farm plays. */
class ListeningCoverage(encoded: String = "") {
    private val intervals = mutableListOf<LongRange>()
    init { encoded.split(';').filter { it.contains(':') }.forEach { s ->
        val v=s.split(':'); val a=v[0].toLongOrNull(); val b=v.getOrNull(1)?.toLongOrNull()
        if(a != null && b != null && a >= 0 && b > a) add(a,b)
    } }
    fun add(start: Long, endExclusive: Long) {
        if(endExclusive <= start || start < 0) return
        var a=start; var b=endExclusive
        val iterator=intervals.iterator()
        while(iterator.hasNext()) { val r=iterator.next()
            if(r.last+1 >= a && r.first <= b) { a=minOf(a,r.first); b=maxOf(b,r.last+1); iterator.remove() }
        }
        intervals.add(a until b); intervals.sortBy { it.first }
    }
    val covered: Long get() = intervals.sumOf { it.last-it.first+1 }
    fun encode(): String = intervals.joinToString(";") { "${it.first}:${it.last+1}" }
}
