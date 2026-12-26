package com.chimezie.tidy.ui

import androidx.compose.runtime.mutableStateOf
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.AlignmentLine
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
    val dark: Boolean, val bg: Color, val ink: Color, val mute: Color, val line: Color, val fill: Color, val strip: Color,
    val glass: Color, val edge: Color, val shadow: Color, val off: Color, val scrim: Color,
    /** The chosen colour, what is written on it, and the softer one that plain folders are drawn in. */
    val accent: Color, val onAccent: Color, val tint: Color, val danger: Color,
    /** How much of a kind's colour goes into the plate behind a glass file. */
    val plate: Float,
)

/** A colour theme: its accent on white, its accent on black, and its folders. */
enum class Accent(val label: String, val light: Color, val night: Color, val tint: Color) {
    OCEAN("Ocean", Color(0xFF2F5BFF), Color(0xFF8FB0FF), Color(0xFF4C7DFF)), FOREST("Forest", Color(0xFF1A7A52), Color(0xFF7FD6AC), Color(0xFF2FA57F)),
    SUNSET("Sunset", Color(0xFFB9430F), Color(0xFFFFAB82), Color(0xFFF5793B)), PLUM("Plum", Color(0xFF7A3FD0), Color(0xFFC3A1FF), Color(0xFF8A5CF0)),
    ROSE("Rose", Color(0xFFC4265F), Color(0xFFFF9DBD), Color(0xFFEE4F85)), SAND("Sand", Color(0xFF7C5F18), Color(0xFFE2C57F), Color(0xFFCF9F34)),
    MONO("Mono", Color(0xFF3C3C43), Color(0xFFD6D6DC), Color(0xFF7C7C86)),
    /** Takes its colours from the phone's wallpaper, on Android 12 and later. */
    WALLPAPER("Wallpaper", Color(0xFF3F6F77), Color(0xFF9FCFD6), Color(0xFF5E8F96));

    companion object { fun of(label: String) = entries.firstOrNull { it.label == label } ?: OCEAN }
}

private val LightBase = Palette(
    false, Color.White, Color(0xFF0C0C10), Color(0xFF5F5F68), Color(0xFFE6E6EA), Color(0xFFF4F4F6), Color(0xFFE9E9EE), Color(0xB8FFFFFF), Color(0xD9FFFFFF), Color(0x29141428), Color(0xFFA3A3A9), Color(0x6B000000),
    Accent.OCEAN.light, Color.White, Accent.OCEAN.tint, Color(0xFFB3261E), .46f,
)
private val DarkBase = Palette(
    true, Color.Black, Color(0xFFFAFAFA), Color(0xFFABABB4), Color(0xFF2B2B30), Color(0xFF121214), Color(0xFF1D1D22), Color(0xC2222227), Color(0x26FFFFFF), Color(0x99000000), Color(0xFF6B6B73), Color(0x6B000000),
    Accent.OCEAN.night, Color(0xFF0B0B10), Accent.OCEAN.tint, Color(0xFFFF8F80), .30f,
)

fun palette(dark: Boolean, grey: Boolean, accent: Color, tint: Color): Palette {
    val base = if (!dark) LightBase else if (grey) DarkBase.copy(bg = Color(0xFF17171A), fill = Color(0xFF222226), line = Color(0xFF38383E), strip = Color(0xFF2B2B31)) else DarkBase
    return base.copy(accent = accent, tint = tint)
}

val Light = LightBase
val Dark = DarkBase

val Colors = staticCompositionLocalOf { Light }
val c: Palette @Composable get() = Colors.current

@OptIn(ExperimentalTextApi::class)
private fun face(w: Int) = Font(R.font.onest, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Onest = FontFamily(face(400), face(500), face(600), face(700))

/**
 * Makes a line of text exactly as tall as its capitals and figures, so that centring it centres what is seen.
 * A font's own box has uneven room above and below, which shows in a small pill, more so at some screen sizes.
 */
fun Modifier.midCaps(size: TextUnit) = layout { text, room ->
    val p = text.measure(room.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val caps = (size.toPx() * CAPS).roundToInt(); val base = p[FirstBaseline]
    if (base == AlignmentLine.Unspecified) layout(p.width, p.height) { p.place(0, 0) } else layout(p.width, caps) { p.place(0, caps - base) }
}

/** How tall Onest's capitals and figures are for its size. */
private const val CAPS = .707f

/** All text goes through here. One line stays one line and ends in "…" when it can't fit, however large the phone's text is. */
@Composable
fun T(
    text: String, modifier: Modifier = Modifier, size: TextUnit = 16.sp, weight: Int = 400, color: Color = c.ink,
    lines: Int = 1, align: TextAlign = TextAlign.Start, tight: Boolean = false, mono: Boolean = false, grow: Boolean = lines > 1,
) = BasicText(
    // Sentences get another line when the phone's text size is turned up, rather than losing words.
    text, modifier, maxLines = if (grow && LocalDensity.current.fontScale > 1.05f) lines + 1 else lines, overflow = TextOverflow.Ellipsis,
    style = TextStyle(
        color = color, fontFamily = Onest, fontWeight = FontWeight(weight), fontSize = size, textAlign = align,
        lineHeight = if (tight) 1.12.em else 1.35.em, letterSpacing = if (tight) (-0.025).em else 0.em,
        lineBreak = LineBreak.Simple, fontFeatureSettings = if (mono) "tnum" else null,
    ),
)

/** A name that keeps its ending when it is too long, since that is where the type and the number of an episode are. */
@Composable
fun Name(text: String, modifier: Modifier = Modifier, size: TextUnit = 16.sp, weight: Int = 400, color: Color = c.ink) {
    var shown by remember(text) { mutableStateOf(text) }
    BasicText(
        shown, modifier, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        style = TextStyle(color = color, fontFamily = Onest, fontWeight = FontWeight(weight), fontSize = size, lineHeight = 1.35.em),
        onTextLayout = {
            if (it.hasVisualOverflow && shown == text) {
                val fits = it.getLineEnd(0, visibleEnd = true); val tail = minOf(10, fits / 2)
                if (fits > 8) shown = text.take(fits - tail - 2).trimEnd(' ', '.', '-', '_') + "…" + text.takeLast(tail).trimStart(' ', '.')
            }
        },
    )
}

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

@Composable fun Sub(text: String, modifier: Modifier = Modifier, color: Color = c.mute, lines: Int = 1) = T(text, modifier, 14.sp, 400, color, lines)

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
    HOME("M4 11l8-6.5 8 6.5v8a1 1 0 0 1-1 1h-4.5v-5.5h-5V20H5a1 1 0 0 1-1-1z"), WAND("M5 19L15.5 8.5M13.5 6.5l4 4M18 3v3M16.5 4.5h3M7 5v3M5.5 6.5h3M19 14v3M17.5 15.5h3"),
    NEWF("M3 7a2 2 0 0 1 2-2h4l2 2.5h8a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2zM12 10.5v5M9.5 13h5"),
    ROWS("M9 6h11M9 12h11M9 18h11M4.5 6h.1M4.5 12h.1M4.5 18h.1"), LINES("M4 6h16M4 10h16M4 14h16M4 18h16"), GRID("M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z"), BIG("M4 4h16v7H4zM4 14h16v6H4z"),
    PHONE("M8 3h8a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 16 21H8a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 8 3zM11 17.5h2"), SD("M9 3h8a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V6zM10 7v3M13 7v3"),
    MAP("M4 4h9v16H4zM13 4h7v9h-7zM13 13h7v7h-7z"), MORE("M5.5 12h.1M12 12h.1M18.5 12h.1"), DOTS("M12 5.5v.1M12 12v.1M12 18.5v.1"), INFO("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v5.5M12 7.6v.1"),
    STAR("M12 4l2.4 5 5.6.7-4.1 3.8 1.1 5.5-5-2.8-5 2.8 1.1-5.5L4 9.7 9.6 9z"), PAINT("M12 3a9 9 0 1 0 0 18c1.5 0 2-1 1.5-2.2-.6-1.5.3-2.8 2-2.8H18a3 3 0 0 0 3-3c0-5.5-4-10-9-10zM7.5 12h.1M10 8h.1M15 8h.1"),
    ZIP("M6 3h12v18H6zM12 3v2M12 7v2M12 11v2M10.5 15h3v3.5h-3z"), APK("M5 17a7 7 0 0 1 14 0zM8 10.5L6.5 8M16 10.5L17.5 8M9.5 14h.1M14.5 14h.1"), TEXT("M5 6h14M12 6v13M9 19h6"),
    TRASH("M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13"), CLOCK("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3.5 2"),
    MUSIC("M9 18V6l10-2v12M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM19 16a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z"),
    PICTURE("M4 5h16v14H4zM4 16l5-5 4 4 2.5-2.5L20 17"), BELL("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15zM10 21h4"),
    TAP("M12 20v-7M8 10a4 4 0 1 1 8 0M5 11a7 7 0 1 1 14 0M9 20h6"), COPY("M9 9h11v11H9zM5 15H4V4h11v1"),
    CHEVRON("M6 9.5l6 6 6-6"), MIC("M12 15a3.2 3.2 0 0 0 3.2-3.2V6.2a3.2 3.2 0 0 0-6.4 0v5.6A3.2 3.2 0 0 0 12 15zM5.8 11.8a6.2 6.2 0 0 0 12.4 0M12 18v3"),
    PASTE("M9 3.5h6V7H9zM9 5H5.5v15h13V5H15"), DOWN_PLAIN("M12 5v14m0 0-6-6m6 6 6-6"),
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
