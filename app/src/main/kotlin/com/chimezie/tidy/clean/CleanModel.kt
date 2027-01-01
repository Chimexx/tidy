package com.chimezie.tidy.clean

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class Stage { IDLE, SCANNING, RESULTS, CLEARING, DONE }

@Immutable
data class CleanUi(
    val link: Link = Link.MISSING, val stage: Stage = Stage.IDLE, val room: Room = Room(0, 0),
    /** Null until the first look. */
    val apps: List<AppCache>? = null, val part: Float = 0f, val found: Long = 0,
    /** Apps whose cache stays. */
    val kept: Set<String> = emptySet(),
    /** While chosen apps are cleared one by one: which one it has come to, out of [of]. */
    val at: Int = 0, val of: Int = 0, val missed: Int = 0,
    val freed: Long = 0, val was: Room = Room(0, 0), val failed: Boolean = false,
) {
    /** What is ticked. */
    val picked: List<AppCache> = apps.orEmpty().filter { it.id !in kept }
    val caches: Long = picked.sumOf { it.bytes }
    /** Android clears every app at once in seconds, or chosen ones a few seconds each. */
    val oneByOne: Boolean get() = picked.size < apps.orEmpty().size
}

interface CleanDo {
    /** Call when the page opens: looks for junk unless that was just done. */
    fun opened() {}
    fun scan() {}
    fun stop() {}
    fun clear() {}
    fun pick(id: String) {}
    fun pickAll(on: Boolean) {}
    fun finish() {}
    fun allow() {}
    fun check() {}
}

/** Finding junk and clearing it. Kept apart from sorting and browsing, and knows nothing of either. */
/** What someone chose to leave alone, from one time to the next. */
interface Keep { var kept: Set<String> }

class CleanModel(private val reach: Reach, private val caches: Caches, private val taps: Taps, private val keep: Keep, private val io: CoroutineDispatcher = Dispatchers.IO, private val now: () -> Long = System::currentTimeMillis, private val pace: Long = 700) : ViewModel(), CleanDo {
    private val state = MutableStateFlow(CleanUi(link = reach.link.value, kept = keep.kept))
    val ui: StateFlow<CleanUi> = state.asStateFlow()
    private var work: Job? = null
    private var tapping: Job? = null
    private var lookedAt = 0L

    init {
        viewModelScope.launch { reach.link.collect { l -> state.update { it.copy(link = l) } } }
    }

    override fun opened() {
        reach.check()
        val s = state.value
        if (s.link != Link.READY) return
        when (s.stage) {
            Stage.SCANNING, Stage.CLEARING -> {}
            Stage.IDLE -> scan()
            // How a clearing went is still there for someone who left while it was running.
            Stage.RESULTS, Stage.DONE -> if (now() - lookedAt > FRESH) scan()
        }
    }

    override fun check() = reach.check()
    override fun allow() = reach.ask()

    override fun scan() {
        if (state.value.stage == Stage.CLEARING) return
        work?.cancel()
        state.update { it.copy(stage = Stage.SCANNING, part = 0f, found = 0, failed = false) }
        work = viewModelScope.launch(io) {
            val began = now(); var told = 0L
            val sizes = caches.allowed() || reach.allowSizes() && caches.allowed()
            val room = caches.room(); state.update { it.copy(room = room) }
            val apps = if (!sizes) null else caches.read(state.value.kept, { !isActive }) { part, found ->
                if (now() - told >= 60 || part == 1f) { told = now(); state.update { it.copy(part = part, found = found) } }
            }
            ensureActive()
            // A look that is over in a blink would only flicker.
            delay((pace - (now() - began)).coerceAtLeast(0))
            lookedAt = now()
            state.update { if (apps == null) it.copy(stage = Stage.IDLE, failed = true) else it.copy(stage = Stage.RESULTS, apps = apps) }
        }
    }

    override fun stop() {
        // What has been cleared by then is still measured and told.
        if (state.value.stage == Stage.CLEARING) tapping?.cancel()
        if (state.value.stage != Stage.SCANNING) return
        work?.cancel()
        state.update { it.copy(stage = if (it.apps != null) Stage.RESULTS else Stage.IDLE) }
    }

    override fun pick(id: String) = keeping { if (id in it) it - id else it + id }
    override fun pickAll(on: Boolean) = keeping { all -> val these = state.value.apps.orEmpty().map { it.id }.toSet(); if (on) all - these else all + these }
    private fun keeping(f: (Set<String>) -> Set<String>) {
        if (state.value.stage == Stage.CLEARING) return
        keep.kept = f(state.value.kept); state.update { it.copy(kept = keep.kept) }
    }

    override fun clear() {
        val before = state.value
        if (before.stage != Stage.RESULTS || before.picked.isEmpty()) return
        state.update { it.copy(stage = Stage.CLEARING, failed = false, at = 0, of = if (before.oneByOne) before.picked.size else 0, missed = 0) }
        work = viewModelScope.launch(io) {
            val began = now(); val was = caches.room(); stopped = false
            val missed = if (before.oneByOne) tap(before.picked) else if (reach.clearCaches()) 0 else null
            delay((pace - (now() - began)).coerceAtLeast(0))
            // What was really freed, not what was hoped for: the same apps are measured again.
            val left = caches.read(before.kept); val ids = before.picked.map { it.id }.toSet()
            val freed = (before.caches - left.sumOf { if (it.id in ids) it.bytes else 0 }).coerceAtLeast(0)
            lookedAt = now()
            state.update { it.copy(stage = if (missed != null && freed > 0) Stage.DONE else Stage.RESULTS, apps = left, room = caches.room(), was = was, freed = freed, missed = missed ?: 0, failed = missed == null || freed == 0L && !stopped) }
        }
    }

    private var stopped = false
    /** How many of [apps] couldn't be cleared, or null if it couldn't begin. Stopping it early isn't a failure. */
    private suspend fun tap(apps: List<AppCache>): Int? = coroutineScope {
        val job = async { taps.clear(apps) { i -> state.update { it.copy(at = i + 1) } } }
        tapping = job
        try { job.await()?.size } catch (e: CancellationException) { ensureActive(); stopped = true; 0 } finally { tapping = null }
    }

    override fun finish() = state.update { it.copy(stage = Stage.RESULTS) }

    private companion object { /** Sizes older than this are looked up again. */ const val FRESH = 60_000L }
}
