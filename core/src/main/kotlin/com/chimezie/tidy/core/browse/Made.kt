package com.chimezie.tidy.core.browse

import com.chimezie.tidy.core.Act
import com.chimezie.tidy.core.History
import com.chimezie.tidy.core.NoSpace
import com.chimezie.tidy.core.Stopped
import java.io.File

/** Runs something that makes one new file or folder, and writes it to History so it can be undone. */
object Made {
    fun run(history: History, title: String, from: File, now: Long, make: () -> File): Outcome = try {
        val made = make()
        val id = history.start(title, "files", false, now)
        history.add(id, Act.MADE, made, made)
        Outcome(id, listOf(from to made), emptyList(), End.DONE, listOf(made))
    } catch (_: Stopped) {
        Outcome(null, emptyList(), emptyList(), End.STOPPED, emptyList())
    } catch (_: NoSpace) {
        Outcome(null, emptyList(), emptyList(), End.FULL, emptyList())
    } catch (x: Exception) {
        // A damaged archive can fail in many ways, and none of them should take the app down.
        Outcome(null, emptyList(), listOf(x.message ?: "The archive is damaged"), End.DONE, emptyList())
    }
}
