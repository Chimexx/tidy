package com.chimezie.tidy.core

import com.chimezie.tidy.core.browse.Split
import com.chimezie.tidy.core.browse.Tab
import com.chimezie.tidy.core.browse.Tabs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SplitTest {
    private val tabs = Tabs(listOf(Tab(1, "/a"), Tab(2, "/b"), Tab(3, "/c")), 0)
    private val split = Split(1, 2)

    @Test fun switchingHalvesKeepsBoth() = assertEquals(split, split.after(tabs.select(1), was = 1))
    @Test fun anotherTabTakesTheHalfInUse() {
        assertEquals(Split(3, 2), split.after(tabs.select(2), was = 1))
        assertEquals(Split(1, 3), split.after(tabs.select(2), was = 2))
    }
    @Test fun closingAHalfEndsIt() {
        assertNull(split.after(tabs.close(0, "/"), was = 1))
        assertNull(split.after(tabs.close(1, "/"), was = 1))
        assertNull(split.after(tabs.closeAll("/"), was = 1))
    }
    @Test fun closingAnotherTabKeepsIt() = assertEquals(split, split.after(tabs.close(2, "/"), was = 1))
}
