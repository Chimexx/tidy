package com.chimezie.tidy.core.browse

import com.chimezie.tidy.core.Act
import com.chimezie.tidy.core.History
import com.chimezie.tidy.core.Mover
import com.chimezie.tidy.core.NoSpace
import com.chimezie.tidy.core.Stopped
import com.chimezie.tidy.core.Trash
import com.chimezie.tidy.core.Watch
import com.chimezie.tidy.core.within
import java.io.File
import java.io.IOException

enum class Op { COPY, MOVE }

/** What to do when the folder already has something by the same name. */
enum class OnClash { KEEP_BOTH, SKIP, REPLACE }

data class Request(val op: Op, val sources: List<String>, val into: String)

enum class End { DONE, STOPPED, FULL }

/** [made] pairs each thing asked for with where it ended up. [touched] is every path Android should look at again. */
data class Outcome(val session: Long?, val made: List<Pair<File, File>>, val failed: List<String>, val end: End, val touched: List<File>)

/** Copies and moves files and folders, and writes each finished one to History so it can be undone. */
class Transfer(private val mover: Mover, private val trash: Trash, private val history: History, private val clock: () -> Long = System::currentTimeMillis) {

    /** Why this can't be done at all, or null. */
    fun blocked(r: Request): String? {
        val into = File(r.into)
        if (!into.isDirectory) return "That folder is no longer there"
        val self = r.sources.map(::File).firstOrNull { it.isDirectory && within(into, it) }
        if (self != null) return "${self.name} can’t go inside itself"
        if (r.op == Op.MOVE && r.sources.all { File(it).parent == into.path }) return "Already in ${into.name}"
        return null
    }

    /** The things that would land on a name already in use. A copy beside its original never counts. */
    fun clashes(r: Request): List<File> = r.sources.map(::File).filter { it.parent != r.into && File(r.into, it.name).exists() }

    fun run(r: Request, onClash: OnClash, title: String, watch: Watch = Watch.None, each: (Int) -> Unit = {}): Outcome {
        val into = File(r.into)
        val made = ArrayList<Pair<File, File>>(); val failed = ArrayList<String>(); val touched = ArrayList<File>()
        var session: Long? = null
        var end = End.DONE
        fun note(act: Act, from: File, to: File) {
            val id = session ?: history.start(title, "files", false, clock()).also { session = it }
            history.add(id, act, from, to)
        }
        for ((i, path) in r.sources.withIndex()) {
            val from = File(path)
            if (watch.stopped()) { end = End.STOPPED; break }
            if (r.op == Op.MOVE && from.parent == into.path) continue
            var replaced: File? = null
            try {
                val there = File(into, from.name)
                if (there.exists() && from.parent != into.path) when (onClash) {
                    OnClash.SKIP -> continue
                    // Replacing a folder that holds what is coming in would take the source with it, so both are kept.
                    OnClash.REPLACE -> if (!within(from, there)) replaced = trash.put(there, clock())
                    OnClash.KEEP_BOTH -> {}
                }
                val to = if (r.op == Op.COPY) mover.copy(from, into, watch = watch) else mover.move(from, into, watch = watch)
                replaced?.let { note(Act.TRASH, there, it); replaced = null }
                note(if (r.op == Op.COPY) Act.COPY else Act.MOVE, from, to)
                made += from to to
                if (r.op == Op.MOVE) touched += from
                touched += to
                each(i + 1)
            } catch (_: Stopped) {
                end = End.STOPPED
            } catch (_: NoSpace) {
                end = End.FULL
            } catch (_: IOException) {
                failed += from.name
            } finally {
                // Nothing arrived, so what was there goes back.
                replaced?.let { old -> runCatching { trash.restore(old, into, from.name) } }
            }
            if (end != End.DONE) break
        }
        return Outcome(session, made, failed, end, touched)
    }
}
