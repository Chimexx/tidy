package com.chimezie.tidy

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chimezie.tidy.browse.Finished
import com.chimezie.tidy.browse.Notices
import com.chimezie.tidy.core.browse.End
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.core.browse.Outcome
import com.chimezie.tidy.core.browse.Request
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NoticesTest {
    private val c = ApplicationProvider.getApplicationContext<Context>()
    private val shown get() = c.getSystemService(NotificationManager::class.java).activeNotifications.map { it.id }
    private val done = Finished(Request(Op.COPY, listOf("/a.txt"), "/Movies"), "a.txt", "Movies", Outcome(null, listOf(File("/a.txt") to File("/Movies/a.txt")), emptyList(), End.DONE, emptyList()), null, false, false)

    @Before @After fun reset() { Notices.working = false; Notices.opened(c); Notices.closed() }

    @Test fun oneEntryIsLeftAndOpeningTidyClearsIt() {
        Notices.finished(c, done); Notices.finished(c, done); assertEquals(listOf(Notices.MOVING), shown)
        Notices.opened(c); assertEquals(emptyList<Int>(), shown)
    }

    @Test fun nothingIsLeftWhileTidyIsOpen() { Notices.opened(c); Notices.finished(c, done); assertEquals(emptyList<Int>(), shown); assertNull(Notices.last) }

    @Test fun whileTheServiceRunsItLeavesTheResultItself() { Notices.working = true; Notices.finished(c, done); assertEquals(emptyList<Int>(), shown); assertNotNull(Notices.last) }
}
