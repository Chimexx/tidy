package com.chimezie.tidy.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.browse.Labels
import com.chimezie.tidy.browse.Moving

private val Moving.tint @Composable get() = if (deleting) c.danger else c.accent
private val Moving.percent get() = "${(part * 100).toInt()}%"

/** How a copy, a move or a delete is getting on. [shrink] turns it into a [ProgressDot]; pulling the card down does the same. */
@Composable
fun ProgressCard(b: Backdrop, m: Moving, modifier: Modifier, cancel: () -> Unit, resume: () -> Unit = {}, shrink: (() -> Unit)? = null) {
    val down by rememberUpdatedState(shrink)
    Column(modifier.fillMaxWidth().pointerInput(Unit) {
        var pulled = 0f
        detectVerticalDragGestures(onDragStart = { pulled = 0f }, onDragEnd = { if (pulled > 28.dp.toPx()) down?.invoke() }) { _, by -> pulled += by }
    }.glass(b, 22.dp).padding(18.dp, 10.dp, 6.dp, 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(Labels.what(m), size = 15.sp, weight = 500)
                T(if (m.paused) "Paused at ${m.percent}" else listOfNotNull(m.percent.takeIf { m.total > 0 } ?: "Getting ready", m.secondsLeft?.let(Labels::time)).joinToString(", "), size = 13.sp, color = c.mute)
            }
            if (m.paused) Box(Modifier.height(44.dp).tap(onClick = resume).padding(horizontal = 8.dp), Alignment.Center) { T("Resume", size = 14.sp, weight = 600, color = c.accent) }
            Box(Modifier.height(44.dp).tap(onClick = cancel).padding(horizontal = 10.dp), Alignment.Center) { T("Cancel", size = 14.sp, weight = 600, color = c.accent) }
            if (shrink != null) Box(Modifier.size(40.dp, 44.dp).semantics { contentDescription = "Minimise" }.tap(sink = .85f, onClick = shrink), Alignment.Center) { Icon(Ic.CHEVRON, 20.dp, c.mute, 2.2f) }
        }
        val part by animateFloatAsState(m.part, label = "progress")
        val track = c.ink.copy(alpha = .12f); val fill = m.tint
        Box(Modifier.padding(top = 8.dp, end = 12.dp).fillMaxWidth().height(5.dp).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(track, cornerRadius = r); drawRoundRect(fill, size = Size(size.width * part, size.height), cornerRadius = r)
        })
    }
}

/** The same, out of the way: a ring that fills. Tapping it opens the card. */
@Composable
fun ProgressDot(b: Backdrop, m: Moving, open: () -> Unit) {
    val part by animateFloatAsState(m.part, label = "ring")
    val track = c.ink.copy(alpha = .14f); val fill = m.tint
    Box(
        Modifier.size(58.dp).semantics { contentDescription = "${Labels.headline(m)}, ${m.percent}. Show details" }.tap(sink = .9f, onClick = open).glass(b, 29.dp).drawBehind {
            val w = 3.5.dp.toPx(); val gap = 5.dp.toPx() + w / 2; val area = Size(size.width - 2 * gap, size.height - 2 * gap); val style = Stroke(w, cap = StrokeCap.Round)
            drawArc(track, 0f, 360f, false, Offset(gap, gap), area, style = style)
            if (part > 0f) drawArc(fill, -90f, 360f * part, false, Offset(gap, gap), area, style = style)
        }, Alignment.Center,
    ) { if (m.paused) Icon(Ic.PAUSE, 18.dp) else T(m.percent, Modifier.midCaps(12.sp), 12.sp, 600, grow = false) }
}

/** Every job going on, small and side by side. */
@Composable
fun ProgressDots(b: Backdrop, jobs: List<Moving>, start: Boolean, open: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp, if (start) Alignment.Start else Alignment.End)) { for (m in jobs) ProgressDot(b, m, open) }
