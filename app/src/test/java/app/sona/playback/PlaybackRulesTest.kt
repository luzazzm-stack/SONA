package app.sona.playback

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRulesTest {

    @Test fun skipsTwiceThenGivesUp() {
        val p = ErrorSkipPolicy(3)
        assertTrue(p.onError(hasNext = true))
        assertTrue(p.onError(hasNext = true))
        assertFalse(p.onError(hasNext = true)) // third in a row: stop
    }

    @Test fun stopsWhenThereIsNothingNext() {
        assertFalse(ErrorSkipPolicy(3).onError(hasNext = false))
    }

    @Test fun readyOrResetRestoresTheBudget() {
        val p = ErrorSkipPolicy(3)
        p.onError(true); p.onError(true)
        p.onReady()
        assertTrue(p.onError(true))
        p.onError(true)
        p.reset()
        assertTrue(p.onError(true))
    }

    @Test fun shuffleOrderStartsAtGivenItemAndCoversEveryItemOnce() {
        for (seed in 0 until 20) {
            val order = shuffleOrderStartingAt(200, 150, Random(seed))
            assertEquals(150, order[0])
            assertEquals((0 until 200).toList(), order.sorted())
        }
    }

    @Test fun shuffleOrderEdgeCases() {
        assertEquals(0, shuffleOrderStartingAt(0, 0).size)
        assertEquals(listOf(0), shuffleOrderStartingAt(1, 0).toList())
        assertEquals(4, shuffleOrderStartingAt(5, 99)[0]) // out-of-range start is clamped
        assertEquals(5, shuffleOrderStartingAt(5, 99).size)
    }
}
