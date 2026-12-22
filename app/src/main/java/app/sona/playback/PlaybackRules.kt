package app.sona.playback

import kotlin.random.Random

/** Custom session command the service broadcasts to connected controllers when it handles a bad file. */
const val ACTION_PLAYBACK_ERROR = "app.sona.PLAYBACK_ERROR"
const val EXTRA_FAILED_TITLE = "title"
/** true = the service gave up (no more skipping); false = it skipped on to the next song. */
const val EXTRA_STOPPED = "stopped"

/**
 * How many unplayable files in a row the service skips before it gives up. A song that starts
 * playing ([onReady]) or a freshly set queue / a user navigation ([reset]) restores the budget.
 */
class ErrorSkipPolicy(private val maxConsecutive: Int = 3) {
    private var consecutive = 0

    /** A song failed. Returns true to skip to the next one, false to stop. */
    fun onError(hasNext: Boolean): Boolean {
        consecutive++
        return consecutive < maxConsecutive && hasNext
    }

    fun onReady() { consecutive = 0 }
    fun reset() { consecutive = 0 }
}

/**
 * Shuffle order that plays EVERY item once: [first] comes first, all others follow in random
 * order. ExoPlayer's own random order plays only the items after the current one in it, so
 * "shuffle all" from a random start would end early and skip about half the queue.
 */
fun shuffleOrderStartingAt(count: Int, first: Int, random: Random = Random.Default): IntArray {
    if (count <= 0) return IntArray(0)
    val head = first.coerceIn(0, count - 1)
    val rest = (0 until count).filter { it != head }.shuffled(random)
    return IntArray(count) { if (it == 0) head else rest[it - 1] }
}
