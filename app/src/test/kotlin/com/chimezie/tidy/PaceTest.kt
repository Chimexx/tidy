package com.chimezie.tidy

import com.chimezie.tidy.browse.Moving
import com.chimezie.tidy.browse.Pace
import com.chimezie.tidy.core.browse.Op
import org.junit.Assert.*
import org.junit.Test

class PaceTest {
    private var time = 0L
    private val pace = Pace { time }
    private fun at(done: Long, paused: Boolean = false) = Moving(Op.COPY, "film.mp4", "Movies", "/Movies", done, 1_000, null, 0, paused, 0, null, false)

    @Test fun thePanelIsToldOnlyWhenThereIsSomethingNewToSee() {
        assertTrue(pace.due(at(100))); time = 1_000; assertFalse("still 10%", pace.due(at(104)))
        time = 2_000; assertTrue("11%", pace.due(at(110)))
        time = 6_900; assertFalse(pace.due(at(111))); time = 7_100; assertTrue("the time left had gone stale", pace.due(at(112)))
    }

    @Test fun aPausedCopyIsToldOnce() {
        pace.due(at(100)); assertTrue(pace.due(at(100, paused = true)))
        for (s in 1..60) { time = s * 1_000L; assertFalse(pace.due(at(100, paused = true))) }
        assertTrue("carrying on", pace.due(at(100)))
    }
}
