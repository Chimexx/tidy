package com.chimezie.tidy.ui

import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.browse.Entry

/** The ways folders and files can be drawn. Each works for both, and they are chosen apart. */
enum class IconStyle(val label: String) {
    GLASS("Glass"), FLAT("Flat"), OUTLINE("Outline"), PAPER("Paper"), SOFT("Soft");

    companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } ?: GLASS }
}

val FolderStyle = staticCompositionLocalOf { IconStyle.GLASS }
val FileStyle = staticCompositionLocalOf { IconStyle.GLASS }

/** The colour and picture of each sort of file. */
fun Kind.hue(name: String): Color = when {
    name.startsWith(".") -> Color(0xFF7C7C86)
    else -> when (this) {
        Kind.IMAGE -> Color(0xFFEC4F7C); Kind.VIDEO -> Color(0xFF8B4FE0); Kind.MUSIC -> Color(0xFF5B6CF0); Kind.DOC -> Color(0xFFE29A2F)
        Kind.PDF -> Color(0xFFE2493B); Kind.APP -> Color(0xFF6FAE1E); Kind.ARCHIVE -> Color(0xFFA9793F); Kind.OTHER -> Color(0xFF7C7C86)
    }
}

val Kind.mark: Ic get() = when (this) {
    Kind.IMAGE -> Ic.PICTURE; Kind.VIDEO -> Ic.PLAY; Kind.MUSIC -> Ic.MUSIC; Kind.PDF, Kind.DOC -> Ic.DOC; Kind.APP -> Ic.APK; Kind.ARCHIVE -> Ic.ZIP; Kind.OTHER -> Ic.TEXT
}

/** The little picture some well-known folders carry. */
fun folderMark(name: String): Ic? = when (name.lowercase()) {
    "download", "downloads" -> Ic.DOWN
    "dcim", "camera" -> Ic.CAMERA
    "pictures", "screenshots" -> Ic.PICTURE
    "music", "audio" -> Ic.MUSIC
    "movies", "video", "videos" -> Ic.PLAY
    "documents" -> Ic.DOC
    else -> null
}

private fun DrawScope.glyph(path: Path, left: Float, top: Float, size: Float, width: Float, color: Color) =
    translate(left, top) { scale(size / 24f, Offset.Zero) { drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }

@Composable private fun parsed(ic: Ic?) = remember(ic) { ic?.let { PathParser().parsePathString(it.d).toPath() } }

private fun DrawScope.round(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float) = drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r))

private fun DrawScope.outline(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float, width: Float) = drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r), style = Stroke(width))

/** The outline of a folder with its tab, 10 by 8.4 [u]. */
private fun shell(u: Float, inset: Float) = Path().apply {
    val l = inset; val t = .6f * u + inset; val r = 10f * u - inset; val b = 8.3f * u - inset; val k = 1.3f * u; val step = 1.2f * u
    moveTo(l, t + k); quadraticTo(l, t, l + k, t); lineTo(3.4f * u, t); quadraticTo(4f * u, t, 4.4f * u, t + step * .5f); lineTo(4.9f * u, t + step)
    lineTo(r - k, t + step); quadraticTo(r, t + step, r, t + step + k); lineTo(r, b - k); quadraticTo(r, b, r - k, b); lineTo(l + k, b); quadraticTo(l, b, l, b - k); close()
}

/** A folder in the chosen style, drawn rather than layered so long lists stay smooth. [em] is a tenth of its width. */
@Composable
fun FolderArt(color: Color, em: Dp, modifier: Modifier = Modifier, icon: Ic? = null, papers: Boolean = true, style: IconStyle = FolderStyle.current) {
    val mark = parsed(icon); val dark = c.dark
    Canvas(modifier.size(em * 10, em * 8.4f)) {
        val u = size.width / 10f
        when (style) {
            IconStyle.GLASS -> Unit
            IconStyle.FLAT -> {
                drawPath(shell(u, 0f), lerp(color, Color.Black, .24f))
                round(color, 0f, 2.9f * u, 10f * u, 5.4f * u, 1.3f * u)
                if (mark != null) glyph(mark, 3.2f * u, 3.8f * u, 3.6f * u, 2.3f, Color.White)
                return@Canvas
            }
            IconStyle.OUTLINE -> {
                val ink = if (dark) lerp(color, Color.White, .25f) else color; val w = .75f * u
                drawPath(shell(u, w / 2), ink.copy(alpha = .12f)); drawPath(shell(u, w / 2), ink, style = Stroke(w, join = StrokeJoin.Round))
                if (mark != null) glyph(mark, 3.2f * u, 3.4f * u, 3.6f * u, 2.3f, ink)
                return@Canvas
            }
            IconStyle.PAPER -> {
                drawPath(shell(u, 0f), lerp(color, Color.Black, .3f))
                if (papers) { round(Color(0xFFDADCE6), 1.1f * u, .2f * u, 7f * u, 6f * u, .5f * u); round(Color.White, 1.9f * u, .9f * u, 7.2f * u, 6f * u, .5f * u); for (i in 0..1) round(Color(0xFFC3C6D2), 2.8f * u, (1.9f + i) * u, (4.6f - 1.4f * i) * u, .38f * u, .19f * u) }
                round(color, 0f, 4.2f * u, 10f * u, 4.1f * u, 1.2f * u)
                if (mark != null) glyph(mark, 3.5f * u, 4.75f * u, 3f * u, 2.4f, Color.White)
                return@Canvas
            }
            IconStyle.SOFT -> {
                round(color.copy(alpha = if (dark) .36f else .18f), .8f * u, 0f, 8.4f * u, 8.4f * u, 2.4f * u)
                val ink = if (dark) lerp(color, Color.White, .4f) else color
                translate(2.55f * u, 2.1f * u) { drawPath(shell(.49f * u, 0f), ink) }
                if (mark != null) glyph(mark, 4.1f * u, 3.55f * u, 1.8f * u, 3f, if (dark) Color(0xFF17171A) else Color.White)
                return@Canvas
            }
        }
        val back = lerp(color, Color.Black, .22f)
        // Back and its tab.
        round(back, 0f, .5f * u, 4.6f * u, 2.6f * u, u)
        round(back, 0f, 1.5f * u, 10f * u, 6.8f * u, 1.3f * u)
        if (papers) {
            rotate(-5f, Offset(4.2f * u, 4f * u)) { round(Color(0xFFE9EAF2), u, 1.5f * u, 6.4f * u, 5f * u, .7f * u) }
            rotate(4f, Offset(5.8f * u, 3.8f * u)) { round(Color.White, 2.6f * u, 1.3f * u, 6.4f * u, 5f * u, .7f * u) }
        }
        val top = 2.9f * u
        round(color.copy(alpha = .84f), 0f, top, 10f * u, 5.5f * u, 1.5f * u)
        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .34f), Color.Transparent), top, top + 1.6f * u), Offset(0f, top), Size(10f * u, 5.5f * u), CornerRadius(1.5f * u))
        drawRoundRect(Color.White.copy(alpha = .16f), Offset(0f, top), Size(10f * u, 5.5f * u), CornerRadius(1.5f * u), style = Stroke(1.dp.toPx()))
        // The stroke width is in the icon's own units, so it grows with the folder.
        if (mark != null) glyph(mark, 5.8f * u, 4.3f * u, 3.3f * u, 2.3f, Color.White)
    }
}

/** A tile in the chosen style, for a file with no picture of its own and for the app's own rows. */
@Composable
fun GlassArt(color: Color, icon: Ic, em: Dp, modifier: Modifier = Modifier, style: IconStyle = FileStyle.current) {
    val mark = parsed(icon); val plate = c.plate; val dark = c.dark
    Canvas(modifier.size(em * 10)) {
        val u = size.width / 10f
        when (style) {
            IconStyle.GLASS -> Unit
            IconStyle.FLAT -> {
                round(color, .7f * u, .7f * u, 8.6f * u, 8.6f * u, 2.3f * u)
                if (mark != null) glyph(mark, 2.5f * u, 2.5f * u, 5f * u, 2f, Color.White)
                return@Canvas
            }
            IconStyle.OUTLINE -> {
                val ink = if (dark) lerp(color, Color.White, .25f) else color; val w = .7f * u
                round(ink.copy(alpha = .12f), .7f * u, .7f * u, 8.6f * u, 8.6f * u, 2.3f * u); outline(ink, .7f * u + w / 2, .7f * u + w / 2, 8.6f * u - w, 8.6f * u - w, 2f * u, w)
                if (mark != null) glyph(mark, 2.6f * u, 2.6f * u, 4.8f * u, 2f, ink)
                return@Canvas
            }
            IconStyle.PAPER -> {
                // A sheet with its corner turned down, and a band in the file's colour.
                val l = 1.5f * u; val r = 8.5f * u; val t = .5f * u; val b = 9.5f * u; val k = 2.3f * u; val e = 1f * u
                val sheet = Path().apply { moveTo(l, t + e); quadraticTo(l, t, l + e, t); lineTo(r - k, t); lineTo(r, t + k); lineTo(r, b - e); quadraticTo(r, b, r - e, b); lineTo(l + e, b); quadraticTo(l, b, l, b - e); close() }
                drawPath(sheet, if (dark) Color(0xFFECEDF3) else Color(0xFFF1F2F7))
                if (!dark) drawPath(sheet, Color(0x1F000000), style = Stroke(1.dp.toPx()))
                drawPath(Path().apply { moveTo(r - k, t); lineTo(r, t + k); lineTo(r - k + .5f * u, t + k); quadraticTo(r - k, t + k, r - k, t + k - .5f * u); close() }, Color(0xFFC3C6D2))
                if (mark != null) glyph(mark, 2.9f * u, 3.6f * u, 4.2f * u, 2.4f, color)
                round(color, l + .9f * u, 8.2f * u, r - l - 1.8f * u, .55f * u, .28f * u)
                return@Canvas
            }
            IconStyle.SOFT -> {
                round(color.copy(alpha = if (dark) .36f else .18f), .7f * u, .7f * u, 8.6f * u, 8.6f * u, 2.5f * u)
                if (mark != null) glyph(mark, 2.5f * u, 2.5f * u, 5f * u, 2.1f, if (dark) lerp(color, Color.White, .55f) else color)
                return@Canvas
            }
        }
        rotate(-9f, Offset(4.7f * u, 4f * u)) { round(lerp(Color.White, color, plate), 1.5f * u, .5f * u, 6.4f * u, 7f * u, 1.4f * u) }
        val x = 1.3f * u; val y = 2.1f * u; val w = 7.9f * u; val h = 7.3f * u
        round(color.copy(alpha = .82f), x, y, w, h, 2.2f * u)
        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .34f), Color.Transparent), y, y + 2f * u), Offset(x, y), Size(w, h), CornerRadius(2.2f * u))
        drawRoundRect(Color.White.copy(alpha = .16f), Offset(x, y), Size(w, h), CornerRadius(2.2f * u), style = Stroke(1.dp.toPx()))
        if (mark != null) glyph(mark, x + (w - 4.4f * u) / 2, y + (h - 4.4f * u) / 2, 4.4f * u, 2.1f, Color.White)
    }
}

/**
 * The picture beside a row: a folder, a thumbnail for photos, videos, songs and apps, or a glass tile.
 * [width] is the space it takes.
 */
@Composable
fun EntryArt(e: Entry, width: Dp, modifier: Modifier = Modifier) {
    val em = width / 10
    val faded = if (e.hidden) modifier.alpha(.55f) else modifier
    if (e.folder) { FolderArt(c.tint, em, faded, folderMark(e.name), e.items != 0); return }
    val kind = Kind.of(e.name)
    if (kind !in setOf(Kind.IMAGE, Kind.VIDEO, Kind.MUSIC, Kind.APP)) { GlassArt(kind.hue(e.name), kind.mark, em, faded); return }
    FileThumb(FileItem(e.path, e.size, e.modified), width, faded)
}

/** The file's own picture, falling back to a glass tile while there is none. */
@Composable
fun FileThumb(f: FileItem, width: Dp, modifier: Modifier = Modifier, radius: Dp = width * .2f) {
    val picture = rememberPicture(f)
    Box(modifier.size(width), Alignment.Center) {
        if (picture == null) GlassArt(f.kind.hue(f.name), f.kind.mark, width / 10)
        else {
            androidx.compose.foundation.Image(picture, null, Modifier.size(width).clip(RoundedCornerShape(radius)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            if (f.kind == Kind.VIDEO) Canvas(Modifier.size(width * .46f)) {
                drawCircle(Color(0x80080812))
                val p = Ic.PLAY.path
                glyph(p, size.width * .22f, size.height * .22f, size.width * .56f, 2.4f, Color.White)
            }
        }
    }
}
