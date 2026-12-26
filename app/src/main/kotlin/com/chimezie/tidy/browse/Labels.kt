package com.chimezie.tidy.browse

import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.browse.Op
import java.io.File

/** The words used for files, shared by the screens and the notification. */
object Labels {
    fun count(n: Int, one: String) = "%,d %s".format(n, if (n == 1) one else one + "s")

    /** One thing by its name, several by what they are. */
    fun of(paths: List<String>): String {
        if (paths.size == 1) return paths[0].substringAfterLast('/')
        val folders = paths.count { File(it).isDirectory }
        return count(paths.size, when (folders) { 0 -> "file"; paths.size -> "folder"; else -> "item" })
    }

    fun time(seconds: Long): String = when {
        seconds < 60 -> "${count(seconds.coerceAtLeast(1).toInt(), "second")} left"
        seconds < 3600 -> "${count(((seconds + 30) / 60).toInt(), "minute")} left"
        else -> "${count(((seconds + 1800) / 3600).toInt(), "hour")} left"
    }

    fun headline(m: Moving) = "${if (m.paused) "Paused: " else ""}${what(m)}"
    fun what(m: Moving) = "${m.doing ?: if (m.op == Op.COPY) "Copying" else "Moving"} ${m.label}${if (m.deleting) "" else " to ${m.into}"}"

    fun progress(m: Moving): String = listOfNotNull(
        "${Sizes.text(m.done)} of ${Sizes.text(m.total)}",
        m.speed.takeIf { it > 0 }?.let { "${Sizes.text(it)}/s" },
        m.secondsLeft?.let(::time),
        m.waiting.takeIf { it > 0 }?.let { "$it more waiting" },
    ).joinToString(", ")
}
