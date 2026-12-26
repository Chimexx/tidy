package com.chimezie.tidy.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.R

@Immutable
data class Palette(
    val dark: Boolean, val bg: Color, val ink: Color, val mute: Color, val line: Color, val fill: Color,
    val glass: Color, val edge: Color, val shadow: Color, val off: Color, val scrim: Color,
)

val Light = Palette(false, Color.White, Color(0xFF0C0C10), Color(0xFF5A5A63), Color(0xFFE4E4E9), Color(0xFFF3F3F5), Color(0xB3FFFFFF), Color(0xCCFFFFFF), Color(0x29141428), Color(0xFFA3A3A9), Color(0x24000000))
val Dark = Palette(true, Color.Black, Color.White, Color(0xFFC4C4CE), Color(0xFF34343B), Color(0xFF1B1B20), Color(0xBD26262D), Color(0x2EFFFFFF), Color(0x99000000), Color(0xFF6B6B73), Color(0x3D000000))
val Blue = Color(0xFF2F5BFF)

val Colors = staticCompositionLocalOf { Light }
val c: Palette @Composable get() = Colors.current

@OptIn(ExperimentalTextApi::class)
private fun face(w: Int) = Font(R.font.onest, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Onest = FontFamily(face(400), face(500), face(600), face(700))

/** All text goes through here. [lines] = 1 never wraps; it ends in "…" when it can't fit. */
@Composable
fun T(
    text: String, modifier: Modifier = Modifier, size: TextUnit = 16.sp, weight: Int = 400, color: Color = c.ink,
    lines: Int = 1, align: TextAlign = TextAlign.Start, tight: Boolean = false, mono: Boolean = false,
) = BasicText(
    // Someone who has turned their phone's text size up gets another line rather than cut words.
    text, modifier, maxLines = if (LocalDensity.current.fontScale > 1.05f) lines + 1 else lines, overflow = TextOverflow.Ellipsis,
    style = TextStyle(
        color = color, fontFamily = Onest, fontWeight = FontWeight(weight), fontSize = size, textAlign = align,
        lineHeight = if (tight) 1.12.em else 1.35.em, letterSpacing = if (tight) (-0.025).em else 0.em,
        lineBreak = LineBreak.Simple, fontFeatureSettings = if (mono) "tnum" else null,
    ),
)

/** A short centred name that gets a little smaller before it is cut, and never breaks onto a second line. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, size: Float = 15f) {
    var shrink by remember(text) { mutableFloatStateOf(1f) }
    BasicText(
        text, modifier, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        style = TextStyle(color = c.ink, fontFamily = Onest, fontWeight = FontWeight.SemiBold, fontSize = (size * shrink).sp, textAlign = TextAlign.Center),
        onTextLayout = { if (it.hasVisualOverflow && shrink > 0.75f) shrink -= 0.05f },
    )
}

/** A title that shrinks a little to stay on one line instead of wrapping. */
@Composable
fun Title(text: String, modifier: Modifier = Modifier, size: Float = 30f, align: TextAlign = TextAlign.Start) {
    var shrink by remember(text) { mutableFloatStateOf(1f) }
    var ready by remember(text) { mutableFloatStateOf(0f) }
    BasicText(
        text, modifier.drawWithContent { if (ready == 1f) drawContent() }, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        style = TextStyle(color = c.ink, fontFamily = Onest, fontWeight = FontWeight.Bold, fontSize = (size * shrink).sp, lineHeight = 1.12.em, letterSpacing = (-0.03).em, textAlign = align),
        onTextLayout = { if (it.hasVisualOverflow && shrink > 0.6f) shrink -= 0.05f else ready = 1f },
    )
}

@Composable fun Sub(text: String, modifier: Modifier = Modifier, color: Color = c.mute, lines: Int = 1) = T(text, modifier, 15.sp, 400, color, lines)

/** Outline icons on a 24-unit grid. */
enum class Ic(val d: String) {
    DOWN("M12 4v11m0 0-4.5-4.5M12 15l4.5-4.5M5 20h14"),
    SHOT("M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3"),
    CHAT("M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-8l-5 4v-4H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z"),
    DOC("M7 3h7l4 4v14H7zM14 3v4h4M10 12h5M10 16h5"),
    CAMERA("M4 8h3.5l1.5-2.5h6L16.5 8H20v11H4zM12 16.5a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4z"),
    LINK("M8 7.5l8 9-4 3.5V4l4 3.5-8 9"),
    FOLDER("M3 7a2 2 0 0 1 2-2h4l2 2.5h8a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
    TRAY("M4 13l2.5-8h11L20 13v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1zM4 13h4.5l1.5 2.5h4l1.5-2.5H20"),
    RULES("M4 8h8M18 8h2M4 16h2M12 16h8M15 10.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM9 18.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"),
    HISTORY("M4.5 9A8 8 0 1 1 4 12.5M4 4.5V9h4.5M12 8v4.5l3 1.8"),
    SEARCH("M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM20 20l-4-4"),
    GEAR("M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4zM10.4 3h3.2l.5 2.6 1.9 1.1 2.5-.9 1.6 2.8-2 1.7v2.4l2 1.7-1.6 2.8-2.5-.9-1.9 1.1-.5 2.6h-3.2l-.5-2.6L8 16.3l-2.5.9-1.6-2.8 2-1.7v-2.4l-2-1.7 1.6-2.8 2.5.9 1.9-1.1z"),
    BACK("M15 5l-7 7 7 7"), NEXT("M9 5l7 7-7 7"), CHECK("M5 12.5l4.5 4.5L19 7.5"), PLUS("M12 5v14M5 12h14"), CLOSE("M7 7l10 10M17 7L7 17"),
    SORT("M4 6h11M4 12h7M4 18h4M18 6v12m0 0-3-3m3 3 3-3"),
    LOCK("M7 11V8a5 5 0 0 1 10 0v3M6 11h12v9H6z"), UNDO("M9 14L4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3"), REDO("M4 12a8 8 0 1 0 2.5-5.8M4 4v4.5h4.5"),
    TRASH("M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13"), CLOCK("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3.5 2"),
    MUSIC("M9 18V6l10-2v12M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM19 16a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z"),
    PICTURE("M4 5h16v14H4zM4 16l5-5 4 4 2.5-2.5L20 17"), BELL("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15zM10 21h4"),
    TAP("M12 20v-7M8 10a4 4 0 1 1 8 0M5 11a7 7 0 1 1 14 0M9 20h6"), COPY("M9 9h11v11H9zM5 15H4V4h11v1"),
    PAUSE("M9 6v12M15 6v12"), ALERT("M12 7v6.5M12 17.2v.1"),
    OPEN("M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"),
    SHARE("M12 15V4m0 0L8 8m4-4 4 4M5 13v6a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-6"),
    MOVE("M3 7a2 2 0 0 1 2-2h4l2 2.5h8a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM9 13h6m0 0-2.2-2.2M15 13l-2.2 2.2"),
    PEN("M4 20l1-4.5L16 4.5l3.5 3.5L8.5 19zM13.5 7l3.5 3.5"), UP("M12 19V5m0 0-6 6m6-6 6 6"),
    LIST("M9 6h11M9 12h11M9 18h11M4.5 6h.1M4.5 12h.1M4.5 18h.1"), CARD("M8 4h8a1.5 1.5 0 0 1 1.5 1.5v13A1.5 1.5 0 0 1 16 20H8a1.5 1.5 0 0 1-1.5-1.5v-13A1.5 1.5 0 0 1 8 4zM3 7v10M21 7v10"),
    EYE("M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"), PLAY("M8 5.5l10 6.5-10 6.5z"), GO("M5 12h14m0 0-5-5m5 5-5 5");

    val path by lazy { PathParser().parsePathString(d).toPath() }
}

@Composable
fun Icon(ic: Ic, size: Dp = 22.dp, color: Color = c.ink, weight: Float = 1.8f, modifier: Modifier = Modifier, fill: Float = 0f) =
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) {
            if (fill > 0f) drawPath(ic.path, color.copy(alpha = fill))
            drawPath(ic.path, color, style = Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
