package com.chimezie.tidy.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Drawn stand-ins for files, used in folders and wherever a real thumbnail isn't available. */
enum class Paper { DOC, IMG, VID, AUD, APK, MEME1, MEME2, MEME3, MEME4, MEME5, MEME6 }

private val memes = mapOf(
    Paper.MEME1 to (Color(0xFFFFD34D) to Color(0xFF4C7DFF)), Paper.MEME2 to (Color(0xFFFF9D76) to Color(0xFF1FAE96)),
    Paper.MEME3 to (Color(0xFFB9E769) to Color(0xFF7A4DFF)), Paper.MEME4 to (Color.White to Color(0xFFF0553C)),
    Paper.MEME5 to (Color(0xFF8FD0FF) to Color(0xFF2A2A35)), Paper.MEME6 to (Color(0xFFFFB3CF) to Color(0xFFF2A900)),
)

/** [em] is the unit the marks are sized in, a fifth of a paper's usual width. */
fun DrawScope.paper(kind: Paper, em: Float, caption: Boolean = true) {
    val w = size.width; val h = size.height
    when (kind) {
        Paper.DOC -> {
            drawRect(Color.White)
            val lw = (w - 1.4f * em).coerceAtMost(3.6f * em)
            var y = 0.8f * em
            repeat(5) { if (y + 0.22f * em < h - 0.6f * em) drawRect(Color(0xFFC9CCD6), Offset(0.7f * em, y), Size(lw, 0.22f * em)); y += 0.8f * em }
        }
        Paper.IMG -> {
            drawRect(Color(0xFF8FD0FF))
            drawCircle(Color(0xFFFFF3B8), 0.55f * em, Offset(w * 0.72f, h * 0.26f))
            drawCircle(Color(0xFF2FA57F), 2.4f * em, Offset(w * 0.86f, h * 1.12f))
            drawCircle(Color(0xFF1D7A5F), 2.5f * em, Offset(w * 0.24f, h * 1.08f))
        }
        Paper.VID -> { drawRect(Color(0xFF3A3A46)); drawCircle(Color.White, 0.75f * em, center) }
        Paper.AUD -> {
            drawRect(Color(0xFFFFE1EC))
            val tall = floatArrayOf(.6f, 1.4f, 2.2f, 1.1f, 1.9f, 1.2f, .5f)
            val left = (w - (6 * .55f + .28f) * em) / 2
            val mid = if (h > 4.6f * em) 1.7f * em else h / 2
            tall.forEachIndexed { i, t -> drawRoundRect(Color(0xFFE8366F), Offset(left + i * .55f * em, mid - t * em / 2), Size(.28f * em, t * em), CornerRadius(.14f * em)) }
        }
        Paper.APK -> { drawRect(Color(0xFFD9F5EE)); drawCircle(Color(0xFF12A594), em, center) }
        else -> {
            val (face, back) = memes.getValue(kind)
            drawRect(back)
            val cy = if (caption) h * .64f else h * .52f
            val r = minOf(w, h) * if (caption) .28f else .3f
            drawCircle(face, r, Offset(w / 2, cy))
            for (x in listOf(-.4f, .4f)) drawCircle(Color(0xFF111111), r * .17f, Offset(w / 2 + x * r, cy - r * .22f))
            drawOval(Color(0xFF111111), Offset(w / 2 - r * .42f, cy + r * .2f), Size(r * .84f, r * .36f))
            if (caption) {
                drawRect(Color.White, size = Size(w, h * .29f))
                drawRect(Color(0xFF111111), Offset(w * .05f, h * .085f), Size(w * .7f, h * .05f))
                drawRect(Color(0xFF111111), Offset(w * .05f, h * .18f), Size(w * .48f, h * .05f))
            }
        }
    }
}

@Composable
fun PaperCard(kind: Paper, w: Dp, h: Dp, em: Dp, radius: Dp, modifier: Modifier = Modifier, caption: Boolean = true) =
    Canvas(modifier.size(w, h).clip(RoundedCornerShape(radius))) { paper(kind, em.toPx(), caption) }

private val back by lazy { PathParser().parsePathString("M0 12C0 5 5 0 12 0h22c4 0 7 1.5 9.5 4.5L47 9h41c7 0 12 5 12 12v45c0 7-5 12-12 12H12C5 78 0 73 0 66z").toPath() }

/** A glass-fronted folder, 10×8.4 [u]. The files show through its front, blurred. */
@Composable
fun Folder(color: Color, u: Dp, papers: List<Paper>, modifier: Modifier = Modifier, icon: Ic? = null, open: Boolean = false, mark: Ic? = null) {
    // In lists it is the same folder as everywhere else. Only the large ones that open and fill are built in layers.
    if (u <= 9.dp || FolderStyle.current != IconStyle.GLASS) return FolderArt(color, u, modifier, mark ?: icon, papers.isNotEmpty())
    val t by animateFloatAsState(if (open) 1f else 0f, spring(0.62f, Spring.StiffnessMediumLow), label = "open")
    val deep = lerp(color, Color.Black, .16f)
    Box(modifier.requiredSize(u * 10, u * 8.4f)) {
        Canvas(Modifier.fillMaxSize()) { scale(size.width / 100f, Offset.Zero) { translate(0f, 6f) { drawPath(back, deep) } } }
        Papers(papers, u, { t }, 0.dp)
        val front = RoundedCornerShape(u * 1.2f)
        Box(
            Modifier.offset(y = u * 3.1f).size(u * 10, u * 5.3f)
                .graphicsLayer { rotationX = -34f * t; transformOrigin = TransformOrigin(.5f, 1f); cameraDistance = 6f }
                .clip(front).background(deep),
        ) {
            if (papers.isNotEmpty()) Box(Modifier.fillMaxSize().blur(u * .42f, BlurredEdgeTreatment.Rectangle)) { Papers(papers, u, { t }, u * -3.1f, false) }
            Box(Modifier.fillMaxSize().background(if (papers.isEmpty()) color else color.copy(alpha = .74f)))
            Box(Modifier.fillMaxSize().border(1.dp, Brush.verticalGradient(0f to Color.White.copy(alpha = .5f), .25f to Color.White.copy(alpha = .12f), 1f to Color.White.copy(alpha = .1f)), front))
            if (icon != null) Icon(icon, u * 1.9f, Color.White, 2.1f, Modifier.align(Alignment.BottomStart).offset(u * .8f, u * -.75f))
            if (mark != null) Icon(mark, u * 3, Color.White, 2.6f, Modifier.align(Alignment.Center))
        }
    }
}

private inline fun DrawScope.translate(x: Float, y: Float, block: DrawScope.() -> Unit) { drawContext.transform.translate(x, y); try { block() } finally { drawContext.transform.translate(-x, -y) } }

@Composable
private fun Papers(papers: List<Paper>, u: Dp, open: () -> Float, dy: Dp, shadow: Boolean = true) {
    // Left, right, then the middle one on top.
    val spots = listOf(Triple(1f, .7f, -7f), Triple(4f, .9f, 6f), Triple(2.5f, .2f, 0f))
    val lift = listOf(Triple(-.5f, -.7f, -5f), Triple(.5f, -.7f, 5f), Triple(0f, -1f, 0f))
    papers.take(3).forEachIndexed { i, k ->
        val (x, y, r) = spots[i]; val (lx, ly, lr) = lift[i]
        Box(
            Modifier.offset(u * x, u * y + dy).size(u * 5, u * 6).graphicsLayer {
                val t = open()
                translationX = (u * lx).toPx() * t; translationY = (u * ly).toPx() * t; rotationZ = r + lr * t
            }.then(if (shadow) Modifier.softShadow(u * .5f, Color(0x30000000), u * .5f, u * .1f) else Modifier),
        ) { PaperCard(k, u * 5, u * 6, u, u * .5f) }
    }
}
