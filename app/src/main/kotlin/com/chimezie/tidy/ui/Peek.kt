package com.chimezie.tidy.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.placeName
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Look at a picture or listen to a song before deciding where it goes. */
@Composable
fun Peek(f: FileItem, screen: Screen, on: Do) = Column(Modifier.fillMaxSize().background(c.bg).clickable(remember { MutableInteractionSource() }, null) {}.statusBarsPadding().navigationBarsPadding().padding(20.dp, 12.dp, 20.dp, 16.dp)) {
    Row(Modifier.fillMaxWidth().height(56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Round(Ic.CLOSE, "Close preview") { on.peek(null) }; Box(Modifier.weight(1f)); Round(Ic.OPEN, "Open in another app") { on.peekOpen() } }
    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), Alignment.Center) { if (f.kind == Kind.IMAGE) Picture(f) else Thumb(f, Modifier.size(230.dp, if (f.kind == Kind.MUSIC || f.kind == Kind.APP) 230.dp else 280.dp), 28.dp, 40.dp) }
    T(shownName(f), size = 20.sp, weight = 700, lines = 2, tight = true)
    Sub("${f.kind.one}, ${Sizes.text(f.size)}, in ${placeName(f.folder)}", Modifier.padding(top = 4.dp))
    if (f.kind == Kind.MUSIC) Listen(f)
    Gap(18.dp)
    if (screen in setOf(Screen.INBOX, Screen.PREVIEW, Screen.SEARCH, Screen.LARGE)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Soft("Delete", Modifier.weight(1f), 58.dp, on::peekDelete); Main("Choose folder", Modifier.weight(1.5f), onClick = on::peekMove) } else Main("Done") { on.peek(null) }
}

/** The whole picture, turned the right way up and no bigger than a screen needs. */
private fun open(f: FileItem): Bitmap? = runCatching {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(f.path))) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val big = maxOf(info.size.width, info.size.height)
        if (big > 2048) d.setTargetSize((info.size.width * 2048L / big).toInt().coerceAtLeast(1), (info.size.height * 2048L / big).toInt().coerceAtLeast(1))
    }
}.getOrNull()

@Composable
private fun Picture(f: FileItem) {
    var pic by remember(f.path) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(f.path) { pic = withContext(Dispatchers.IO) { open(f) } }
    var zoom by remember(f.path) { mutableFloatStateOf(1f) }; var at by remember(f.path) { mutableStateOf(Offset.Zero) }
    val p = pic
    if (p == null) Thumb(f, Modifier.size(230.dp, 280.dp), 28.dp, 40.dp)
    else Image(
        p.asImageBitmap(), f.name,
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(f.path) { detectTapGestures(onDoubleTap = { if (zoom > 1f) { zoom = 1f; at = Offset.Zero } else zoom = 2.5f }) }
            .pointerInput(f.path) { detectTransformGestures { _, pan, by, _ -> zoom = (zoom * by).coerceIn(1f, 6f); val x = size.width * (zoom - 1) / 2; val y = size.height * (zoom - 1) / 2; at = (at + pan).let { Offset(it.x.coerceIn(-x, x), it.y.coerceIn(-y, y)) } } }
            .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = at.x; translationY = at.y },
        contentScale = ContentScale.Fit,
    )
}

private class Player(context: Context, private val path: String) {
    var playing by mutableStateOf(false); var ready by mutableStateOf(false); var bad by mutableStateOf(false)
    var at by mutableIntStateOf(0); var long by mutableIntStateOf(0)
    private val sound = context.getSystemService(AudioManager::class.java)
    private val how = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    // Another app's music pauses while this plays, and picks up again afterwards.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(how).setOnAudioFocusChangeListener { if (it < 0) pause() }.build()
    private val m = MediaPlayer()

    fun open() {
        try {
            m.setAudioAttributes(how); m.setDataSource(path)
            m.setOnPreparedListener { long = it.duration.coerceAtLeast(0); ready = true }
            m.setOnCompletionListener { playing = false; at = 0; runCatching { it.seekTo(0) }; sound?.abandonAudioFocusRequest(focus) }
            m.setOnErrorListener { _, _, _ -> bad = true; playing = false; true }
            m.prepareAsync()
        } catch (_: Exception) { bad = true }
    }
    fun flip() { if (playing) pause() else if (ready && !bad) runCatching { sound?.requestAudioFocus(focus); m.start(); playing = true } }
    fun pause() { if (playing) { playing = false; runCatching { m.pause() }; sound?.abandonAudioFocusRequest(focus) } }
    fun seek(part: Float) { if (ready && long > 0) { at = (long * part.coerceIn(0f, 1f)).toInt(); runCatching { m.seekTo(at) } } }
    fun tick() { runCatching { at = m.currentPosition } }
    fun close() { pause(); runCatching { m.release() } }
}

private fun time(ms: Int) = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

@Composable
private fun Listen(f: FileItem) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val p = remember(f.path) { Player(context, f.path) }
    DisposableEffect(p) {
        p.open()
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) p.pause() }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o); p.close() }
    }
    LaunchedEffect(p, p.playing) { while (p.playing) { p.tick(); delay(100) } }
    if (p.bad) { T("This file can’t be played here.", Modifier.padding(top = 18.dp), weight = 500); return }
    val part = if (p.long > 0) (p.at / p.long.toFloat()).coerceIn(0f, 1f) else 0f; val rail = c.fill; val ink = c.ink
    Row(Modifier.padding(top = 18.dp).fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(58.dp).semantics { contentDescription = if (p.playing) "Pause" else "Play" }.tap(sink = .9f) { p.flip() }.background(ink, CircleShape), Alignment.Center) { Icon(if (p.playing) Ic.PAUSE else Ic.PLAY, 24.dp, c.bg, 2.4f, fill = if (p.playing) 0f else 1f) }
        Column(Modifier.weight(1f)) {
            Box(
                Modifier.fillMaxWidth().height(36.dp).semantics { contentDescription = "Position" }
                    .pointerInput(p) { detectTapGestures { p.seek(it.x / size.width) } }
                    .pointerInput(p) { detectHorizontalDragGestures { ch, _ -> ch.consume(); p.seek(ch.position.x / size.width) } },
                Alignment.CenterStart,
            ) { Box(Modifier.fillMaxWidth().height(8.dp).background(rail, CircleShape)) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(Color(0xFFFF4F8B), CircleShape)) } }
            Row { T(time(p.at), Modifier.weight(1f), 14.sp, color = c.mute, mono = true); T(if (p.ready) time(p.long) else "", size = 14.sp, color = c.mute, mono = true) }
        }
    }
}
