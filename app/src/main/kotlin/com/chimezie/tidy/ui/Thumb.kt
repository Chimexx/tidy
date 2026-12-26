package com.chimezie.tidy.ui

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Kind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val Kind.paper get() = when (this) {
    Kind.IMAGE -> Paper.IMG; Kind.VIDEO -> Paper.VID; Kind.MUSIC -> Paper.AUD; Kind.APP -> Paper.APK
    else -> Paper.DOC
}

private object Thumbs {
    private val cache = object : LruCache<String, Bitmap>(48 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }
    fun key(f: FileItem) = "${f.path}|${f.modified}|${f.size}"
    fun peek(f: FileItem): Bitmap? = cache.get(key(f))
    fun load(f: FileItem): Bitmap? = peek(f) ?: runCatching {
        val file = File(f.path)
        when (f.kind) {
            Kind.IMAGE -> ThumbnailUtils.createImageThumbnail(file, Size(320, 320), null)
            Kind.VIDEO -> ThumbnailUtils.createVideoThumbnail(file, Size(320, 320), null)
            Kind.MUSIC -> ThumbnailUtils.createAudioThumbnail(file, Size(320, 320), null)
            else -> null
        }
    }.getOrNull()?.also { cache.put(key(f), it) }
}

/** The file's own picture where it has one, or a drawn paper of its type. */
@Composable
fun Thumb(f: FileItem, modifier: Modifier, radius: Dp = 9.dp, em: Dp = 8.dp, kind: Paper = f.kind.paper, caption: Boolean = true) {
    // Keyed, so a row reused for another file never shows the last one's picture.
    val pic by key(f.path, f.modified) { produceState(Thumbs.peek(f)) { value = value ?: withContext(Dispatchers.IO) { Thumbs.load(f) } } }
    val shape = RoundedCornerShape(radius)
    Box(modifier.clip(shape).border(1.dp, Color(0x14000000), shape)) {
        val p = pic
        if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { paper(kind, em.toPx(), caption) }
    }
}
