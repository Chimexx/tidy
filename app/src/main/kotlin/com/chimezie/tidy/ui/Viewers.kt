package com.chimezie.tidy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.browse.BrowseDo
import com.chimezie.tidy.browse.Viewer
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.browse.Entry
import com.chimezie.tidy.core.view.Block
import com.chimezie.tidy.core.view.Markdown
import com.chimezie.tidy.core.view.Span
import com.chimezie.tidy.core.view.Table

/** A file open over the browser. */
@Composable
fun ViewerScreen(v: Viewer, toast: Toast?, on: BrowseDo, lent: Boolean = false) {
    val b = rememberBackdrop()
    // Nothing under the file can be tapped through it.
    Box(Modifier.fillMaxSize().background(c.bg).clickable(remember { MutableInteractionSource() }, null) {}.imePadding()) {
        Column(Modifier.fillMaxSize().behindGlass(b).background(c.bg).statusBarsPadding()) {
            ViewerHead(v, on, lent)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (v) {
                    is Viewer.Loading -> Middle("Opening…", "")
                    is Viewer.Failed -> Middle("Can’t show this file", v.why) { Main("Open with another app", Modifier.padding(top = 20.dp)) { on.openWith(v.path) } }
                    is Viewer.Text -> TextView(v, on)
                    is Viewer.Grid -> TableView(v, on)
                    is Viewer.Pdf -> PdfView(v.path) { on.openWith(v.path) }
                    is Viewer.Archive -> ArchiveView(v, on)
                }
            }
        }
        if (v is Viewer.Archive && !v.choosing) BottomGlass(b) {
            Row(Modifier.glass(b, 36.dp).padding(8.dp), Arrangement.spacedBy(8.dp)) {
                val some = if (v.marked.isEmpty()) "" else " ${v.marked.size}"
                if (lent) Main("Unpack$some to…", Modifier.weight(1f)) { on.extractChoice(true) }
                else {
                    Soft("Unpack to…", Modifier.weight(1f), 58.dp) { on.extractChoice(true) }
                    Main("Unpack$some here", Modifier.weight(1.4f)) { on.extract() }
                }
            }
        }
        if (v is Viewer.Archive && v.choosing) Panel(b, { on.extractChoice(false) }) {
            T("Unpack to", Modifier.padding(20.dp, 4.dp, 20.dp, 8.dp), 19.sp, 600)
            if (v.places.isEmpty()) T("Open the folder you want in another tab, then come back to this file.", Modifier.padding(20.dp, 4.dp), 15.sp, color = c.mute, lines = 3)
            for ((path, label) in v.places) Row(Modifier.fillMaxWidth().tap(sink = .99f) { on.extract(path) }.heightIn(min = 54.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Icon(Ic.FOLDER, 22.dp); T(label, Modifier.weight(1f), lines = 2)
            }
        }
        if (v is Viewer.Text && v.leaving) Panel(b, on::keepEditing) {
            T("Save your changes?", Modifier.padding(20.dp, 4.dp, 20.dp, 2.dp), 19.sp, 600)
            T(v.name, Modifier.padding(horizontal = 20.dp), 14.sp, color = c.mute)
            Main("Save", Modifier.padding(16.dp, 14.dp, 16.dp, 0.dp)) { on.save() }
            Plain("Discard changes", onClick = on::discard)
            Plain("Keep editing", onClick = on::keepEditing)
        }
        toast?.let { t -> ToastBar(b, t, on::undo, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, if (v is Viewer.Archive) 108.dp else 24.dp)) }
    }
}

@Composable
private fun BoxScope.Panel(b: Backdrop, close: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(c.scrim).semantics { contentDescription = "Close" }.clickable(remember { MutableInteractionSource() }, null, onClick = close))
    Column(Modifier.align(Alignment.BottomCenter).statusBarsPadding().padding(top = 28.dp).navigationBarsPadding().padding(8.dp).fillMaxWidth().glass(b, 30.dp, under = c.scrim)
        .clickable(remember { MutableInteractionSource() }, null) {}.verticalScroll(rememberScrollState()).padding(top = 18.dp, bottom = 12.dp), content = content)
}

@Composable
private fun ViewerHead(v: Viewer, on: BrowseDo, lent: Boolean) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 6.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Press(Ic.BACK, "Close file", on::closeViewer)
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            T(middle(v.name, 30), size = 17.sp, weight = 600, grow = false, tight = true)
            val sub = when (v) {
                is Viewer.Text -> if (v.changed) "Not saved" else v.readOnly ?: ""
                is Viewer.Grid -> "${v.table.rows.size}${if (v.table.more) "+" else ""} rows, ${v.table.columns} columns"
                is Viewer.Archive -> if (v.marked.isNotEmpty()) "${v.marked.size} marked" else if (v.dir.isEmpty()) "${v.entries.count { !it.folder }} files inside" else v.dir.replace("/", " › ")
                else -> ""
            }
            if (sub.isNotEmpty()) T(sub, Modifier.padding(top = 2.dp), 12.5.sp, color = c.mute, grow = false, tight = true)
        }
        if (v is Viewer.Text) {
            if (v.editing && v.json) Word("Format", c.accent, on::format)
            if (v.readOnly == null) {
                if (v.changed) Word("Save", c.accent, on::save)
                Word(if (v.editing) "Done" else "Edit", c.ink) { on.edit(!v.editing) }
            }
        }
        // Another app only lent this one, so it has to be saved to be kept.
        if (lent && v !is Viewer.Loading) Word("Save", c.accent) { on.keep(listOf(v.path)) }
        if (v !is Viewer.Loading) Press(Ic.OPEN, "Open with another app") { on.openWith(v.path) }
    }
}

@Composable private fun Press(ic: Ic, label: String, go: () -> Unit) =
    Box(Modifier.size(46.dp).semantics { contentDescription = label }.tap(sink = .85f, onClick = go), Alignment.Center) { Icon(ic, 22.dp) }

@Composable private fun Word(text: String, color: Color, go: () -> Unit) =
    Box(Modifier.height(44.dp).tap(onClick = go).padding(horizontal = 10.dp), Alignment.Center) { T(text, size = 15.sp, weight = 600, color = color, grow = false) }

@Composable
private fun Middle(title: String, sub: String, more: @Composable () -> Unit = {}) =
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        T(title, weight = 600, size = 18.sp, align = TextAlign.Center, lines = 2)
        if (sub.isNotEmpty()) T(sub, Modifier.padding(top = 6.dp), 15.sp, color = c.mute, align = TextAlign.Center, lines = 4)
        more()
    }

/** Long names keep their start and their ending. */
internal fun middle(name: String, max: Int) = if (name.length <= max) name else name.take(max - 11) + "…" + name.takeLast(10)

// ---- text

private fun code(color: Color, size: Float = 13.5f) = TextStyle(color = color, fontFamily = FontFamily.Monospace, fontSize = size.sp, lineHeight = 1.5.em)

private val json = Regex("""("(?:\\.|[^"\\])*")(\s*:)?|\b(true|false|null)\b|-?\b\d+(?:\.\d+)?(?:[eE][+-]?\d+)?\b""")

/** Names, words and numbers each in their own colour. */
private fun paint(text: String, key: Color, word: Color, number: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    for (m in json.findAll(text)) {
        val quoted = m.groups[1]
        val colour = when { quoted != null -> if (m.groups[2] != null) key else word; else -> number }
        val range = quoted?.range ?: m.range
        addStyle(SpanStyle(color = colour), range.first, range.last + 1)
    }
}

@Composable
private fun TextView(v: Viewer.Text, on: BrowseDo) {
    val key = c.accent; val word = if (c.dark) Color(0xFF8FD6A8) else Color(0xFF1C7A45); val number = if (c.dark) Color(0xFFFFB57A) else Color(0xFFAE4E0B)
    Column(Modifier.fillMaxSize()) {
        v.problem?.let { T(it, Modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 8.dp).background(c.danger.copy(alpha = .12f), RoundedCornerShape(12.dp)).padding(14.dp, 10.dp), 14.sp, color = c.danger, lines = 2) }
        when {
            v.editing -> {
                // The field keeps its own cursor, and starts again when the text is replaced from outside.
                var field by remember(v.path, v.version) { mutableStateOf(v.text) }
                val shade = remember(v.json, key, word, number) { if (v.json) VisualTransformation { TransformedText(paint(it.text, key, word, number), OffsetMapping.Identity) } else VisualTransformation.None }
                BasicTextField(
                    field, { field = it; on.draft(it) },
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp, 8.dp, 18.dp, 80.dp).semantics { contentDescription = "File contents" },
                    textStyle = code(c.ink, 14f), cursorBrush = SolidColor(c.accent), visualTransformation = shade,
                )
            }
            v.markdown -> MarkdownView(v.text)
            v.text.isEmpty() -> Middle("Empty file", if (v.readOnly == null) "Tap Edit to write in it." else "")
            else -> {
                val lines = remember(v.text) { v.text.split('\n').flatMap { it.chunked(2_000).ifEmpty { listOf("") } } }
                val gutter = (lines.size.toString().length * 9 + 8).dp
                SelectionContainer {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp, 4.dp, 14.dp, 48.dp)) {
                        itemsIndexed(lines) { i, line ->
                            Row {
                                BasicText("${i + 1}", Modifier.width(gutter).padding(end = 10.dp), style = code(c.mute.copy(alpha = .6f), 12f).copy(textAlign = TextAlign.End))
                                BasicText(if (v.json) paint(line, key, word, number) else AnnotatedString(line), Modifier.weight(1f), style = code(c.ink))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rich(spans: List<Span>): AnnotatedString {
    val link = c.accent; val plate = c.ink.copy(alpha = .1f)
    return buildAnnotatedString {
        for (s in spans) withStyle(
            SpanStyle(
                fontWeight = if (s.bold) FontWeight.Bold else null, fontStyle = if (s.italic) FontStyle.Italic else null,
                fontFamily = if (s.code) FontFamily.Monospace else null, background = if (s.code) plate else Color.Unspecified,
                color = if (s.link != null) link else Color.Unspecified,
                textDecoration = if (s.struck) TextDecoration.LineThrough else if (s.link != null) TextDecoration.Underline else null,
            ),
        ) { append(s.text) }
    }
}

@Composable
private fun Rich(spans: List<Span>, modifier: Modifier = Modifier, size: Float = 16f, weight: Int = 400, color: Color = c.ink) =
    BasicText(rich(spans), modifier, style = TextStyle(color = color, fontFamily = Onest, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = if (size > 18f) 1.25.em else 1.55.em))

@Composable
private fun MarkdownView(text: String) {
    val blocks = remember(text) { Markdown.read(text) }
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 4.dp, 20.dp, 56.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(blocks) { b ->
                when (b) {
                    is Block.Heading -> Rich(b.text, Modifier.padding(top = if (b.level < 3) 10.dp else 4.dp), listOf(27f, 22f, 18.5f, 17f, 16f, 15f)[b.level - 1], 700)
                    is Block.Para -> Rich(b.text)
                    is Block.Item -> Row(Modifier.padding(start = (b.depth * 20).dp), Arrangement.spacedBy(10.dp)) {
                        when {
                            b.done != null -> Box(Modifier.padding(top = 4.dp).size(18.dp).background(if (b.done == true) c.accent else Color.Transparent, RoundedCornerShape(6.dp)).border(1.6.dp, if (b.done == true) c.accent else c.mute, RoundedCornerShape(6.dp)).semantics { stateDescription = if (b.done == true) "Done" else "Not done" }, Alignment.Center) { if (b.done == true) Icon(Ic.CHECK, 12.dp, c.onAccent, 3.2f) }
                            else -> T(b.mark ?: "•", Modifier.widthIn(min = 14.dp).padding(top = 1.dp), color = c.accent, weight = 700, grow = false)
                        }
                        Rich(b.text, Modifier.weight(1f), color = if (b.done == true) c.mute else c.ink)
                    }
                    is Block.Code -> Box(Modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(16.dp)).horizontalScroll(rememberScrollState()).padding(14.dp)) { BasicText(b.text, style = code(c.ink, 13f), softWrap = false) }
                    is Block.Quote -> Row(Modifier.fillMaxWidth().background(c.accent.copy(alpha = .1f), RoundedCornerShape(14.dp)).padding(14.dp, 10.dp)) { Rich(b.text, color = c.mute) }
                    is Block.Grid -> Cells(b.head, b.rows)
                    Block.Rule -> Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(c.line))
                }
            }
        }
    }
}

@Composable
private fun Cells(head: List<String>, rows: List<List<String>>) {
    val widths = remember(head, rows) { widths(head, rows) }
    Column(Modifier.horizontalScroll(rememberScrollState()).background(c.fill, RoundedCornerShape(16.dp)).padding(vertical = 4.dp)) {
        for ((n, row) in (listOf(head) + rows.take(200)).withIndex()) Row {
            row.forEachIndexed { i, cell -> T(cell, Modifier.width(widths[i].dp).padding(12.dp, 8.dp), 14.sp, if (n == 0) 700 else 400, lines = 3, grow = false) }
        }
    }
}

// ---- tables

/** Each column is about as wide as what's in it, within reason. */
private fun widths(head: List<String>, rows: List<List<String>>): List<Int> = head.indices.map { i ->
    val longest = maxOf(head[i].length + 2, rows.asSequence().take(100).maxOfOrNull { it[i].length } ?: 0)
    (longest * 8 + 26).coerceIn(64, 232)
}

@Composable
private fun TableView(v: Viewer.Grid, on: BrowseDo) {
    val t: Table = v.table
    if (t.columns == 0) return Middle("Empty table", "")
    val widths = remember(t) { widths(t.head, t.rows) }
    val numbers = remember(t) { t.head.indices.map { i -> t.rows.take(100).map { it[i] }.filter { it.isNotBlank() }.let { cells -> cells.isNotEmpty() && cells.all { Table.number(it) != null } } } }
    val across = rememberScrollState()
    val gutter = (t.rows.size.toString().length * 9 + 18).dp
    val zoom = Zoom.current
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(16.dp))) {
            Box(Modifier.width(gutter).height(46.dp))
            Row(Modifier.weight(1f).horizontalScroll(across)) {
                t.head.forEachIndexed { i, name ->
                    val sorted = v.sorted == i
                    Row(Modifier.width((widths[i] * zoom).dp).height(46.dp).semantics { contentDescription = "Sort by $name"; if (sorted) stateDescription = if (v.ascending) "Ascending" else "Descending" }.tap(sink = .96f) { on.sortTable(i) }.padding(horizontal = 10.dp), Arrangement.spacedBy(4.dp, if (numbers[i]) Alignment.End else Alignment.Start), Alignment.CenterVertically) {
                        T(name, Modifier.weight(1f, fill = false), 13.5.sp, 700, if (sorted) c.accent else c.ink, grow = false)
                        if (sorted) Icon(if (v.ascending) Ic.UP else Ic.DOWN_PLAIN, 13.dp, c.accent, 2.4f)
                    }
                }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 48.dp)) {
            itemsIndexed(v.rows) { n, row ->
                Row(Modifier.fillMaxWidth().background(if (n % 2 == 1) c.fill.copy(alpha = .6f) else Color.Transparent, RoundedCornerShape(10.dp)), verticalAlignment = Alignment.CenterVertically) {
                    T("${n + 1}", Modifier.width(gutter).padding(end = 8.dp), 12.sp, color = c.mute, align = TextAlign.End, mono = true, grow = false)
                    Row(Modifier.weight(1f).horizontalScroll(across)) {
                        row.forEachIndexed { i, cell -> T(cell, Modifier.width((widths[i] * zoom).dp).padding(10.dp, 11.dp), 14.sp, align = if (numbers[i]) TextAlign.End else TextAlign.Start, mono = numbers[i], lines = 2, grow = false) }
                    }
                }
            }
            if (t.more) item { T("Only the first ${t.rows.size} rows are shown", Modifier.padding(12.dp), 14.sp, color = c.mute) }
        }
    }
}

// ---- archives

@Composable
private fun ArchiveView(v: Viewer.Archive, on: BrowseDo) {
    val rows = remember(v.entries, v.dir) { v.rows }
    if (rows.isEmpty()) return Middle("Nothing inside", "")
    val line = c.line
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 130.dp)) {
        items(rows, key = { it.path }) { p ->
            val marked = p.path in v.marked
            val e = Entry("/${p.path}", p.folder, p.size, p.modified)
            Row(Modifier.fillMaxWidth().background(if (marked) c.accent.copy(alpha = .13f) else Color.Transparent).tap(sink = .99f) { if (p.folder) on.archiveDir(p.path) else on.archiveOpen(p.path) }.heightIn(min = 62.dp * Zoom.current).padding(start = 20.dp, end = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Box(Modifier.width(40.dp), Alignment.Center) { EntryArt(e, 40.dp) }
                Column(Modifier.weight(1f)) {
                    T(middle(p.name, 34), size = 16.sp)
                    T(if (p.folder) "Folder" else Sizes.text(p.size), size = 13.5.sp, color = c.mute)
                }
                Check(marked, "Mark ${p.name}") { on.archiveMark(p.path) }
            }
        }
    }
}
