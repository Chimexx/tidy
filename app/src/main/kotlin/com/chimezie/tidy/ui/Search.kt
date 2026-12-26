package com.chimezie.tidy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.core.Age
import com.chimezie.tidy.core.Narrow
import com.chimezie.tidy.core.Shown
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.Sort
import com.chimezie.tidy.core.browse.Entry

/** Finding a file by its name, the words inside it, its age and its type. */
@Composable
fun SearchPage(ui: Ui, on: Do, clean: Boolean) {
    val n = ui.narrow
    val searching = ui.query.isNotBlank() || n.any
    // The filters fold away once there is something typed, and can be opened again.
    var folded by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val open = folded?.not() ?: ui.query.isBlank()
    val shown = remember(ui.hits, clean) { if (clean) Shown.of(ui.hits.map { it.name }) else emptyMap() }
    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tap(Ic.BACK, "Back", on::back)
            key(ui.asked) { Field(ui.query, on::search, Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 14.dp), "Search files", search = on::keepSearch) }
            if (ui.query.isEmpty()) Tap(Ic.MIC, "Search by voice", on::speak) else Tap(Ic.CLOSE, "Clear") { on.search("") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item("filters") {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Row(Modifier.fillMaxWidth().height(48.dp).semantics { stateDescription = if (open) "Open" else "Closed" }.tap(sink = .99f) { folded = open }, verticalAlignment = Alignment.CenterVertically) {
                        T("Filters", Modifier.weight(1f), 19.sp, 600)
                        val turn by animateFloatAsState(if (open) 180f else 0f, label = "fold")
                        Icon(Ic.CHEVRON, 20.dp, c.mute, modifier = Modifier.graphicsLayer { rotationZ = turn })
                    }
                    AnimatedVisibility(open) { Filters(n, on) }
                    if (!open) InUse(n, on)
                }
            }
            if (searching) {
                item("count") {
                    val count = if (ui.finding && ui.hits.isEmpty()) "Looking…" else if (ui.hits.isEmpty()) "No files match" else "${if (ui.hits.size >= 300) "First 300 files" else files(ui.hits.size)}${if (ui.finding) ", still looking" else ""}"
                    T(count, Modifier.padding(20.dp, 14.dp, 20.dp, 4.dp), 14.sp, 600, c.mute)
                    if (ui.hits.isEmpty() && !ui.finding) T(if (n.any) "Try fewer filters." else if (!n.inside) "Try part of the name, or search inside files." else "Try part of the name.", Modifier.padding(horizontal = 20.dp), 15.sp, color = c.mute, lines = 2)
                }
                items(ui.hits, { it.path }) { f ->
                    Item(
                        shown[f.name] ?: f.name, "${where(f.folder).ifEmpty { "Phone" }}, ${Sizes.text(f.size)}, ${dayText(f.modified, ui.now)}", go = { on.openFile(f) },
                        art = { EntryArt(Entry(f.path, false, f.size, f.modified), 40.dp) },
                    )
                }
            } else if (ui.searches.isNotEmpty()) item("recent") { Lately(ui.searches, on) }
        }
    }
}

@Composable
private fun Tap(ic: Ic, label: String, go: () -> Unit) = Box(Modifier.size(46.dp).semantics { contentDescription = label }.tap(sink = .88f, onClick = go), Alignment.Center) { Icon(ic, 22.dp) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Filters(n: Narrow, on: Do) = Column {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap(sink = .99f) { on.narrow(n.copy(inside = !n.inside)) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("Search inside files"); T("Text, Word, Excel and PowerPoint", size = 13.5.sp, color = c.mute, lines = 2) }
        Toggle(n.inside, "Search inside files") { on.narrow(n.copy(inside = !n.inside)) }
    }
    @Composable fun group(name: String, chips: @Composable () -> Unit) {
        T(name, Modifier.padding(top = 16.dp, bottom = 8.dp), 14.sp, 600, c.mute)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
    group("Time") { for (a in Age.entries) Chip(a.label, n.age == a) { on.narrow(n.copy(age = a.takeIf { n.age != a })) } }
    group("Type") { for (s in Sort.entries) Chip(s.label, n.sort == s) { on.narrow(n.copy(sort = s.takeIf { n.sort != s }, format = null)) } }
    val sort = n.sort
    AnimatedVisibility(sort != null) {
        Column { group("Format") { for (f in sort?.formats.orEmpty()) Chip(f.uppercase(), n.format == f) { on.narrow(n.copy(format = f.takeIf { n.format != f })) } } }
    }
}

/** The filters that are on, while the rest are folded away. */
@Composable
private fun InUse(n: Narrow, on: Do) {
    val set = listOfNotNull(
        "Inside files".takeIf { n.inside }?.let { it to n.copy(inside = false) }, n.age?.let { it.label to n.copy(age = null) },
        n.sort?.let { it.label to n.copy(sort = null, format = null) }, n.format?.let { it.uppercase() to n.copy(format = null) },
    )
    if (set.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), Arrangement.spacedBy(8.dp)) { for ((name, without) in set) Removable(name, "Remove $name filter") { on.narrow(without) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Lately(all: List<String>, on: Do) = Column(Modifier.padding(horizontal = 20.dp)) {
    Box(Modifier.padding(top = 20.dp, bottom = 12.dp).fillMaxWidth().height(1.dp).background(c.line))
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        T("Recent searches", Modifier.weight(1f), 19.sp, 600)
        Box(Modifier.height(44.dp).tap(onClick = on::forgetSearches).padding(start = 12.dp), Alignment.Center) { T("Clear all", size = 15.sp, weight = 600, color = c.accent) }
    }
    FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (q in all) Removable(q, "Forget $q", { on.searchFor(q) }) { on.forgetSearch(q) } }
}

@Composable
private fun Chip(text: String, on: Boolean, go: () -> Unit) =
    Box(Modifier.height(40.dp).semantics { stateDescription = if (on) "Selected" else "Not selected" }.tap(onClick = go).background(if (on) c.accent.copy(alpha = .18f) else Color.Transparent, CircleShape).border(if (on) 1.6.dp else 1.dp, if (on) c.accent else c.ink.copy(alpha = .22f), CircleShape).padding(horizontal = 16.dp), Alignment.Center) {
        T(text, Modifier.midCaps(14.5.sp), 14.5.sp, if (on) 600 else 400, grow = false)
    }

@Composable
private fun Removable(text: String, label: String, go: () -> Unit = {}, remove: () -> Unit) =
    Row(Modifier.height(40.dp).background(c.fill, CircleShape), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.widthIn(max = 240.dp).height(40.dp).tap(onClick = go).padding(start = 16.dp), Alignment.Center) { T(text, Modifier.midCaps(14.5.sp), 14.5.sp, grow = false) }
        Box(Modifier.size(38.dp, 40.dp).semantics { contentDescription = label }.tap(sink = .85f, onClick = remove), Alignment.Center) { Icon(Ic.CLOSE, 12.dp, c.mute) }
    }
