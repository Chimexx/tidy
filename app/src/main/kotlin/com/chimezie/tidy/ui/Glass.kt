package com.chimezie.tidy.ui

import android.graphics.Paint as NativePaint
import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** What sits behind the glass. Put [Modifier.behindGlass] on the content and [glass] on what floats over it. */
@Stable
class Backdrop(val layer: GraphicsLayer) { var origin by mutableStateOf(Offset.Zero) }

@Composable fun rememberBackdrop(): Backdrop { val l = rememberGraphicsLayer(); return remember(l) { Backdrop(l) } }

fun Modifier.behindGlass(b: Backdrop) = onGloballyPositioned { b.origin = it.positionInRoot() }.drawWithContent {
    b.layer.record { this@drawWithContent.drawContent() }
    drawLayer(b.layer)
}

private val vivid = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.6f) })
private val canBlur = Build.VERSION.SDK_INT >= 31

@Composable
fun Modifier.glass(b: Backdrop, radius: Dp, shadow: Boolean = true, under: Color = Color.Transparent, edge: Boolean = true): Modifier {
    val p = c
    val layer = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    val r = with(LocalDensity.current) { 26.dp.toPx() }
    // Made once: handing the layer a new effect on every frame made it redo its work while things moved.
    val blur = remember(r) { if (canBlur) BlurEffect(r, r, TileMode.Clamp) else null }
    val shape = RoundedCornerShape(radius)
    return onGloballyPositioned { at = it.positionInRoot() }
        .then(if (shadow) Modifier.softShadow(radius, p.shadow) else Modifier)
        .clip(shape)
        .drawBehind {
            val d = b.origin - at
            layer.renderEffect = blur
            layer.colorFilter = vivid
            // Blurred with room to spare on every side: a blur fades out at its own edges, which would let sharp text through.
            val m = (r * 2).roundToInt()
            layer.record(size = IntSize(size.width.roundToInt() + 2 * m, size.height.roundToInt() + 2 * m)) {
                drawRect(p.bg)
                translate(d.x + m, d.y + m) { drawLayer(b.layer) }
            }
            drawRect(p.bg)
            translate(-m.toFloat(), -m.toFloat()) { drawLayer(layer) }
            drawRect(under)
            drawRect(if (canBlur) p.glass else p.glass.copy(alpha = 0.96f))
        }
        .then(if (edge) Modifier.border(1.dp, p.edge, shape) else Modifier)
}

/** A soft shadow drawn only outside the shape, so it never muddies see-through glass. */
fun Modifier.softShadow(radius: Dp, color: Color, blur: Dp = 32.dp, dy: Dp = 10.dp) = drawWithCache {
    val r = radius.toPx()
    val shape = Path().apply { addRoundRect(RoundRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size), CornerRadius(r))) }
    val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.TRANSPARENT
        setShadowLayer(blur.toPx(), 0f, dy.toPx(), color.toArgb())
    }
    onDrawBehind {
    clipPath(shape, ClipOp.Difference) {
        drawIntoCanvas {
            it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
        }
    }
    }
}

