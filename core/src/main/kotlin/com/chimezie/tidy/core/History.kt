package com.chimezie.tidy.core

import java.io.File
import java.io.IOException

/** [MADE] is something new, such as a packed or unpacked archive: undoing it puts it in Trash. */
enum class Act { MOVE, COPY, TRASH, RENAME, MADE }

data class Entry(val act: Act, val from: String, val to: String, val undone: Boolean = false) {
    val name: String get() = from.substringAfterLast('/')
}

data class Session(val id: Long, val title: String, val source: String, val auto: Boolean, val entries: List<Entry>) {
    val live: Int get() = entries.count { !it.undone }
    val undone: Boolean get() = entries.isNotEmpty() && live == 0
}

/** One line of tab-separated text, with tabs, newlines and backslashes escaped. */
object Line {
    fun of(vararg v: Any): String = v.joinToString("\t") { it.toString().replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r") }

    fun parse(s: String): List<String> = s.split('\t').map { f ->
        if ('\\' !in f) return@map f
        buildString {
            var i = 0
            while (i < f.length) {
                val c = f[i++]
                if (c != '\\' || i == f.length) { append(c); continue }
                append(when (val e = f[i++]) { 't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; else -> e })
            }
        }
    }

    /** Written beside the real file, then swapped in, so a crash leaves the old one whole. */
    fun save(file: File, lines: List<String>) {
        file.parentFile?.mkdirs()
        val next = File(file.path + ".next")
        next.writeText(lines.joinToString("\n", postfix = "\n"))
        java.nio.file.Files.move(next.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}

/**
 * An append-only journal. A line is on disk before the next file moves, so a sort that is cut off
 * can still be undone. Lines: S id title source auto | E id act from to | U id index | R id index | X id
 */
class History(private val file: File) {
    @Volatile private var read = false
    /** Read from disk the first time it's needed, never while the app is opening. */
    private val sessions = LinkedHashMap<Long, Session>()
        get() {
            if (!read) synchronized(this) { if (!read) { load(field); read = true } }
            return field
        }

    /** Whether asking for the sessions now would be instant. */
    val ready: Boolean get() = read

    private fun load(into: MutableMap<Long, Session>) {
        if (!file.exists()) return
        // Entries are gathered in lists that grow, since copying a long session for every line takes seconds.
        val entries = HashMap<Long, ArrayList<Entry>>()
        file.forEachLine { line -> runCatching {
            val f = Line.parse(line); val id = f[1].toLong()
            when (f[0]) {
                "S" -> { into[id] = Session(id, f[2], f[3], f[4].toBoolean(), emptyList()); entries[id] = ArrayList() }
                "E" -> entries[id]?.add(Entry(Act.valueOf(f[2]), f[3], f[4]))
                "U", "R" -> entries[id]?.let { l -> f[2].toInt().let { i -> l[i] = marked(l[i], f) } }
                "X" -> { into.remove(id); entries.remove(id) }
            }
        } }
        for ((id, l) in entries) into[id]?.let { into[id] = it.copy(entries = l) }
    }

    private fun marked(e: Entry, f: List<String>) = e.copy(undone = f[0] == "U", from = f.getOrElse(3) { e.from }, to = f.getOrElse(4) { e.to })

    private fun replay(f: List<String>) {
        when (f[0]) {
            "S" -> f[1].toLong().let { sessions[it] = Session(it, f[2], f[3], f[4].toBoolean(), emptyList()) }
            "E" -> change(f[1].toLong()) { it.copy(entries = it.entries + Entry(Act.valueOf(f[2]), f[3], f[4])) }
            "U", "R" -> change(f[1].toLong()) { s -> s.copy(entries = s.entries.mapIndexed { i, e -> if (i == f[2].toInt()) marked(e, f) else e }) }
            "X" -> sessions.remove(f[1].toLong())
        }
    }

    private fun change(id: Long, f: (Session) -> Session) { sessions[id]?.let { sessions[id] = f(it) } }

    @Synchronized private fun log(vararg v: Any) {
        sessions.size // Whatever was there before is read first, or this line would count twice.
        val line = Line.of(*v)
        file.parentFile?.mkdirs()
        file.appendText(line + "\n")
        replay(Line.parse(line))
    }

    @Synchronized fun all(): List<Session> = sessions.values.filter { it.entries.isNotEmpty() }.sortedByDescending { it.id }
    @Synchronized fun get(id: Long): Session? = sessions[id]

    fun start(title: String, source: String, auto: Boolean, now: Long): Long {
        var id = now
        synchronized(this) { while (id in sessions) id++; log("S", id, title, source, auto) }
        return id
    }

    fun add(id: Long, act: Act, from: File, to: File) = log("E", id, act, from.path, to.path)
    internal fun mark(id: Long, index: Int, undone: Boolean, from: String, to: String) = log(if (undone) "U" else "R", id, index, from, to)

    /** Drops sessions past [days] and rewrites the journal without them. */
    @Synchronized fun prune(now: Long, days: Int = 30) {
        val old = sessions.keys.filter { now - it > days * DAY || sessions.getValue(it).entries.isEmpty() && now - it > DAY }
        if (old.isEmpty()) return
        old.forEach(sessions::remove)
        Line.save(file, sessions.values.flatMap { s ->
            listOf(Line.of("S", s.id, s.title, s.source, s.auto)) + s.entries.map { Line.of("E", s.id, it.act, it.from, it.to) } +
                s.entries.mapIndexedNotNull { i, e -> if (e.undone) Line.of("U", s.id, i, e.from, e.to) else null }
        })
    }

    companion object { const val DAY = 86_400_000L }
}

data class Trashed(val file: File, val from: String, val at: Long) {
    val name: String get() = from.substringAfterLast('/')
    fun daysLeft(now: Long): Int = (Trash.DAYS - ((now - at) / History.DAY).toInt()).coerceAtLeast(0)
}

/** Deleted files wait in a hidden folder. Each has a small note beside it saying where it came from. */
class Trash(
    private val home: File, private val mover: Mover,
    /** Memory cards. What is deleted from one waits on that card, which is instant and takes no room on the phone. */
    private val cards: () -> List<File> = { emptyList() },
) {
    private fun dirFor(f: File): File {
        val card = cards().firstOrNull { f.path.startsWith(it.path + "/") } ?: return home
        return File(card, home.name).takeIf { it.isDirectory || it.mkdirs() } ?: home
    }

    fun put(f: File, now: Long, watch: Watch = Watch.None): File {
        val dir = dirFor(f)
        dir.mkdirs()
        File(dir, ".nomedia").apply { if (!exists()) runCatching { createNewFile() } }
        val from = f.path
        val name = Names.free("$now-${f.name}".take(200)) { File(dir, it).exists() || note(File(dir, it)).exists() }
        note(File(dir, name)).writeText(Line.of(from, now))
        return try { mover.move(f, dir, name, watch) } catch (e: IOException) { note(File(dir, name)).delete(); throw e }
    }

    fun list(): List<Trashed> = (listOf(home) + cards().map { File(it, home.name) }).distinct().flatMap { it.listFiles().orEmpty().toList() }.filter { !it.name.startsWith(".") && !it.name.endsWith(NOTE) }.mapNotNull { f ->
        runCatching { Line.parse(note(f).readText()).let { Trashed(f, it[0], it[1].toLong()) } }.getOrNull()
    }.sortedByDescending { it.at }

    fun restore(t: Trashed): File = mover.move(t.file, File(t.from).parentFile!!, t.name).also { note(t.file).delete() }

    fun restore(inTrash: File, toDir: File, name: String): File = mover.move(inTrash, toDir, name).also { note(inTrash).delete() }

    fun delete(t: Trashed) { if (t.file.deleteRecursively()) note(t.file).delete() }

    /** Deletes everything for good. Stopping keeps whatever hasn't gone yet, still able to be restored. */
    fun empty(watch: Watch = Watch.None) {
        for (t in list()) if (!gone(t.file, watch)) return else if (!t.file.exists()) note(t.file).delete()
    }

    /** False when it was stopped part way. */
    private fun gone(f: File, watch: Watch): Boolean {
        if (watch.stopped()) return false
        val link = java.nio.file.Files.isSymbolicLink(f.toPath())
        if (f.isDirectory && !link) for (inside in f.listFiles().orEmpty()) if (!gone(inside, watch)) return false
        val size = if (link || f.isDirectory) 0L else f.length()
        if (f.delete()) watch.wrote(size)
        return true
    }

    fun purge(now: Long) = list().filter { now - it.at >= DAYS * History.DAY }.forEach(::delete)

    private fun note(f: File) = File(f.path + NOTE)

    companion object { const val DAYS = 30; private const val NOTE = ".tidynote" }
}

/** Runs moves and writes each one to the journal. */
class Sorter(private val mover: Mover, private val trash: Trash, val history: History, private val clock: () -> Long = System::currentTimeMillis) {

    data class Job(val from: File, val dir: File, val copy: Boolean = false, val name: String = from.name)
    enum class End { DONE, STOPPED, FULL }
    data class Result(val session: Long, val done: Int, val failed: List<String>, val end: End, val touched: List<File>)

    fun run(title: String, source: String, jobs: List<Job>, auto: Boolean = false, into: Long? = null, stop: () -> Boolean = { false }, progress: (Int, Job) -> Unit = { _, _ -> }): Result {
        val id = into ?: history.start(title, source, auto, clock())
        val failed = ArrayList<String>()
        val touched = ArrayList<File>()
        var done = 0
        var end = End.DONE
        for (job in jobs) {
            if (stop()) { end = End.STOPPED; break }
            try {
                // Sorting is for files. A folder that has taken a file's name since the plan was made stays put.
                if (job.from.isDirectory) throw IOException("${job.from.name} is a folder now")
                val to = if (job.copy) mover.copy(job.from, job.dir, job.name) else mover.move(job.from, job.dir, job.name)
                history.add(id, if (job.copy) Act.COPY else Act.MOVE, job.from, to)
                if (!job.copy) touched += job.from
                touched += to
                progress(++done, job)
            } catch (_: NoSpace) {
                end = End.FULL
                break
            } catch (_: IOException) {
                failed += job.from.name
            }
        }
        return Result(id, done, failed, end, touched)
    }

    fun trash(files: List<File>, title: String, source: String, into: Long? = null, watch: Watch = Watch.None): Result {
        val id = into ?: history.start(title, source, false, clock())
        val failed = ArrayList<String>(); val touched = ArrayList<File>()
        var end = End.DONE
        for (f in files) try {
            if (watch.stopped()) throw Stopped()
            history.add(id, Act.TRASH, f, trash.put(f, clock(), watch)); touched += f
        } catch (_: Stopped) { end = End.STOPPED; break } catch (_: NoSpace) { end = End.FULL; break } catch (_: IOException) { failed += f.name }
        return Result(id, touched.size, failed, end, touched)
    }

    /** Renames in place. Skipped, not numbered, when the new name is taken. */
    fun rename(f: File, name: String, title: String = "File renamed", source: String = f.parentFile?.name.orEmpty(), into: Long? = null): File? {
        val to = File(f.parentFile, name)
        if (!f.exists() || to.path == f.path || (to.exists() && !to.path.equals(f.path, ignoreCase = true))) return null
        if (!f.renameTo(to)) return null
        history.add(into ?: history.start(title, source, false, clock()), Act.RENAME, f, to)
        return to
    }

    /** Puts entries back, newest first. Returns the files that changed. */
    fun undo(session: Long, only: Int? = null): Result {
        val s = history.get(session) ?: return Result(session, 0, emptyList(), End.DONE, emptyList())
        val failed = ArrayList<String>(); val touched = ArrayList<File>()
        var done = 0
        for (i in s.entries.indices.reversed()) {
            val e = s.entries[i]
            if (e.undone || (only != null && only != i)) continue
            try {
                val to = File(e.to); val home = File(e.from).parentFile!!
                val back = when (e.act) {
                    Act.MOVE, Act.RENAME -> mover.move(to, home, File(e.from).name)
                    Act.TRASH -> trash.restore(to, home, File(e.from).name)
                    // The original never left. The copy goes to Trash in case it has been changed since.
                    Act.COPY -> { if (to.exists()) trash.put(to, clock()); File(e.from) }
                    // Where it went in Trash is kept, so that it can be brought back.
                    Act.MADE -> if (to.exists()) trash.put(to, clock()) else throw IOException("${to.name} is gone")
                }
                history.mark(session, i, true, back.path, e.to)
                touched += to; touched += back
                done++
            } catch (_: IOException) { failed += e.name }
        }
        return Result(session, done, failed, End.DONE, touched)
    }

    /** Does an undone session again. */
    fun redo(session: Long, only: Int? = null): Result {
        val s = history.get(session) ?: return Result(session, 0, emptyList(), End.DONE, emptyList())
        val failed = ArrayList<String>(); val touched = ArrayList<File>()
        var done = 0
        var end = End.DONE
        for ((i, e) in s.entries.withIndex()) {
            if (!e.undone || (only != null && only != i)) continue
            try {
                val from = File(e.from); val dir = File(e.to).parentFile!!; val name = File(e.to).name
                val to = when (e.act) {
                    Act.MOVE, Act.RENAME -> mover.move(from, dir, name)
                    Act.COPY -> mover.copy(from, dir, name)
                    Act.TRASH -> trash.put(from, clock())
                    Act.MADE -> trash.restore(from, dir, name)
                }
                history.mark(session, i, false, e.from, to.path)
                touched += from; touched += to
                done++
            } catch (_: NoSpace) { end = End.FULL; break } catch (_: IOException) { failed += e.name }
        }
        return Result(session, done, failed, end, touched)
    }
}
