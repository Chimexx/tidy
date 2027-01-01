package com.chimezie.tidy.clean

import androidx.annotation.Keep
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Runs in a process of Shizuku's, with the rights of a computer connected by cable. Shizuku makes it by name, so the name must stay. */
@Keep
class Helper : IHelper.Stub() {
    override fun destroy() { exitProcess(0) }

    /** Asks for more free room than any phone has, so Android empties every cache it can. It can't be asked for one app alone. */
    override fun clearCaches() = run("pm", "trim-caches", "999G", "internal")

    override fun allowSizes(app: String, user: Int) = run("appops", "set", "--user", user.toString(), app, "GET_USAGE_STATS", "allow")

    /** The words go to the command as they are, never through a shell that could read more into them. */
    private fun run(vararg words: String): Boolean {
        val p = ProcessBuilder(*words).redirectErrorStream(true).start()
        // A full pipe would leave the command waiting forever.
        Thread { runCatching { p.inputStream.use { it.copyTo(java.io.OutputStream.nullOutputStream()) } } }.start()
        if (p.waitFor(2, TimeUnit.MINUTES)) return p.exitValue() == 0
        p.destroyForcibly()
        return false
    }
}
