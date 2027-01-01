package com.chimezie.tidy.clean

import android.content.Context
import androidx.annotation.Keep
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Runs in a process of Shizuku's, with the rights of a computer connected by cable. Shizuku makes it by name, so the name must stay. */
@Keep
class Helper @Keep constructor(context: Context) : IHelper.Stub() {
    override fun destroy() { exitProcess(0) }

    /** Asks for more free room than any phone has, so Android empties every cache it can. It can't be asked for one app alone. */
    override fun clearCaches() = run("pm", "trim-caches", "999G", "internal")

    override fun allowSizes(app: String, user: Int) = run("appops", "set", "--user", user.toString(), app, "GET_USAGE_STATS", "allow")

    private val fingers = Fingers(context)
    override fun open(hidden: Boolean): String? = told { fingers.open(hidden) }
    override fun clearOne(id: String, name: String): String? = told { fingers.clear(id, name) }
    override fun close() { told { fingers.close(); null } }

    /** An error can't always cross to Tidy as it is, so its words do. */
    private fun told(f: () -> String?): String? = try { f() } catch (e: Throwable) { val at = generateSequence(e) { it.cause }.last(); "${at.javaClass.simpleName}: ${at.message}" }

    /** The words go to the command as they are, never through a shell that could read more into them. */
    private fun run(vararg words: String): Boolean {
        val p = ProcessBuilder(*words).redirectErrorStream(true).redirectOutput(File("/dev/null")).start() // Kept unread, a long answer would leave the command waiting forever.
        if (p.waitFor(2, TimeUnit.MINUTES)) return p.exitValue() == 0
        p.destroyForcibly()
        return false
    }
}
