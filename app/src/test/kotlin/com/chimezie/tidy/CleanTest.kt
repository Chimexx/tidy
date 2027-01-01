package com.chimezie.tidy

import com.chimezie.tidy.clean.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CleanTest {
    private class FakeReach(start: Link) : Reach {
        override val link = MutableStateFlow(start)
        var works = true; var cleared = 0; var wait: CompletableDeferred<Unit>? = null; var onClear = {}; var onAllow = { true }
        override fun check() {}
        override fun ask() { link.value = Link.READY }
        override suspend fun clearCaches(): Boolean { wait?.await(); cleared++; if (works) onClear(); return works }
        override suspend fun allowSizes() = onAllow()
    }
    private class FakeCaches(var apps: List<AppCache>, var allowed: Boolean = true) : Caches {
        var reads = 0
        override fun allowed() = allowed
        override fun room() = Room(1_000, 1_000 - 300 - apps.sumOf { it.bytes })
        override fun read(stop: () -> Boolean, seen: (Float, Long) -> Unit): List<AppCache> { reads++; seen(1f, apps.sumOf { it.bytes }); return apps }
    }

    private val reach = FakeReach(Link.READY)
    private val caches = FakeCaches(listOf(AppCache("a", "A", 300), AppCache("b", "B", 100)))
    private var time = 1_000L
    private val model by lazy { CleanModel(reach, caches, Dispatchers.Unconfined, { time }, 0) }
    private val now get() = model.ui.value

    @Test fun openingLooksAndAddsUp() {
        model.opened()
        assertEquals(Stage.RESULTS, now.stage); assertEquals(400, now.caches); assertEquals(700, now.room.used)
    }

    @Test fun whatIsShownAsFreedIsWhatWasFreed() {
        // One app makes some of its cache again straight away.
        reach.onClear = { caches.apps = listOf(AppCache("b", "B", 30)) }
        model.opened(); model.clear()
        assertEquals(Stage.DONE, now.stage); assertEquals(370, now.freed); assertEquals(700, now.was.used); assertEquals(330, now.room.used)
        model.finish(); assertEquals(Stage.RESULTS, now.stage); assertEquals(30, now.caches)
    }

    @Test fun aFailureIsNeverCalledDone() {
        reach.works = false; model.opened(); model.clear()
        assertEquals(Stage.RESULTS, now.stage); assertTrue(now.failed); assertEquals(400, now.caches)
        reach.works = true; model.clear()
        assertTrue("it said yes but nothing went", now.failed)
    }

    @Test fun clearingHappensOnceHoweverOftenItIsTapped() {
        reach.wait = CompletableDeferred(); model.opened()
        model.clear(); model.clear(); model.scan(); assertEquals(Stage.CLEARING, now.stage)
        reach.wait!!.complete(Unit); assertEquals(1, reach.cleared)
    }

    @Test fun nothingIsClearedBeforeItHasBeenShown() { model.clear(); assertEquals(0, reach.cleared) }

    @Test fun shizukuLetsTidySeeTheSizes() {
        caches.allowed = false; reach.onAllow = { caches.allowed = true; true }
        model.opened(); assertEquals(400, now.caches)
    }

    @Test fun withoutTheSizesItSaysSo() {
        caches.allowed = false; reach.onAllow = { false }
        model.opened(); assertEquals(Stage.IDLE, now.stage); assertTrue(now.failed)
        caches.allowed = true; model.opened(); assertEquals("turned on in Settings", Stage.RESULTS, now.stage)
    }

    @Test fun comingBackSoonDoesNotLookAgain() {
        model.opened(); model.opened(); assertEquals(1, caches.reads)
        time += 61_000; model.opened(); assertEquals(2, caches.reads)
    }

    @Test fun leavingWhileItClearsStillShowsHowItWent() {
        reach.wait = CompletableDeferred(); reach.onClear = { caches.apps = emptyList() }; model.opened(); model.clear(); model.opened()
        reach.wait!!.complete(Unit); model.opened(); assertEquals(Stage.DONE, now.stage); assertEquals(400, now.freed)
    }

    @Test fun itWaitsForShizuku() {
        reach.link.value = Link.ASKING; model.opened(); assertEquals(0, caches.reads)
        model.allow(); model.opened(); assertEquals(Link.READY, now.link); assertEquals(Stage.RESULTS, now.stage)
    }
}
