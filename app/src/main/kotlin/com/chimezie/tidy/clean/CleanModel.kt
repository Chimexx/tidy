package com.chimezie.tidy.clean

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    val freed: Long = 0, val was: Room = Room(0, 0), val failed: Boolean = false,
) {
    val caches: Long get() = apps?.sumOf { it.bytes } ?: 0
}

interface CleanDo {
    /** Call when the page opens: looks for junk unless that was just done. */
    fun opened() {}
    fun scan() {}
    fun stop() {}
    fun clear() {}
    fun finish() {}
    fun allow() {}
    fun check() {}
}

/** Finding junk and clearing it. Kept apart from sorting and browsing, and knows nothing of either. */
class CleanModel(private val reach: Reach, private val caches: Caches, private val io: CoroutineDispatcher = Dispatchers.IO, private val now: () -> Long = System::currentTimeMillis, private val pace: Long = 700) : ViewModel(), CleanDo {
    private val state = MutableStateFlow(CleanUi(link = reach.link.value))
    val ui: StateFlow<CleanUi> = state.asStateFlow()
    private var work: Job? = null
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
            val apps = if (!sizes) null else caches.read({ !isActive }) { part, found ->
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
        if (state.value.stage != Stage.SCANNING) return
        work?.cancel()
        state.update { it.copy(stage = if (it.apps != null) Stage.RESULTS else Stage.IDLE) }
    }

    override fun clear() {
        val before = state.value
        if (before.stage != Stage.RESULTS || before.caches == 0L) return
        state.update { it.copy(stage = Stage.CLEARING, failed = false) }
        work = viewModelScope.launch(io) {
            val began = now(); val was = caches.room()
            val done = reach.clearCaches()
            delay((pace - (now() - began)).coerceAtLeast(0))
            // What was really freed, not what was hoped for: the same apps are measured again.
            val left = caches.read(); val freed = (before.caches - left.sumOf { it.bytes }).coerceAtLeast(0)
            lookedAt = now()
            state.update { it.copy(stage = if (done && freed > 0) Stage.DONE else Stage.RESULTS, apps = left, room = caches.room(), was = was, freed = freed, failed = !done || freed == 0L) }
        }
    }

    override fun finish() = state.update { it.copy(stage = Stage.RESULTS) }

    private companion object { /** Sizes older than this are looked up again. */ const val FRESH = 60_000L }
}
