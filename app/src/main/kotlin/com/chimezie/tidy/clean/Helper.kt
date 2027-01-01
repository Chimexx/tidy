package com.chimezie.tidy.clean

import androidx.annotation.Keep
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Runs in a process of Shizuku's, with the rights of a computer connected by cable. Shizuku makes it by name, so the name must stay. */
@Keep
class Helper : IHelper.Stub() {
    override fun destroy() { exitProcess(0) }

    /** Asks for more free room than any phone has, so Android empties every cache it can. It can't be asked for one app alone. */
    override fun clearCaches() = run("pm", "trim-caches", "999G", "internal")

    override fun allowSizes(app: String, user: Int) = run("appops", "set", "--user", user.toString(), app, "GET_USAGE_STATS", "allow")

    override fun allowTaps(service: String, user: Int): Boolean {
        if (!service.startsWith("com.chimezie.tidy/")) return false
        val who = user.toString(); val key = "enabled_accessibility_services"
        val now = read("settings", "--user", who, "get", "secure", key) ?: return false
        return run("settings", "--user", who, "put", "secure", key, beside(now, service)) && run("settings", "--user", who, "put", "secure", "accessibility_enabled", "1")
    }

    private fun read(vararg words: String): String? {
        val p = ProcessBuilder(*words).start()
        if (!p.waitFor(20, TimeUnit.SECONDS)) { p.destroyForcibly(); return null }
        return if (p.exitValue() == 0) p.inputStream.bufferedReader().use { it.readText() } else null
    }

    /** The words go to the command as they are, never through a shell that could read more into them. */
    private fun run(vararg words: String): Boolean {
        val p = ProcessBuilder(*words).redirectErrorStream(true).redirectOutput(File("/dev/null")).start() // Kept unread, a long answer would leave the command waiting forever.
        if (p.waitFor(2, TimeUnit.MINUTES)) return p.exitValue() == 0
        p.destroyForcibly()
        return false
    }

    companion object {
        /** The list Android keeps, with [service] in it once. Someone's screen reader must never be turned off by this. */
        fun beside(now: String, service: String) = (now.trim().split(':').filter { it.isNotBlank() && it != "null" && it != service } + service).joinToString(":")
    }
}
