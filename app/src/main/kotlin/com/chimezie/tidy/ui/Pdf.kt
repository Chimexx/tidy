package com.chimezie.tidy.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

/** The pages of one PDF. */
interface PdfPages : Closeable {
    val count: Int
    /** Width over height. */
    fun ratio(page: Int): Float
    fun draw(page: Int, width: Int): ImageBitmap?
}

/** Opens a PDF. Tests give their own, since they have no real renderer. */
val LocalPdf = staticCompositionLocalOf<(String) -> PdfPages> { { AndroidPdf(it) } }

/** Android's renderer allows one page open at a time, so everything goes through one lock. */
private class AndroidPdf(path: String) : PdfPages {
    private val file = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
    private val pdf = try { PdfRenderer(file) } catch (x: Exception) { file.close(); throw x }
    private var closed = false
    override val count = pdf.pageCount
    private val ratios = FloatArray(count)

    override fun ratio(page: Int): Float = synchronized(this) {
        if (!closed && ratios[page] == 0f) pdf.openPage(page).use { ratios[page] = it.width.toFloat() / it.height }
        ratios[page].takeIf { it > 0f } ?: .707f
    }

    override fun draw(page: Int, width: Int): ImageBitmap? = synchronized(this) {
        if (closed) return null
        pdf.openPage(page).use { p ->
            val bitmap = Bitmap.createBitmap(width, (width.toLong() * p.height / p.width).toInt().coerceIn(1, width * 4), Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap.asImageBitmap()
        }
    }

    override fun close() = synchronized(this) {
        if (!closed) { closed = true; pdf.close(); file.close() }
    }
}

@Composable
fun PdfView(path: String, openElsewhere: () -> Unit) {
    val open = LocalPdf.current
    var pages by remember(path) { mutableStateOf<Result<PdfPages>?>(null) }
    LaunchedEffect(path) {
        // Seen through even if the page is left meanwhile, so the file is always closed again.
        val opened = withContext(Dispatchers.IO + NonCancellable) { runCatching { open(path) } }
        try { pages = opened; awaitCancellation() } finally { opened.getOrNull()?.close() }
    }
    val doc = pages?.getOrNull()
    if (pages == null) return
    if (doc == null || doc.count == 0) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            T("Can’t show this PDF", size = 18.sp, weight = 600)
            T("It may be damaged or locked with a password.", Modifier.padding(top = 6.dp), 15.sp, color = c.mute, lines = 3)
            Main("Open with another app", Modifier.padding(top = 20.dp), onClick = openElsewhere)
        }
        return
    }
    var zoom by remember(path) { mutableFloatStateOf(1f) }
    val list = rememberLazyListState()
    val at by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(path) {
            // Two fingers zoom; one still scrolls, so only the second finger is taken.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } >= 2) {
                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        },
    ) {
        val screen = maxWidth
        val sharp = with(LocalDensity.current) { screen.roundToPx() } * (if (zoom > 1.5f) 2 else 1)
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            LazyColumn(Modifier.width(screen * zoom).fillMaxHeight(), list, PaddingValues(10.dp, 4.dp, 10.dp, 80.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(doc.count) { i ->
                    val width = sharp.coerceIn(1, 2400)
                    var shape by remember(doc, i) { mutableFloatStateOf(.707f) }
                    LaunchedEffect(doc, i) { shape = withContext(Dispatchers.IO) { runCatching { doc.ratio(i) }.getOrDefault(.707f) } }
                    var picture by remember(doc, i) { mutableStateOf<ImageBitmap?>(null) }
                    // The blurrier picture stays until the sharper one is ready.
                    LaunchedEffect(doc, i, width) { withContext(Dispatchers.IO) { runCatching { doc.draw(i, width) }.getOrNull() }?.let { picture = it } }
                    Box(Modifier.fillMaxWidth().aspectRatio(shape).clip(RoundedCornerShape(10.dp)).background(Color.White).semantics { contentDescription = "Page ${i + 1}" }) {
                        picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                }
            }
        }
        T("$at of ${doc.count}", Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 18.dp).background(Color(0xD91C1C22), RoundedCornerShape(16.dp)).padding(14.dp, 8.dp), 13.5.sp, 600, Color.White, grow = false)
    }
}
