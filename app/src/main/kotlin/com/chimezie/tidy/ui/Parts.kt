package com.chimezie.tidy.ui

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shrinks slightly while held, in place of a ripple. */
fun Modifier.tap(enabled: Boolean = true, role: Role = Role.Button, label: String? = null, sink: Float = .97f, onClick: () -> Unit) = composed {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) sink else 1f, spring(.6f, 700f), label = "tap")
    graphicsLayer { scaleX = s; scaleY = s }.clickable(src, null, enabled, label, role, onClick)
}

@Composable fun Gap(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun Row3(modifier: Modifier = Modifier, pad: Dp = 13.dp, gap: Dp = 14.dp, line: Boolean = true, /** Where the line below starts: under the words, past a picture. */ inset: Dp = 54.dp, content: @Composable RowScope.() -> Unit) {
    val color = c.line
    Row(
        modifier.fillMaxWidth().then(if (line) Modifier.drawBehind { drawRect(color, Offset(inset.toPx(), size.height - 1.dp.toPx()), Size(size.width - inset.toPx(), 1.dp.toPx())) } else Modifier).padding(vertical = pad),
        Arrangement.spacedBy(gap), Alignment.CenterVertically, content,
    )
}

@Composable
fun RowScope.Words(title: String, sub: String, modifier: Modifier = Modifier, extra: String? = null) =
    Column(modifier.weight(1f)) {
        Name(title)
        if (sub.isNotEmpty()) Sub(sub)
        if (extra != null) Name(extra, size = 14.sp)
    }

@Composable
fun Check(on: Boolean, label: String, onClick: () -> Unit) = Box(Modifier.size(44.dp).semantics { contentDescription = label; stateDescription = if (on) "Selected" else "Not selected" }.tap(role = Role.Checkbox, sink = .85f, onClick = onClick), Alignment.Center) {
    val p = c
    val fill by animateColorAsState(if (on) p.accent else p.accent.copy(alpha = 0f), label = "check")
    Box(Modifier.size(24.dp).background(fill, RoundedCornerShape(9.dp)).border(1.7.dp, if (on) p.accent else p.mute, RoundedCornerShape(9.dp)), Alignment.Center) {
        if (on) Icon(Ic.CHECK, 15.dp, p.onAccent, 3f)
    }
}

/** A slim switch. The knob is small while off, fills out when on, and stretches a little under the finger. */
@Composable
fun Toggle(on: Boolean, label: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val x by animateFloatAsState(if (on) 1f else 0f, spring(.72f, 520f), label = "knob")
    val pull by animateFloatAsState(if (down) 1f else 0f, spring(.7f, 700f), label = "pull")
    val track by animateColorAsState(if (on) c.accent else c.ink.copy(alpha = if (c.dark) .16f else .13f), label = "toggle")
    val knob by animateColorAsState(if (on) c.onAccent else if (c.dark) Color(0xFFC9C9D1) else Color.White, label = "knob colour")
    Box(
        Modifier.size(44.dp).semantics { contentDescription = label; stateDescription = if (on) "On" else "Off" }
            .clickable(src, null, role = Role.Switch, onClick = onClick)
            .drawBehind {
                val w = 40.dp.toPx(); val h = 23.dp.toPx(); val left = size.width - w; val top = (size.height - h) / 2
                drawRoundRect(track, Offset(left, top), Size(w, h), CornerRadius(h / 2))
                val tall = (15f + 2f * x.coerceIn(0f, 1f)).dp.toPx(); val long = tall + 4.dp.toPx() * pull; val gap = (h - tall) / 2
                drawRoundRect(knob, Offset(left + gap + (w - 2 * gap - long) * x, top + gap), Size(long, tall), CornerRadius(tall / 2))
            },
    )
}

@Composable
fun Main(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Box(modifier.fillMaxWidth().height(58.dp).tap(enabled, onClick = onClick).alpha(if (enabled) 1f else .4f).background(c.accent, RoundedCornerShape(18.dp)), Alignment.Center) { T(text, size = 17.sp, weight = 600, color = c.onAccent) }

@Composable
fun Soft(text: String, modifier: Modifier = Modifier, height: Dp = 54.dp, onClick: () -> Unit) =
    Box(modifier.height(height).tap(onClick = onClick).background(c.fill, RoundedCornerShape(18.dp)), Alignment.Center) { T(text, Modifier.padding(horizontal = 18.dp), if (height < 50.dp) 14.5.sp else 16.sp, 600) }

@Composable
fun Plain(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.fillMaxWidth().height(50.dp).tap(onClick = onClick), Alignment.Center) { T(text, weight = 600) }

@Composable
fun Pill(text: String, on: Boolean = false, idle: Color = c.fill, pad: Dp = 16.dp, height: Dp = 40.dp, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) c.accent else idle, label = "pill")
    Box(Modifier.height(height).semantics { if (on) stateDescription = "Selected" }.tap(onClick = onClick).background(bg, CircleShape), Alignment.Center) { T(text, Modifier.padding(horizontal = pad).midCaps(14.5.sp), 14.5.sp, if (on) 600 else 500, if (on) c.onAccent else c.ink) }
}

@Composable
fun Round(ic: Ic, label: String, size: Dp = 48.dp, icon: Dp = 22.dp, bg: Color = c.fill, onClick: () -> Unit) =
    Box(Modifier.size(size).semantics { contentDescription = label }.tap(sink = .9f, onClick = onClick).background(bg, CircleShape), Alignment.Center) { Icon(ic, icon) }

@Composable fun Head(text: String, top: Dp = 26.dp) = T(text, Modifier.padding(top = top, bottom = 4.dp), 19.sp, 600)

/** A way back, the page's name and what it needs at the end. The same on every page. */
@Composable
fun PageHead(title: String, back: () -> Unit, modifier: Modifier = Modifier, right: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).semantics { contentDescription = "Back" }.tap(sink = .9f, onClick = back), Alignment.Center) { Icon(Ic.BACK, 22.dp) }
        T(title, Modifier.weight(1f).padding(start = 4.dp, end = 8.dp), 19.sp, 600, lines = 2)
        right()
    }

/** A scrolling page under its name, with an optional glass action at the bottom. */
@Composable
fun Page(
    back: () -> Unit, title: String, sub: String?, action: String? = null, enabled: Boolean = true, onAction: () -> Unit = {},
    right: @Composable () -> Unit = {}, second: Pair<String, () -> Unit>? = null,
    /** Shown in place of the action while it is being done. */
    busy: com.chimezie.tidy.browse.Moving? = null, onCancel: () -> Unit = {}, body: LazyListScope.() -> Unit,
) {
    val b = rememberBackdrop()
    Box(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxSize().behindGlass(b).background(c.bg)) {
            PageHead(title, back, right = right)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), rememberLazyListState(), PaddingValues(20.dp, 0.dp, 20.dp, if (action != null) 150.dp else 60.dp)) {
                item(key = "title") { if (sub != null) T(sub, Modifier.padding(top = 2.dp, bottom = 12.dp), 15.sp, color = c.mute, lines = 3) else Gap(6.dp) }
                body()
            }
        }
        if (busy != null) BottomGlass(b) { ProgressCard(b, busy, Modifier, onCancel) }
        else if (action != null) BottomGlass(b) { if (second == null) Floating(action, enabled, onAction) else Row(Modifier.glass(b, 36.dp).padding(8.dp), Arrangement.spacedBy(8.dp)) { Soft(second.first, Modifier.weight(1f), 58.dp, second.second); Main(action, Modifier.weight(1.8f), enabled, onAction) } }
    }
}

/**
 * A one-line text field that keeps the cursor where the person left it, and starts it after what's already there.
 * With [suggested], the text is only an idea, so its name starts marked and typing replaces it.
 * [modifier] sizes the whole field, all of which can be tapped. [hint] shows while it's empty and names it for screen readers.
 */
@Composable
fun Field(text: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "", search: (() -> Unit)? = null, suggested: Boolean = false, done: (() -> Unit)? = null) {
    val keys = LocalSoftwareKeyboardController.current
    var v by remember { mutableStateOf(TextFieldValue(text, if (suggested) TextRange(0, text.substringBeforeLast('.').length) else TextRange(text.length))) }
    LaunchedEffect(text.isEmpty()) { if (text.isEmpty()) v = TextFieldValue() }
    BasicTextField(
        v, { v = it; onChange(it.text) }, modifier.semantics { contentDescription = hint }, singleLine = true, cursorBrush = SolidColor(c.accent),
        textStyle = TextStyle(color = c.ink, fontFamily = Onest, fontWeight = FontWeight.Medium, fontSize = 17.sp),
        keyboardOptions = KeyboardOptions(imeAction = if (done != null) ImeAction.Done else ImeAction.Search), keyboardActions = KeyboardActions(onDone = { done?.invoke() }, onSearch = if (search == null) null else ({ search(); keys?.hide() })),
        decorationBox = { inner -> Box(Modifier.fillMaxWidth(), Alignment.CenterStart) { if (v.text.isEmpty() && hint.isNotEmpty()) T(hint, size = 17.sp, weight = 500, color = c.mute); inner() } },
    )
}

@Composable
fun BoxScope.BottomGlass(b: Backdrop, content: @Composable BoxScope.() -> Unit) =
    Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 18.dp).fillMaxWidth(), Alignment.Center, content = content)

/** The one thing to do on a page: a pill that floats by itself, no wider than it needs to be. */
@Composable
fun Floating(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val glow = c.accent.copy(alpha = if (c.dark) .28f else .4f)
    Box(
        Modifier.heightIn(min = 54.dp).widthIn(min = 196.dp).tap(enabled, onClick = onClick)
            // Fading is done in a box the size of the button, which would cut a glow off square.
            .then(if (enabled) Modifier.softShadow(27.dp, glow, 22.dp, 8.dp) else Modifier.alpha(.55f)).background(c.bg, CircleShape).background(c.accent, CircleShape).padding(horizontal = 30.dp),
        Alignment.Center,
    ) { T(text, size = 16.sp, weight = 600, color = c.onAccent) }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp), content = content)

/** The phone's storage, so any file's folder can be said as "VidMate › Video". */
val Root = androidx.compose.runtime.staticCompositionLocalOf { "" }
@Composable fun where(folder: String): String = if ("/cache/shared" in folder) "Another app" else com.chimezie.tidy.core.trail(folder.removePrefix(Root.current).trim('/'))

/** Where files are and where they will go, one under the other. */
@Composable
fun Route(from: String, to: String?, new: Boolean = false, modifier: Modifier = Modifier) = Column(modifier) {
    @Composable fun line(label: String, text: String, color: Color, weight: Int) = Row(Modifier.padding(top = 3.dp)) { T(label, Modifier.width(44.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)), 15.sp, 400, c.mute); T(text, Modifier.weight(1f), 15.sp, weight, color, lines = 3) }
    if (from.isNotEmpty()) line("From", from, c.ink, 500)
    if (to != null) line("To", if (new) "$to (new folder)" else to, c.ink, 600)
}

/** Some files that belong together: how many, where they are, where they'll go, and a way to change that. */
fun LazyListScope.group(g: GroupUi, on: Do, one: String = "file") {
    item(g.look.id) {
        Column(Modifier.fillMaxWidth().semantics { stateDescription = if (g.open) "Expanded" else "Collapsed" }.tap(sink = .99f) { on.expand(g.look.id) }.padding(top = 14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (g.home) Folder(g.look.color, 4.dp, g.look.papers, open = g.open) else GlassArt(g.look.color, Ic.MUSIC, 4.dp)
                Words(g.look.name, g.sub)
                if (g.home) Check(g.on, "Include ${g.look.name}") { on.toggleGroup(g.look.id) } else Pill("Choose folder", true, pad = 14.dp) { on.retarget(g.look.id) }
            }
            Route(g.from, if (g.home) g.to else null, g.new, Modifier.padding(start = 54.dp, top = 4.dp, bottom = 12.dp))
            if (g.open && g.home) Row(Modifier.padding(start = 54.dp, bottom = 12.dp)) { Pill("Change folder", pad = 16.dp) { on.retarget(g.look.id) } }
            if (!g.open) Box(Modifier.padding(start = 54.dp).fillMaxWidth().height(1.dp).background(c.line))
        }
    }
    if (g.open) {
        items(g.files.take(200), { g.look.id + it.path }) { f -> Row(Modifier.animateItem().fillMaxWidth().semantics { contentDescription = "Look inside ${f.name}" }.tap { on.peek(f) }.padding(start = 54.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Thumb(f, Modifier.size(34.dp), 7.dp, 6.dp); Column(Modifier.weight(1f)) { Name(f.name, size = 15.sp); Sub("In ${where(f.folder)}", lines = 2) } } }
        item(g.look.id + "/end") { if (g.count > g.files.size.coerceAtMost(200)) T("and ${files(g.count - g.files.size.coerceAtMost(200), "more $one")}", Modifier.padding(start = 54.dp), 14.sp, color = c.mute); Row3(pad = 5.dp) {} }
    }
}
