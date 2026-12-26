package com.chimezie.tidy.browse

import android.util.Log
import com.chimezie.tidy.core.Watch
import com.chimezie.tidy.core.browse.OnClash
import com.chimezie.tidy.core.browse.Op
import com.chimezie.tidy.core.browse.Outcome
import com.chimezie.tidy.core.browse.Request
import com.chimezie.tidy.core.browse.Transfer
import com.chimezie.tidy.core.weigh
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class Finished(val request: Request, val label: String, val into: String, val outcome: Outcome, val done: String? = null,
    val deleting: Boolean = false, /** Over before anyone was shown it. */ val quick: Boolean = false)

/** Work other than copying that waits in the same line: [doing] and [done] are how it is said, such as "Packing" and "packed". */
class Task(
    val doing: String, val done: String, val total: () -> Long,
    /** Deleting is nearly always instant, so nothing is shown unless it goes on for a while. */
    val deleting: Boolean = false, val run: (Watch) -> Outcome,
)

/**
 * The queue of copies and moves, one at a time and in order. It runs on its own thread so it carries on
 * whatever screen is showing. [started] is told when work arrives, and [finished] after each one.
 */
class Transfers(
    private val transfer: Transfer,
    private val started: () -> Unit = {},
    private val finished: (Finished) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    private val run: (Runnable) -> Unit = { Thread(it, "tidy-transfer").start() },
) {
    private data class Waiting(val request: Request, val clash: OnClash, val label: String, val into: String, val task: Task?)

    private val lock = Object()
    private val queue = ArrayDeque<Waiting>()
    private var working = false
    @Volatile private var paused = false
    @Volatile private var cancelled = false
    /** The one running. */
    private var now: Waiting? = null

    private val state = MutableStateFlow<Moving?>(null)
    val moving: StateFlow<Moving?> = state.asStateFlow()
    private val results = MutableSharedFlow<Finished>(extraBufferCapacity = 16)
    val done = results.asSharedFlow()

    fun add(request: Request, clash: OnClash, label: String, into: String, task: Task? = null) {
        val begin = synchronized(lock) {
            queue.addLast(Waiting(request, clash, label, into, task))
            state.value = state.value?.copy(waiting = queue.size) ?: if (task?.deleting == true) null else first(queue.last())
            (!working).also { working = true }
        }
        if (task?.deleting != true) started()
        if (begin) run(::work)
    }

    fun pause() = hold(true)
    fun resume() = hold(false)

    private fun hold(on: Boolean) = synchronized(lock) {
        paused = on
        state.value = state.value?.copy(paused = on, secondsLeft = null, speed = 0)
        lock.notifyAll()
    }

    /** Stops the one running. Anything waiting behind it still runs. */
    fun cancel() = synchronized(lock) { if (working) cancelled = true; paused = false; lock.notifyAll() }

    private fun first(w: Waiting) = Moving(w.request.op, w.label, w.into, w.request.into, 0, 0, null, 0, false, 0, w.task?.doing, w.task?.deleting == true)

    /** Shows [w] once it has gone on for [PATIENCE], if it is still going. */
    private fun showLater(w: Waiting) = Thread({
        Thread.sleep(PATIENCE)
        val still = synchronized(lock) { (now === w && state.value == null).also { if (it) state.value = first(w) } }
        if (still) started()
    }, "tidy-patience").apply { isDaemon = true }.start()

    private fun work() {
        while (true) {
            val next = take() ?: return
            try { move(next) } catch (x: Exception) { Log.w("Tidy", "transfer failed", x) }
        }
    }

    /** The next in line, or null once the queue is empty and this thread is done. */
    private fun take(): Waiting? = synchronized(lock) {
        cancelled = false
        val next = queue.removeFirstOrNull()
        now = next
        if (next == null) { working = false; paused = false; state.value = null }
        next
    }

    private fun move(w: Waiting) {
        val hush = w.task?.deleting == true && state.value == null
        if (hush) showLater(w)
        val total = w.task?.let { t -> runCatching(t.total).getOrDefault(0L) } ?: w.request.sources.sumOf { weigh(File(it)) }
        var done = 0L
        var told = 0L; var since = clock(); var sinceDone = 0L; var speed = 0L
        fun tell() {
            val left = if (speed > 0) (total - done) / speed else null
            // Kept quiet until showLater() has decided it is worth showing.
            synchronized(lock) { if (!hush || state.value != null) state.value = Moving(w.request.op, w.label, w.into, w.request.into, done, total, left, speed, paused, queue.size, w.task?.doing, w.task?.deleting == true) }
        }
        tell()
        val watch = object : Watch {
            override fun stopped(): Boolean {
                if (paused) synchronized(lock) { while (paused && !cancelled) lock.wait() ; since = clock(); sinceDone = done }
                return cancelled
            }
            override fun wrote(bytes: Long) {
                done += bytes
                val time = clock()
                // Speed is taken over about a second, so the figure doesn't jump about.
                if (time - since >= 1000) { speed = (done - sinceDone) * 1000 / (time - since); since = time; sinceDone = done }
                if (time - told >= 150) { told = time; tell() }
            }
        }
        val verb = if (w.request.op == Op.COPY) "copied" else "moved"
        val outcome = w.task?.run?.invoke(watch) ?: transfer.run(w.request, w.clash, "${w.label.replaceFirstChar { it.uppercase() }} $verb", watch)
        val f = Finished(w.request, w.label, w.into, outcome, w.task?.done, w.task?.deleting == true, hush && state.value == null)
        results.tryEmit(f)
        finished(f)
    }

    private companion object { const val PATIENCE = 600L }
}
