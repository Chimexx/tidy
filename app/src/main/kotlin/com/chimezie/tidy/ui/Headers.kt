package com.chimezie.tidy.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect

/** Coloured light behind the folder's path: a few colours melting into each other, with a fold of silk across them. */
enum class HeaderArt(val label: String, vararg hues: Long) {
    NONE("None"),
    /** Takes the app's own colour. */
    MATCH("My colour"),
    AURORA("Aurora", 0xFF14B8A6, 0xFF3B82F6, 0xFF8B5CF6),
    SUNSET("Sunset", 0xFFF97316, 0xFFEC4899, 0xFF7C3AED),
    OCEAN("Lagoon", 0xFF06B6D4, 0xFF2563EB, 0xFF22D3EE),
    BERRY("Berry", 0xFFE11D48, 0xFFA21CAF, 0xFFFB7185),
    MEADOW("Meadow", 0xFF22C55E, 0xFF0D9488, 0xFFA3E635),
    GOLD("Gold", 0xFFF59E0B, 0xFFEA580C, 0xFFFDE68A),
    ORCHID("Orchid", 0xFFD946EF, 0xFF6366F1, 0xFFF0ABFC),
    ICE("Ice", 0xFF7DD3FC, 0xFFA5B4FC, 0xFFE0F2FE),
    EMBER("Ember", 0xFFDC2626, 0xFF9F1239, 0xFFFB923C),
    MOON("Moonlight", 0xFF94A3B8, 0xFF475569, 0xFFCBD5E1);

    private val colors = hues.map { Color(it) }

    fun hues(accent: Color): List<Color> = if (this == MATCH) listOf(accent, accent.copy(alpha = .55f), accent) else colors

    companion object {
        /** The patterns of an earlier version are gone; whoever had one keeps some colour. */
        fun of(name: String) = entries.firstOrNull { it.name == name } ?: AURORA
    }
}

val Header = staticCompositionLocalOf { HeaderArt.NONE }

private fun DrawScope.light(hues: List<Color>, strength: Float) {
    if (hues.isEmpty()) return
    val w = size.width; val h = size.height
    fun glow(color: Color, x: Float, y: Float, reach: Float, much: Float) {
        val centre = Offset(w * x, h * y); val r = w * reach; val a = color.alpha * much * strength
        // Eased by hand: two stops alone leave a visible edge.
        drawCircle(Brush.radialGradient(0f to color.copy(alpha = a), .35f to color.copy(alpha = a * .68f), .7f to color.copy(alpha = a * .2f), 1f to color.copy(alpha = 0f), center = centre, radius = r), r, centre)
    }
    clipRect {
        glow(hues[0], .02f, .1f, .62f, .95f)
        glow(hues[1], .56f, -.3f, .56f, .9f)
        glow(hues[2], 1.02f, .3f, .58f, .85f)
        fun fold(from: Float, bend: Float, to: Float, depth: Float, much: Float) {
            val path = Path().apply {
                moveTo(0f, h * from); cubicTo(w * .3f, h * (from - bend), w * .62f, h * (to + bend), w, h * to)
                lineTo(w, h * (to + depth)); cubicTo(w * .62f, h * (to + bend + depth), w * .3f, h * (from - bend + depth), 0f, h * (from + depth)); close()
            }
            val top = minOf(from, to) * h
            drawPath(path, Brush.verticalGradient(listOf(Color.White.copy(alpha = much * strength), Color.Transparent), top, top + depth * h))
        }
        fold(.62f, .7f, .1f, .8f, .11f)
        fold(.2f, -.5f, .72f, .7f, .07f)
    }
}

/** Paints the chosen light behind the path, melting into the page below it. */
@Composable
fun Modifier.headerArt(): Modifier {
    val art = Header.current
    if (art == HeaderArt.NONE) return this
    val page = c.bg; val strength = if (c.dark) .62f else .5f; val hues = art.hues(c.accent)
    return drawWithCache {
        val fade = Brush.verticalGradient(0f to page.copy(alpha = 0f), .45f to page.copy(alpha = .18f), .8f to page.copy(alpha = .72f), 1f to page)
        onDrawBehind { light(hues, strength); drawRect(fade) }
    }
}

/** The same light, unfaded, for choosing it. */
@Composable
fun Modifier.headerSample(art: HeaderArt): Modifier {
    val hues = art.hues(c.accent); val strength = if (c.dark) .85f else .75f
    return drawWithCache { onDrawBehind { light(hues, strength) } }
}
