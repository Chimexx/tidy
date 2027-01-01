package com.chimezie.tidy.clean

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Opens an app's page in Settings and taps there. Each answers null when it worked, or what went wrong. */
interface Hands {
    fun open(hidden: Boolean): String?
    fun clear(app: AppCache): String?
    fun close()
}

/** The apps that couldn't be cleared, and the first reason met. */
class Tapped(val missed: List<AppCache>, val why: String? = null)

/** Clears chosen apps one at a time, which Android allows nobody but its own Settings to do. */
interface Taps {
    /** Tells [at] which one it has come to. */
    suspend fun clear(apps: List<AppCache>, at: (Int) -> Unit): Tapped
}

class PhoneTaps(private val reach: Reach) : Taps {
    override suspend fun clear(apps: List<AppCache>, at: (Int) -> Unit): Tapped = withContext(Dispatchers.IO) {
        val hands = reach.hands() ?: return@withContext Tapped(apps, "Shizuku didn’t answer")
        try {
            hands.open(true)?.let { first -> hands.close(); hands.open(false)?.let { return@withContext Tapped(apps, "$first. $it") } }
            val missed = ArrayList<AppCache>(); var why: String? = null; var proven = false
            for ((i, a) in apps.withIndex()) {
                ensureActive(); at(i)
                var wrong = hands.clear(a)
                // Some phones may not draw Settings on a hidden screen, so until it has worked once it is tried in plain sight.
                if (wrong != null && !proven && i == 0) { hands.close(); wrong = hands.open(false) ?: hands.clear(a) }
                if (wrong == null) proven = true else { missed += a; why = why ?: "${a.name}: $wrong" }
                // Nothing works, and going on would only take minutes to say so.
                if (!proven && missed.size == GIVE_UP) return@withContext Tapped(apps, why)
            }
            Tapped(missed, why)
        } finally { hands.close() }
    }
    private companion object { const val GIVE_UP = 3 }
}
