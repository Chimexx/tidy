package com.chimezie.tidy.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.placeName

/** One page for moving files now and for making a rule: where from, where to, and which files. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditPage(ui: Ui, on: Do) {
    val d = ui.edit ?: return
    val hits = d.matches; val n = hits?.size ?: 0
    val action = when {
        !d.once -> "Save rule"
        d.from == null && d.by != By.FILES -> "Pick a folder to look in"; d.to == null -> "Pick where they go"
        !d.narrowed -> "Pick which files"; hits == null -> "Looking…"; n == 0 -> "No files to move"; else -> "Move ${files(n)}"
    }
    Page("", on::back, if (d.once) "Move files" else if (d.index == null) "New rule" else "Edit rule", if (d.once) "Pick a folder, then where the files go." else "Files that match go where you choose.", action, d.ready, on::saveRule) {
        item {
            Row(Modifier.padding(top = 8.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                End("From", d.from, if (d.once) "Choose" else "Any folder", on::ruleFrom)
                Icon(Ic.GO, 22.dp, c.mute)
                if (d.toGenre) End("To", Look("By genre", androidx.compose.ui.graphics.Color(0xFFFF4F8B), List(3) { Paper.AUD }), "") {} else End("To", d.to, "Choose", on::ruleTo)
            }
            Head("Which files")
            if (d.fixed != null) Row(Modifier.padding(top = 10.dp)) { Pill(d.fixed, true) {} }
            else {
                FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { for (b in By.entries) if (b != By.ALL || d.once || d.from != null) Pill(b.label, d.by == b, pad = 14.dp) { on.ruleBy(b) } }
                val soft = c.fill
                when (d.by) {
                    By.KIND -> FlowRow(Modifier.padding(top = 18.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { for (k in listOf(Kind.PDF, Kind.IMAGE, Kind.VIDEO, Kind.MUSIC, Kind.DOC, Kind.APP, Kind.ARCHIVE)) Pick(k.label, k in d.kinds) { on.ruleKind(k) } }
                    By.EXT -> {
                        Sub("The last part of the name. Pick one or more.", Modifier.padding(top = 16.dp, bottom = 10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((x, k) in d.exts.filter { e -> d.endings.none { it.first == e } }.map { it to 0 } + d.endings) Pick(if (k > 0) ".$x $k" else ".$x", x in d.exts) { on.ruleExt(x) }
                            Pick("Other", false) { on.ruleExt(null) }
                        }
                    }
                    By.NAME -> {
                        Sub("A word in the file’s name, such as invoice.", Modifier.padding(top = 16.dp, bottom = 10.dp))
                        Box(Modifier.fillMaxWidth().background(soft, RoundedCornerShape(20.dp)).padding(18.dp, 17.dp)) { if (d.word.isEmpty()) T("Type a word", size = 17.sp, weight = 500, color = c.mute); Field(d.word, on::ruleWord, Modifier.fillMaxWidth()) }
                    }
                    By.FILES -> if (d.index == null) Sub("Picked files move once.", Modifier.padding(top = 16.dp))
                    By.ALL -> {}
                }
            }
            if (d.once && (d.inside > 0 || d.deep) && d.by != By.FILES) Row3(Modifier.padding(top = 14.dp).tap(sink = 1f, onClick = on::ruleDeep), 10.dp) { Words("Include folders inside", "${files(d.inside)} more", weight = 500); Toggle(d.deep, "Include folders inside", on::ruleDeep) }
            if (d.once && d.by != By.FILES) Row3(Modifier.tap(sink = 1f, onClick = on::ruleKeep), 10.dp) { Words("Do this from now on", "Saves it as a rule", weight = 500); Toggle(d.keep, "Do this from now on", on::ruleKeep) }
            if (d.index != null) Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(8.dp)) { if (d.index > 0) Soft("Move up", Modifier.weight(1f), 50.dp, on::raiseRule); Soft("Delete rule", Modifier.weight(1f), 50.dp, on::deleteRule) }
            if (hits != null && d.narrowed && (d.from != null || !d.once || d.by == By.FILES)) Head(if (n == 0) "No files match right now" else "${files(n)} ${if (n == 1) "matches" else "match"} right now")
        }
        items(hits.orEmpty().take(60), { it.path }) { f -> Row3(Modifier.tap { on.peek(f) }, 10.dp) { Thumb(f, Modifier.size(40.dp, 48.dp)); Words(f.name, "${Sizes.text(f.size)}, in ${placeName(f.folder)}", weight = 500); Icon(if (f.kind == Kind.MUSIC) Ic.PLAY else Ic.EYE, 20.dp, c.mute) } }
        if (n > 60) item { T("and ${n - 60} more", Modifier.padding(top = 14.dp), 15.sp, 500) }
    }
}

@Composable
private fun RowScope.End(label: String, l: Look?, none: String, go: () -> Unit) = Column(
    Modifier.weight(1f).semantics { contentDescription = "$label ${l?.name ?: none}" }.tap(onClick = go).background(c.fill, RoundedCornerShape(24.dp)).padding(14.dp, 14.dp, 14.dp, 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    T(label, Modifier.padding(bottom = 8.dp), 15.sp, 500, c.mute)
    if (l != null) Folder(l.color, 8.6.dp, l.papers) else Dashed(86.dp, 67.dp, icon = Ic.FOLDER)
    T(l?.name ?: none, Modifier.padding(top = 10.dp), weight = 600)
}

/** A smaller choice under the main ones, blue so the two rows read apart. */
@Composable
private fun Pick(text: String, on: Boolean, go: () -> Unit) = Box(Modifier.height(40.dp).semantics { contentDescription = text }.tap(onClick = go).background(if (on) Blue else c.fill, RoundedCornerShape(14.dp)), Alignment.Center) { T(text, Modifier.padding(horizontal = 13.dp), 15.sp, 600, if (on) androidx.compose.ui.graphics.Color.White else c.ink) }

@Composable
private fun Filter(text: String, hint: String, change: (String) -> Unit) = Row(Modifier.padding(vertical = 8.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(20.dp)).padding(16.dp, 15.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Icon(Ic.SEARCH, 20.dp, c.mute); Box(Modifier.weight(1f)) { if (text.isEmpty()) T(hint, size = 17.sp, color = c.mute); Field(text, change, Modifier.fillMaxWidth()) }
}

private fun List<SpotUi>.like(q: String) = q.trim().let { t -> if (t.isEmpty()) this else filter { it.path.contains(t, true) || it.look.name.contains(t, true) } }

@Composable
private fun SpotRow(s: SpotUi, modifier: Modifier, count: Int, end: @Composable () -> Unit = {}) = Row3(modifier, 11.dp) { Folder(s.look.color, 5.dp, if (count > 0) s.look.papers else emptyList()); Words(s.look.name, "${s.place}, ${if (count == 0) "empty" else files(count)}"); end() }

/** Every folder on the phone. Search stays at the top, and the likeliest folders come first. */
@Composable
fun FoldersPage(ui: Ui, on: Do) {
    val p = ui.picker ?: return
    var q by remember { mutableStateOf("") }; var area by remember { mutableStateOf<String?>(null) }
    val b = rememberBackdrop(); val asked = q.trim()
    val all = ui.spots.orEmpty().filter { !p.from || it.files > 0 }
    // The big folders at the top of the phone, for narrowing down without typing.
    val areas = all.groupingBy { it.path.substringBefore('/') }.eachCount().filter { it.value > 1 }.keys.toList()
    val spots = all.filter { area == null || it.path.substringBefore('/') == area }.like(asked).sortedWith(compareBy({ it.all == 0 }, { !it.look.name.startsWith(asked, true) }, { !it.look.name.contains(asked, true) }, { it.look.name.lowercase() }))
    val state = rememberLazyListState()
    LaunchedEffect(asked, area) { state.scrollToItem(0) }
    Box(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(Modifier.fillMaxSize().behindGlass(b).background(c.bg).statusBarsPadding(), state, PaddingValues(0.dp, 86.dp, 0.dp, 60.dp)) {
            item("title") { Title(p.title, Modifier.padding(horizontal = 20.dp)) }
            if (asked.isEmpty() && area == null) {
                if (p.from && p.any) item("any") { Row3(Modifier.padding(horizontal = 20.dp).tap { on.chooseSource(null) }, 11.dp) { Dashed(50.dp, 39.dp, icon = Ic.SEARCH); Words("Any folder", "All the folders Tidy sorts") } }
                if (!p.from) item("near") {
                    Row(Modifier.padding(top = 18.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                        for (l in ui.near) Column(Modifier.width(88.dp).semantics { contentDescription = "Suggested ${l.name}" }.tap { on.chooseFolder(l.id) }, horizontalAlignment = Alignment.CenterHorizontally) { Folder(l.color, 7.dp, l.papers); Label(l.name, Modifier.padding(4.dp, 8.dp, 4.dp, 0.dp)) }
                        Column(Modifier.width(88.dp).tap(onClick = on::newFolder), horizontalAlignment = Alignment.CenterHorizontally) { Dashed(70.dp, 55.dp); Label("New folder", Modifier.padding(4.dp, 8.dp, 4.dp, 0.dp)) }
                    }
                }
            }
            if (asked.isEmpty() && areas.size > 1) item("areas") {
                Row(Modifier.padding(top = 22.dp, bottom = 4.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp)) { Pill("All", area == null, pad = 14.dp) { area = null }; for (a in areas) Pill(placeName(a), area == a, pad = 14.dp) { area = a } }
            }
            if (ui.spots == null) item("wait") { Sub("Looking…", Modifier.padding(20.dp, 14.dp)) }
            items(spots, { it.path }) { s -> SpotRow(s, Modifier.padding(horizontal = 20.dp).tap(sink = .99f) { if (p.from) on.chooseSource(s.look.id) else on.chooseFolder(s.look.id) }, s.files) }
            if (!p.from) items(ui.fresh.filter { area == null && it.name.contains(asked, true) }, { "new/" + it.id }) { l -> Row3(Modifier.padding(horizontal = 20.dp).tap(sink = .99f) { on.chooseFolder(l.id) }, 11.dp) { Folder(l.color, 5.dp, emptyList()); Words(l.name, "Tidy will create it") } }
            if (asked.isNotEmpty() && !p.from && all.none { it.look.name.equals(asked, true) } && ui.fresh.none { it.name.equals(asked, true) }) item("make") { Row3(Modifier.padding(horizontal = 20.dp).tap { on.makeFolder(asked) }, 11.dp) { Dashed(50.dp, 39.dp); Words("Create “$asked”", "A new folder in Documents") } }
            else if (ui.spots != null && spots.isEmpty()) item("none") { Sub("No folder has that name", Modifier.padding(20.dp, 14.dp)) }
        }
        // Outside the list, so it never scrolls away or loses the keyboard as the list changes.
        Row(Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth().height(56.dp).glass(b, 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).semantics { contentDescription = "Back" }.tap(sink = .9f, onClick = on::back), Alignment.Center) { Icon(Ic.BACK, 24.dp) }
            Box(Modifier.weight(1f), Alignment.CenterStart) { if (q.isEmpty()) T("Find a folder", size = 17.sp, weight = 500, color = c.mute); Field(q, { q = it }, Modifier.fillMaxWidth()) }
            if (q.isNotEmpty()) Box(Modifier.size(52.dp, 56.dp).semantics { contentDescription = "Clear" }.tap(sink = .9f) { q = "" }, Alignment.Center) { Icon(Ic.CLOSE, 20.dp) } else Box(Modifier.size(52.dp, 56.dp), Alignment.Center) { Icon(Ic.SEARCH, 20.dp, c.mute) }
        }
    }
}

@Composable
fun FilesPage(ui: Ui, on: Do) {
    var q by remember { mutableStateOf("") }
    val all = ui.pickFrom; val n = ui.picked.size
    val list = all.orEmpty().filter { q.isBlank() || it.name.contains(q.trim(), true) }
    Page("", on::back, "Pick files", "Tap a picture to look inside.", if (n == 0) "Pick at least one file" else "Use ${files(n)}", n > 0, on::useFiles) {
        item { Filter(q, "Find a file") { q = it }; if (all == null) Sub("Looking…", Modifier.padding(top = 8.dp)) else if (list.isEmpty()) Sub("No files here", Modifier.padding(top = 8.dp)) }
        items(list.take(500), { it.path }) { f ->
            val o = f.path in ui.picked
            Row3(pad = 9.dp) {
                Thumb(f, Modifier.semantics { contentDescription = "Look inside ${f.name}" }.tap { on.peek(f) }.size(48.dp, 56.dp))
                Row(Modifier.weight(1f).tap(sink = .99f) { on.togglePick(f) }) { Words(f.name, "${Sizes.text(f.size)}, in ${placeName(f.folder)}", weight = 500) }
                Check(o, "Pick ${f.name}") { on.togglePick(f) }
            }
        }
        if (list.size > 500) item { T("Showing the newest 500. Type a name to find others.", Modifier.padding(top = 14.dp), 15.sp, 500, lines = 2) }
    }
}

@Composable
fun MergePage(ui: Ui, on: Do) {
    var q by remember { mutableStateOf("") }
    val n = ui.marked.size
    Page("", on::back, "Merge folders", "Tick the ones to combine.", if (n < 2) "Pick at least two folders" else "Merge ${files(n, "folder")}", n >= 2, on::merge) {
        item { if (ui.spots == null) Sub("Looking…") else if (ui.spots.size > 6 || q.isNotEmpty()) Filter(q, "Find a folder") { q = it } }
        items(ui.spots.orEmpty().like(q), { it.path }) { s -> SpotRow(s, Modifier.tap(sink = .99f) { on.mark(s.look.id) }, s.all) { Check(s.look.id in ui.marked, "Mark ${s.look.name}") { on.mark(s.look.id) } } }
    }
}

/** Off until the person sets it up, because moving these files breaks them inside WhatsApp. */
@Composable
fun WhatsAppPage(ui: Ui, on: Do) = Page("Settings", on::back, "WhatsApp", if (ui.chats.none { it.on }) "Left alone until you choose something." else "New files are copied when you sort.".let { if (Switch.WHATSAPP in ui.switches) it else it.replace("copied", "moved") }) {
    item {
        Column(Modifier.padding(top = 6.dp).fillMaxWidth().background(c.fill, RoundedCornerShape(24.dp)).padding(18.dp, 16.dp)) {
            T("Why it’s off", weight = 600)
            Sub("WhatsApp opens photos and videos from its own folders. If they move, they stop opening in your chats. Tidy can make copies instead, which use extra space.", Modifier.padding(top = 4.dp), lines = 6)
        }
        Head("What to copy".let { if (Switch.WHATSAPP in ui.switches) it else "What to move" }, 28.dp)
    }
    items(ui.chats, { it.kind }) { x ->
        val name = if (x.kind == Kind.MUSIC) "Audio" else x.kind.label
        Row3(pad = 11.dp) { Row(Modifier.weight(1f).semantics { contentDescription = "Choose a folder for $name" }.tap { on.chatFolder(x.kind) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Folder(x.to.color, 5.6.dp, if (x.on) x.to.papers else emptyList()); Words(name, "To ${x.to.name}") }; Toggle(x.on, name) { on.chat(x.kind) } }
    }
    item {
        Head("Keep it safe", 28.dp); val o = Switch.WHATSAPP in ui.switches
        Row3(Modifier.tap(sink = 1f) { on.switch(Switch.WHATSAPP) }) { Words("Copy, don’t move", if (o) "Chats still open every file" else "Moved files won’t open in chats"); Toggle(o, "Copy, don’t move") { on.switch(Switch.WHATSAPP) } }
    }
}
