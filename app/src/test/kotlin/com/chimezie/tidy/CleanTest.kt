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
        override suspend fun allowTaps(service: String) = true
    }
    private inner class FakeTaps : Taps {
        var asked: List<String>? = null; var missed = emptyList<String>(); var begins = true; var wait: CompletableDeferred<Unit>? = null
        override suspend fun clear(apps: List<AppCache>, at: (Int) -> Unit): List<AppCache>? {
            asked = apps.map { it.id }; if (!begins) return null
            apps.forEachIndexed { i, a -> at(i); if (i == 1) wait?.await(); if (a.id !in missed) caches.apps = caches.apps - a }
            return apps.filter { it.id in missed }
        }
    }
    private class FakeKeep : Keep { override var kept = emptySet<String>() }
    private class FakeCaches(var apps: List<AppCache>, var allowed: Boolean = true) : Caches {
        var reads = 0
        override fun allowed() = allowed
        override fun room() = Room(1_000, 1_000 - 300 - apps.sumOf { it.bytes })
        override fun read(always: Set<String>, stop: () -> Boolean, seen: (Float, Long) -> Unit): List<AppCache> { reads++; seen(1f, apps.sumOf { it.bytes }); return apps }
    }

    private val reach = FakeReach(Link.READY)
    private val caches = FakeCaches(listOf(AppCache("a", "A", 300), AppCache("b", "B", 100)))
    private val taps = FakeTaps(); private val keep = FakeKeep()
    private var time = 1_000L
    private val model by lazy { CleanModel(reach, caches, taps, keep, Dispatchers.Unconfined, { time }, 0) }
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

    @Test fun onlyThePickedAppsAreCleared() {
        model.opened(); model.pick("b"); assertEquals(300, now.caches); model.clear()
        assertEquals(listOf("a"), taps.asked); assertEquals("never everything", 0, reach.cleared)
        assertEquals(Stage.DONE, now.stage); assertEquals(300, now.freed); assertEquals(listOf("b"), now.apps!!.map { it.id })
    }

    @Test fun whatIsLeftAloneIsRemembered() {
        model.opened(); model.pick("b"); assertEquals(setOf("b"), keep.kept)
        assertEquals(setOf("b"), CleanModel(reach, caches, taps, keep).ui.value.kept)
        model.pickAll(false); assertEquals(0, now.caches); model.clear(); assertEquals("nothing picked, nothing done", Stage.RESULTS, now.stage); assertNull(taps.asked)
        model.pickAll(true); model.clear(); assertEquals("all of them is the quick way", 1, reach.cleared)
    }

    @Test fun stoppingPartWayTellsWhatWent() {
        caches.apps = listOf(AppCache("a", "A", 300), AppCache("b", "B", 100), AppCache("c", "C", 50)); taps.wait = CompletableDeferred()
        model.opened(); model.pick("c"); model.clear(); assertEquals(2, now.at); assertEquals(2, now.of)
        model.stop(); assertEquals(Stage.DONE, now.stage); assertEquals(300, now.freed); assertEquals(0, now.missed)
    }

    @Test fun appsThatCouldNotBeClearedAreCounted() {
        caches.apps = listOf(AppCache("a", "A", 300), AppCache("b", "B", 100), AppCache("c", "C", 50)); taps.missed = listOf("b")
        model.opened(); model.pick("c"); model.clear(); assertEquals(1, now.missed); assertEquals(300, now.freed)
    }

    @Test fun whenTappingCannotBeginItSaysSo() { taps.begins = false; model.opened(); model.pick("b"); model.clear(); assertEquals(Stage.RESULTS, now.stage); assertTrue(now.failed) }

    @Test fun aScreenReaderStaysOn() {
        val own = "com.chimezie.tidy/com.chimezie.tidy.clean.TapService"
        assertEquals(own, Helper.beside("null\n", own)); assertEquals("a/b:$own", Helper.beside("a/b\n", own)); assertEquals("a/b:$own", Helper.beside("$own:a/b", own))
    }

    @Test fun itWaitsForShizuku() {
        reach.link.value = Link.ASKING; model.opened(); assertEquals(0, caches.reads)
        model.allow(); model.opened(); assertEquals(Link.READY, now.link); assertEquals(Stage.RESULTS, now.stage)
    }
}
