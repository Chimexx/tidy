package com.chimezie.tidy.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import kotlin.random.Random

private enum class Shapes { PLAIN, GLOW, WAVES, BUBBLES, STRIPES, CONFETTI, PEAKS, RINGS, TILES, DOTS }

/** The patterns a header can wear: a shape painted in a set of colours. */
enum class HeaderArt(val label: String, private val shapes: Shapes, vararg hues: Long) {
    NONE("None", Shapes.PLAIN),
    AURORA("Aurora", Shapes.GLOW, 0xFF0F766E, 0xFF22D3EE, 0xFF8B5CF6, 0xFF34D399),
    SUNSET("Sunset", Shapes.PEAKS, 0xFFF97316, 0xFFFB7185, 0xFFFACC15, 0xFF7C3AED),
    OCEAN("Ocean", Shapes.WAVES, 0xFF1D4ED8, 0xFF0EA5E9, 0xFF22D3EE, 0xFF99F6E4),
    CONFETTI("Confetti", Shapes.CONFETTI, 0xFFEF4444, 0xFFF59E0B, 0xFF10B981, 0xFF3B82F6, 0xFFEC4899),
    BUBBLES("Bubbles", Shapes.BUBBLES, 0xFFDB2777, 0xFF9333EA, 0xFF2563EB, 0xFFF472B6),
    CANDY("Candy", Shapes.STRIPES, 0xFFF9A8D4, 0xFFC4B5FD, 0xFF93C5FD, 0xFF6EE7B7, 0xFFFDE68A),
    TROPIC("Tropic", Shapes.WAVES, 0xFF15803D, 0xFF84CC16, 0xFFFACC15, 0xFFF97316),
    NEON("Neon", Shapes.RINGS, 0xFF1E0B4B, 0xFFF0ABFC, 0xFF22D3EE, 0xFFA3E635),
    MOSAIC("Mosaic", Shapes.TILES, 0xFFEA580C, 0xFFDC2626, 0xFF7E22CE, 0xFF0D9488, 0xFFEAB308),
    BERRY("Berry", Shapes.GLOW, 0xFF831843, 0xFFF43F5E, 0xFFA855F7, 0xFFFB923C),
    PARTY("Party", Shapes.DOTS, 0xFF312E81, 0xFFFDE047, 0xFFFB7185, 0xFF5EEAD4);

    private val colors = hues.map { Color(it) }

    fun DrawScope.paint() {
        if (shapes == Shapes.PLAIN) return
        val w = size.width; val h = size.height; val base = colors[0]
        fun at(i: Int) = colors[1 + i % (colors.size - 1)]
        // The same every time, so the pattern holds still while the screen redraws.
        val random = Random(ordinal * 31 + 7)
        fun any() = colors[random.nextInt(colors.size)]
        drawRect(Brush.linearGradient(listOf(base, lerpTo(base, at(0))), Offset.Zero, Offset(w, h)))
        when (shapes) {
            Shapes.GLOW -> for (i in 0 until 5) {
                val centre = Offset(w * (i + .5f) / 5 + random.nextFloat() * w * .1f, h * random.nextFloat()); val r = h * (1f + random.nextFloat())
                drawCircle(Brush.radialGradient(listOf(at(i).copy(alpha = .85f), Color.Transparent), centre, r), r, centre)
            }
            Shapes.WAVES -> for (i in 0 until 3) {
                val y = h * (.35f + .22f * i); val a = h * .16f; val step = w / 3
                val path = Path().apply {
                    moveTo(0f, y)
                    for (n in 0 until 3) quadraticTo(step * n + step / 2, y + if ((n + i) % 2 == 0) -a else a, step * (n + 1), y)
                    lineTo(w, h); lineTo(0f, h); close()
                }
                drawPath(path, at(i).copy(alpha = .8f))
            }
            Shapes.BUBBLES -> for (i in 0 until 22) drawCircle(any().copy(alpha = .35f + random.nextFloat() * .4f), h * (.06f + random.nextFloat() * .3f), Offset(w * random.nextFloat(), h * random.nextFloat()))
            Shapes.STRIPES -> {
                val band = 34.dp.toPx(); var x = -h; var i = 0
                while (x < w) {
                    drawPath(Path().apply { moveTo(x, h); lineTo(x + h, 0f); lineTo(x + h + band, 0f); lineTo(x + band, h); close() }, colors[i % colors.size])
                    x += band; i++
                }
            }
            Shapes.CONFETTI -> for (i in 0 until 90) {
                val p = Offset(w * random.nextFloat(), h * random.nextFloat()); val s = 4.dp.toPx() + random.nextFloat() * 6.dp.toPx()
                if (i % 2 == 0) drawCircle(any(), s / 2, p) else drawLine(any(), p, p + Offset(s, s * (random.nextFloat() - .5f) * 2), 3.dp.toPx())
            }
            Shapes.PEAKS -> for (i in 0 until 3) {
                val top = h * (.3f + .2f * i)
                drawPath(Path().apply {
                    moveTo(0f, h); lineTo(0f, top + h * .2f)
                    for (n in 0..4) lineTo(w * (n + .5f) / 5, top + if ((n + i) % 2 == 0) -h * .14f else h * .14f)
                    lineTo(w, top); lineTo(w, h); close()
                }, at(i).copy(alpha = .78f))
            }
            Shapes.RINGS -> for (i in 0 until 9) {
                val centre = Offset(w * random.nextFloat(), h * random.nextFloat())
                for (k in 1..3) drawCircle(at(i).copy(alpha = .8f / k), h * .14f * k, centre, style = Stroke(2.5.dp.toPx()))
            }
            Shapes.TILES -> {
                val side = 30.dp.toPx(); var y = 0f
                while (y < h) {
                    var x = 0f
                    while (x < w) {
                        val flip = random.nextBoolean()
                        drawPath(Path().apply { moveTo(x, y); lineTo(x + side, if (flip) y else y + side); lineTo(x, y + side); close() }, any())
                        drawRect(any().copy(alpha = .35f), Offset(x, y), Size(side, side))
                        x += side
                    }
                    y += side
                }
            }
            Shapes.DOTS -> {
                val gap = 22.dp.toPx(); var row = 0; var y = gap / 2
                while (y < h) {
                    var x = if (row % 2 == 0) gap / 2 else gap
                    while (x < w) { drawCircle(any(), 3.5.dp.toPx(), Offset(x, y)); x += gap }
                    y += gap; row++
                }
            }
            Shapes.PLAIN -> Unit
        }
    }

    private fun lerpTo(a: Color, b: Color) = androidx.compose.ui.graphics.lerp(a, b, .55f)

    companion object { fun of(name: String) = entries.firstOrNull { it.name == name } ?: NONE }
}

val Header = staticCompositionLocalOf { HeaderArt.NONE }

/** Paints the chosen pattern behind a header, softened enough for its words to read, and fading into the page. */
@Composable
fun Modifier.headerArt(): Modifier {
    val art = Header.current
    if (art == HeaderArt.NONE) return this
    val page = c.bg; val dark = c.dark
    return drawWithCache {
        val fade = Brush.verticalGradient(0f to page.copy(alpha = if (dark) .38f else .5f), .65f to page.copy(alpha = if (dark) .5f else .62f), 1f to page)
        onDrawBehind {
            clipRect { with(art) { paint() } }
            drawRect(fade)
        }
    }
}
