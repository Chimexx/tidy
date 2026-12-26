package com.chimezie.tidy.core

import kotlin.math.abs

enum class MemeGuess { LIKELY, MAYBE, NO }

/**
 * Plain checks, no model. [luma] is the picture shrunk to [SIDE]×[SIDE] brightness values.
 * Without reading the picture's meaning this can only be a guess, so anything short of a clear
 * caption bar goes to the person.
 */
object Memes {
    const val SIDE = 48

    data class Clues(val item: FileItem, val width: Int, val height: Int, val camera: Boolean, val luma: IntArray?, val screen: Pair<Int, Int>? = null)

    private val shared = listOf("whatsapp", "telegram", "twitter", "instagram", "reddit", "facebook", "9gag", "tiktok", "pinterest")
    private val word = Regex("""meme|funny|lol|dank|9gag|reaction""", RegexOption.IGNORE_CASE)
    private val fromApp = Regex("""^(IMG-\d{8}-WA\d+|FB_IMG_|received_|images?\s*\(\d+\)|photo_\d{4}|Screenshot_.*(Instagram|Twitter|Facebook))""", RegexOption.IGNORE_CASE)

    fun guess(c: Clues): MemeGuess {
        if (c.item.kind != Kind.IMAGE || c.camera || c.width < 120 || c.height < 120) return MemeGuess.NO
        if (word.containsMatchIn(Names.split(c.item.name).first)) return MemeGuess.LIKELY
        val screenshot = c.item.name.startsWith("Screenshot", true) || c.item.path.contains("/Screenshots/", true) ||
            c.screen?.let { (w, h) -> c.width == w && c.height == h } == true
        val ratio = c.width.toDouble() / c.height
        if (screenshot || ratio < 0.4 || ratio > 2.6) return MemeGuess.NO
        val passedOn = shared.any { c.item.path.contains(it, true) } || fromApp.containsMatchIn(c.item.name)
        val bar = c.luma?.let(::captionBar) ?: false
        return when {
            bar && passedOn -> MemeGuess.LIKELY
            bar || passedOn -> MemeGuess.MAYBE
            else -> MemeGuess.NO
        }
    }

    /**
     * A caption bar is a flat white or black band across the top or bottom with some writing in it,
     * and a busier picture beyond it. A page of text is flat all the way down, so it doesn't count.
     */
    fun captionBar(luma: IntArray): Boolean {
        require(luma.size == SIDE * SIDE)
        fun band(rows: IntProgression): Boolean {
            val first = luma.copyOfRange(rows.first * SIDE, (rows.first + 1) * SIDE).sorted()[SIDE / 2]
            if (first in 26..229) return false
            var depth = 0; var ink = 0
            for (y in rows) {
                val near = (0 until SIDE).count { x -> abs(luma[y * SIDE + x] - first) < 26 }
                if (near < SIDE * 0.45) break
                // The margins stay blank on a caption line. On a picture they don't.
                if (abs(luma[y * SIDE] - first) > 25 || abs(luma[y * SIDE + SIDE - 1] - first) > 25) break
                if (near < SIDE * 0.93) ink++
                depth++
            }
            return depth in 4..(SIDE * 6 / 10) && ink >= 1
        }
        return band(0 until SIDE) || band(SIDE - 1 downTo 0)
    }
}
