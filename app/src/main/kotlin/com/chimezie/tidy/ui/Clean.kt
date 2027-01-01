package com.chimezie.tidy.ui

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.chimezie.tidy.browse.Labels
import com.chimezie.tidy.clean.AppCache
import com.chimezie.tidy.clean.CleanDo
import com.chimezie.tidy.clean.CleanUi
import com.chimezie.tidy.clean.Link
import com.chimezie.tidy.clean.Room
import com.chimezie.tidy.clean.Stage
import com.chimezie.tidy.core.Sizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The colour of cleaning, wherever it shows. */
internal val CleanGreen = Color(0xFF2F8F6B)

/** Free up space: setting up, looking, what can go, and how it went, one after the other on one page. */
@Composable
fun CleanPage(ui: Ui, clean: CleanUi, on: Do, run: CleanDo) {
    val title = "Free up space"
    val gear: @Composable () -> Unit = { Box(Modifier.size(44.dp).semantics { contentDescription = "Settings" }.tap(sink = .9f) { on.go(Screen.SETTINGS) }, Alignment.Center) { Icon(Ic.GEAR) } }
    when (clean.stage) {
        Stage.IDLE ->
            if (clean.link != Link.READY) SetupPage(clean, on, run, title)
            // Empty for the moment it takes to start looking.
            else if (!clean.failed) Page(on::back, title, null) {}
            else Page(on::back, title, "Tidy couldn’t see how much room your apps take. Allow “Usage access” for Tidy, then try again.", "Try again", onAction = run::scan, right = gear, second = "Allow" to { on.place(Place.APP_SIZES) }) {}
        Stage.SCANNING -> Page(on::back, "Looking for junk", null, "Cancel", onAction = run::stop) {
            item("sum") { Sum(Sizes.text(clean.found), "found so far"); SpaceBar(clean.room, clean.found); Ends("${(clean.part * 100).toInt()}% looked through", usedOf(clean.room)) }
            item("caches") { Head("Checking", 24.dp); Row3(line = false) { GlassArt(CleanGreen, Ic.GRID, 4.dp); Words("App caches", "Looking…") } }
        }
        Stage.RESULTS -> {
            val some = clean.caches > 0; val ready = clean.link == Link.READY
            Page(on::back, title, null, if (some) "Clear ${Sizes.text(clean.caches)}" else null, ready, { on.sure(sheet(clean)) { run.clear() } }, gear) {
                if (!ready) item("off") { Note("Shizuku has stopped", "Probably after a restart. Start it to clear app caches.", "Start it") { on.place(Place.SHIZUKU) } }
                if (clean.failed) item("failed") { Note("Nothing was cleared", "Shizuku may have stopped part way. Try once more.") }
                item("sum") {
                    if (some) Sum(Sizes.text(clean.caches), "can go") else Sum("All clear", "No app caches to clear right now")
                    SpaceBar(clean.room, clean.caches)
                    Ends("${Sizes.text(clean.room.used)} used now", if (some) "${Sizes.text((clean.room.used - clean.caches).coerceAtLeast(0))} after" else "${Sizes.text(clean.room.free)} free")
                }
                if (some) item("safe") { Head("Safe to clear"); More("App caches", Labels.count(clean.apps.orEmpty().size, "app"), CleanGreen, Ic.GRID, Sizes.text(clean.caches), false) { on.go(Screen.CLEAN_APPS) } }
                decide(ui, on)
            }
        }
        Stage.CLEARING -> Page(on::back, "Clearing", null) {
            item("sum") { Sum(Sizes.text(clean.caches), "going now"); SpaceBar(clean.room, clean.caches, going = true); Ends("This takes a few seconds", usedOf(clean.room)) }
            item("caches") { Head("Working on", 24.dp); Row3(line = false) { GlassArt(CleanGreen, Ic.GRID, 4.dp); Words("App caches", "Clearing now") } }
        }
        Stage.DONE -> Page(on::back, title, null, "Done", onAction = { run.finish(); on.go(Screen.SORT) }, right = gear) {
            item("sum") { Gap(6.dp); Sum(Sizes.text(clean.freed), "freed on your phone", big = true); SpaceBar(clean.room, 0); Ends("${Sizes.text(clean.room.used)} used, was ${Sizes.text(clean.was.used)}", "${Sizes.text(clean.room.free)} free") }
            item("went") { Head("What went"); Row3(line = false) { GlassArt(CleanGreen, Ic.GRID, 4.dp); Words("App caches", "Apps refill these over time"); T(Sizes.text(clean.freed), size = 14.sp, color = c.mute) } }
            decide(ui, on)
        }
    }
}

private fun sheet(clean: CleanUi) = Sheet.Confirm("Clear ${Sizes.text(clean.caches)}?", "App caches go for good, and apps make new ones as you use them. Chats, logins and settings stay.", "Clear ${Sizes.text(clean.caches)}")
private fun usedOf(r: Room) = "${Sizes.text(r.used)} of ${Sizes.text(r.total)} used"

@Composable
private fun RowScope.Words(name: String, sub: String) = Column(Modifier.weight(1f)) { T(name, weight = 600); T(sub, size = 14.sp, color = c.mute) }

/** What Tidy has found elsewhere that could go too, but only after a look. */
private fun LazyListScope.decide(ui: Ui, on: Do) {
    val extra = ui.dupes?.flatMap { it.gone }.orEmpty(); val large = ui.large.orEmpty()
    if (extra.isEmpty() && large.isEmpty()) return
    item("decide") {
        Head("You decide")
        if (extra.isNotEmpty()) More("Duplicates", Labels.count(extra.size, "duplicate"), Color(0xFF1590C8), Ic.COPY, Sizes.text(extra.sumOf { it.size }), large.isNotEmpty()) { on.go(Screen.DUPES) }
        if (large.isNotEmpty()) More("Large files", "${Labels.count(large.size, "file")} older than 6 months", Color(0xFF8B4FE0), Ic.MAP, Sizes.text(large.sumOf { it.size }), false) { on.go(Screen.LARGE) }
    }
}

@Composable
private fun More(name: String, sub: String, color: Color, icon: Ic, size: String, line: Boolean = true, go: () -> Unit) =
    Row3(Modifier.tap(sink = .99f, onClick = go), line = line) { GlassArt(color, icon, 4.dp); Words(name, sub); T(size, size = 14.sp, color = c.mute); Icon(Ic.NEXT, 16.dp, c.mute) }

@Composable
private fun Sum(amount: String, sub: String, big: Boolean = false) = Column(Modifier.padding(top = 6.dp, bottom = 16.dp)) {
    T(amount, size = if (big) 50.sp else 40.sp, weight = 600, tight = true)
    T(sub, size = if (big) 17.sp else 15.sp, color = c.mute)
}

@Composable
private fun Ends(a: String, b: String) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) { T(a, Modifier.weight(1f), 14.sp, color = c.mute); T(b, size = 14.sp, color = c.mute) }

@Composable
private fun Note(title: String, text: String, button: String? = null, go: () -> Unit = {}) =
    Row(Modifier.padding(top = 4.dp, bottom = 12.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(20.dp)).padding(18.dp, 14.dp, 10.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) { T(title, weight = 600); T(text, size = 14.sp, color = c.mute, lines = 3) }
        if (button != null) Box(Modifier.height(44.dp).tap(onClick = go).padding(horizontal = 8.dp), Alignment.Center) { T(button, size = 14.sp, weight = 600, color = c.accent) }
    }

/** The phone's storage as one wide pill. The striped end is what can go, and it draws back when it's [going]. */
@Composable
internal fun SpaceBar(room: Room, cut: Long, going: Boolean = false) {
    val ease = CubicBezierEasing(.2f, .8f, .2f, 1f)
    val used = if (room.total > 0) (room.used.toFloat() / room.total).coerceIn(0f, 1f) else 0f
    // Shown a little wider than it is when it would be too thin to see.
    val junk = if (cut <= 0 || room.total <= 0) 0f else (cut.toFloat() / room.total).coerceIn(.025f, maxOf(.025f, used))
    val end by animateFloatAsState(if (going) used - junk else used, tween(900, easing = ease), label = "used")
    val start by animateFloatAsState(used - junk, tween(900, easing = ease), label = "junk")
    val back = c.tint.copy(alpha = .2f); val fill = c.tint.copy(alpha = if (c.dark) .56f else .5f); val stripe = c.accent
    Canvas(Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).semantics { contentDescription = "Phone storage, ${usedOf(room)}" }) {
        drawRect(back)
        drawRect(fill, size = Size(size.width * start.coerceAtLeast(0f), size.height))
        val a = size.width * start; val b = size.width * end
        if (b - a > .5f) clipRect(a, 0f, b) {
            drawRect(stripe.copy(alpha = .6f), Offset(a, 0f), Size(b - a, size.height))
            val lean = size.height * .45f; val step = 9.dp.toPx(); var x = a - lean
            while (x < b + lean) { drawLine(stripe, Offset(x, size.height), Offset(x + lean, 0f), 5.dp.toPx()); x += step }
        }
    }
}

/** Who is using the room. They can only go together, so there is nothing to tick. */
@Composable
fun CleanAppsPage(clean: CleanUi, on: Do) = Page(on::back, "App caches", "${Sizes.text(clean.caches)} in ${Labels.count(clean.apps.orEmpty().size, "app")}. Android clears them all in one go. Chats, logins and settings stay.") {
    val apps = clean.apps.orEmpty()
    items(apps, { it.id }) { a -> Row3(line = a !== apps.last()) { AppIcon(a); T(a.name, Modifier.weight(1f)); T(Sizes.text(a.bytes), size = 14.sp, color = c.mute) } }
}

private object AppIcons {
    private val kept = LruCache<String, ImageBitmap>(160)
    fun peek(id: String): ImageBitmap? = kept.get(id)
    fun load(c: Context, id: String): ImageBitmap? = runCatching { c.packageManager.getApplicationIcon(id).toBitmap(SIZE, SIZE).asImageBitmap() }.getOrNull()?.also { kept.put(id, it) }
    private const val SIZE = 120
}

@Composable
private fun AppIcon(a: AppCache) {
    val context = LocalContext.current
    var icon by remember(a.id) { mutableStateOf(AppIcons.peek(a.id)) }
    LaunchedEffect(a.id) { if (icon == null) icon = withContext(Dispatchers.IO) { AppIcons.load(context, a.id) } }
    val now = icon
    if (now != null) Image(now, null, Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)))
    else Box(Modifier.size(40.dp).background(c.fill, RoundedCornerShape(12.dp)), Alignment.Center) { T(a.name.take(1).uppercase(), size = 17.sp, weight = 600, color = c.mute) }
}

/** Getting Shizuku going, one step at a time. Each ticks itself off. */
@Composable
fun SetupPage(clean: CleanUi, on: Do, run: CleanDo, title: String = "Reaching app caches") {
    val l = clean.link; val ready = l == Link.READY
    Page(on::back, title, if (ready) "Shizuku is running, and Tidy can clear every app’s cache." else "Android keeps app caches closed to other apps. Shizuku, a free helper app, lets Tidy clear them. No root, and you set it up once.",
        if (ready) "Look for junk" else null, onAction = { on.go(Screen.CLEAN) }) {
        item("steps") {
            val running = l >= Link.ASKING
            Step(1, "Install Shizuku", "Free, from the Play Store.", l != Link.MISSING, if (l == Link.MISSING) "Get Shizuku" else null) { on.place(Place.GET_SHIZUKU) }
            Step(2, "Turn on Wireless debugging", "Connect to Wi-Fi first. It’s in Developer options. Not there yet? Open About phone, Software information, and tap “Build number” 7 times.", running, if (l == Link.STOPPED) "Open settings" else null) { on.place(Place.DEVELOPER) }
            Step(3, "Pair and start it", "Tap “Pairing” in Shizuku. In Wireless debugging, tap “Pair device with pairing code” and type that code into Shizuku’s notification. Then tap “Start” in Shizuku.", running, if (l == Link.STOPPED) "Open Shizuku" else null) { on.place(Place.SHIZUKU) }
            Step(4, "Let Tidy use it", "Choose “Allow all the time” when Shizuku asks.", ready, if (l == Link.ASKING) "Allow" else null, run::allow)
            T("After a restart Shizuku may need starting again. Tidy tells you when it does.", Modifier.padding(top = 16.dp), 14.5.sp, color = c.mute, lines = 3)
        }
    }
}

@Composable
private fun Step(n: Int, title: String, text: String, done: Boolean, button: String?, go: () -> Unit) =
    Row3(line = n < 4, inset = 44.dp) {
        Box(Modifier.align(Alignment.Top).size(30.dp).background(if (done) c.accent else c.strip, CircleShape).semantics { contentDescription = if (done) "Step $n, done" else "Step $n" }, Alignment.Center) {
            if (done) Icon(Ic.CHECK, 16.dp, c.onAccent, 3f) else T("$n", size = 14.5.sp, weight = 600)
        }
        Column(Modifier.weight(1f)) {
            T(title, Modifier.padding(top = 3.dp), weight = 600)
            if (!done) T(text, Modifier.padding(top = 3.dp), 14.5.sp, color = c.mute, lines = 5)
            if (button != null) Box(Modifier.padding(top = 11.dp)) { Pill(button, true, pad = 18.dp, onClick = go) }
        }
    }
