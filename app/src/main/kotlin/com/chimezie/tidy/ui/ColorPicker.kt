package com.chimezie.tidy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

private val quick = listOf(0xFFE11D48, 0xFFF97316, 0xFFEAB308, 0xFF22C55E, 0xFF14B8A6, 0xFF06B6D4, 0xFF3B82F6, 0xFF6366F1, 0xFFA855F7, 0xFFEC4899, 0xFF92400E, 0xFF64748B).map { Color(it) }

/** A chosen colour is kept as "#RRGGBB". */
fun hex(color: Color) = "#%06X".format(color.toArgb() and 0xFFFFFF)

fun parseHex(text: String): Color? = text.takeIf { it.length == 7 && it[0] == '#' }?.substring(1)?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

private fun hsv(color: Color) = FloatArray(3).also { android.graphics.Color.colorToHSV(color.toArgb(), it) }

/** A shade of [color] that stands out on the page: darkened for white, lightened for black. */
fun readable(color: Color, dark: Boolean): Color {
    val v = hsv(color)
    var s = v[1]; var light = v[2]
    var out = color
    var tries = 0
    while (tries++ < 20 && contrast(out, if (dark) Color.Black else Color.White) < 4.5f) {
        if (dark) { light = (light + .06f).coerceAtMost(1f); if (light >= 1f) s = (s - .08f).coerceAtLeast(0f) } else light = (light - .05f).coerceAtLeast(0f)
        out = Color.hsv(v[0], s, light)
    }
    return out
}

private fun contrast(a: Color, b: Color): Float {
    fun lum(c: Color): Float {
        fun part(x: Float) = if (x <= .03928f) x / 12.92f else Math.pow((x + .055) / 1.055, 2.4).toFloat()
        return .2126f * part(c.red) + .7152f * part(c.green) + .0722f * part(c.blue)
    }
    val x = lum(a) + .05f; val y = lum(b) + .05f
    return if (x > y) x / y else y / x
}

/** Ready colours to tap, then hue, strength and brightness to mix your own. */
@Composable
fun ColorPicker(current: String, pick: (String) -> Unit) {
    val start = remember(current) { hsv(parseHex(current) ?: Color(0xFF3B82F6)) }
    var hue by remember(current) { mutableFloatStateOf(start[0]) }
    var strength by remember(current) { mutableFloatStateOf(start[1]) }
    var bright by remember(current) { mutableFloatStateOf(start[2]) }
    val save = { pick(hex(Color.hsv(hue, strength, bright))) }
    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
        for (row in quick.chunked(6)) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            for (q in row) {
                val o = current == hex(q)
                Box(Modifier.size(44.dp).semantics { contentDescription = "Colour ${hex(q)}"; stateDescription = if (o) "Selected" else "Not selected" }.tap(sink = .85f) { pick(hex(q)) }
                    .border(2.5.dp, if (o) c.ink else Color.Transparent, CircleShape).padding(5.dp).background(q, CircleShape), Alignment.Center) { if (o) Icon(Ic.CHECK, 18.dp, Color.White, 3f) }
            }
        }
        Track("Hue", hue / 360f, List(7) { Color.hsv(it * 60f % 360f, .85f, .95f) }, { hue = it * 359.9f }, save)
        Track("Strength", strength, listOf(Color.hsv(hue, 0f, bright), Color.hsv(hue, 1f, bright)), { strength = it }, save)
        Track("Brightness", bright, listOf(Color.hsv(hue, strength, .15f), Color.hsv(hue, strength, 1f)), { bright = .15f + it * .85f }, save)
    }
}

/** A bar of colour to drag along. The colour is applied when the finger lifts. */
@Composable
private fun Track(label: String, at: Float, colors: List<Color>, move: (Float) -> Unit, done: () -> Unit) {
    val moving by rememberUpdatedState(move); val finished by rememberUpdatedState(done)
    Canvas(
        Modifier.fillMaxWidth().height(36.dp).semantics {
            contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
            setProgress { moving(it.coerceIn(0f, 1f)); finished(); true }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                fun to(x: Float) = moving((x / size.width).coerceIn(0f, 1f))
                to(down.position.x); down.consume()
                horizontalDrag(down.id) { to(it.position.x); it.consume() }
                finished()
            }
        },
    ) {
        val h = 18.dp.toPx(); val top = (size.height - h) / 2
        drawRoundRect(Brush.horizontalGradient(colors), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
        val r = 13.dp.toPx(); val x = r + (size.width - 2 * r) * at.coerceIn(0f, 1f)
        drawCircle(Color.White, r, Offset(x, size.height / 2))
        drawCircle(Color(0x40000000), r, Offset(x, size.height / 2), style = Stroke(1.5.dp.toPx()))
    }
}
