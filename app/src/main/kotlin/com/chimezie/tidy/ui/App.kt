package com.chimezie.tidy.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chimezie.tidy.core.placeName
import com.chimezie.tidy.core.Genres
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Names
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.Why

@Composable
fun TidyApp(ui: Ui, on: Do, look: (String) -> Look, freeze: Float? = null) {
    val dark = when (ui.theme) { Theme.SYSTEM -> isSystemInDarkTheme(); Theme.LIGHT -> false; Theme.DARK -> true }
    // The screens were drawn 390 wide. A narrower phone shows them slightly smaller, so nothing wraps or gets cut that didn't in the design.
    val real = LocalDensity.current; val fit = (LocalConfiguration.current.screenWidthDp / 390f).coerceIn(.88f, 1f)
    CompositionLocalProvider(Colors provides if (dark) Dark else Light, LocalDensity provides Density(real.density * fit, real.fontScale)) {
        BackHandler(ui.sheet != null || ui.screen !in setOf(Screen.HOME, Screen.WELCOME)) { if (ui.sheet != null) on.closeSheet() else on.back() }
        val b = rememberBackdrop()
        Box(Modifier.fillMaxSize().background(c.bg)) {
            Box(Modifier.fillMaxSize().behindGlass(b)) {
                AnimatedContent(ui.screen, transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(320, easing = CubicBezierEasing(.2f, .8f, .2f, 1f)), .965f)) togetherWith fadeOut(tween(120)) }, label = "screen") { s ->
                    val here = ui.copy(screen = s)
                    when (s) {
                        Screen.WELCOME -> Welcome(on); Screen.ACCESS -> Access(on); Screen.PICK -> Pick(here, on)
                        Screen.HOME -> Home(here, on); Screen.INBOX -> Inbox(here, on); Screen.RULES -> Rules(here, on, look); Screen.HISTORY -> HistoryTab(here, on, look)
                        Screen.PREVIEW -> Preview(here, on); Screen.SORTING -> Sorting(here, on, freeze); Screen.DONE -> Done(here, on); Screen.STOPPED -> Stopped(here, on)
                        Screen.GENRES -> GenresPage(here, on); Screen.ARTISTS -> ArtistsPage(here, on); Screen.MEMES -> MemesPage(here, on)
                        Screen.SEARCH -> SearchPage(here, on); Screen.DUPES -> DupesPage(here, on); Screen.LARGE -> LargePage(here, on)
                        Screen.SETTINGS -> SettingsPage(here, on); Screen.AUTO -> AutoPage(here, on); Screen.TRASH -> TrashPage(here, on); Screen.SESSION -> SessionPage(here, on)
                    }
                }
            }
            ui.toast?.let { t ->
                val low = if (ui.screen in setOf(Screen.HOME, Screen.INBOX, Screen.RULES, Screen.HISTORY)) 94.dp else 24.dp
                Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp, 0.dp, 20.dp, low).fillMaxWidth().heightIn(min = 56.dp).glass(b, 28.dp).padding(start = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(t.text, Modifier.weight(1f).padding(end = 12.dp), weight = 500, lines = 2)
                    if (t.undo) Box(Modifier.height(56.dp).tap(onClick = on::undoToast).padding(horizontal = 22.dp), Alignment.Center) { T("Undo", weight = 700) }
                }
            }
            AnimatedVisibility(ui.sheet != null, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) { Box(Modifier.fillMaxSize().background(c.scrim).semantics { contentDescription = "Close" }.clickable(remember { MutableInteractionSource() }, null, onClick = on::closeSheet)) }
            // The last sheet stays drawn while it slides away.
            val last = remember { arrayOfNulls<Sheet>(1) }; if (ui.sheet != null) last[0] = ui.sheet
            AnimatedVisibility(ui.sheet != null, Modifier.align(Alignment.BottomCenter), slideInVertically(spring(.82f, 420f)) { it }, slideOutVertically(tween(200)) { it }) {
                last[0]?.let { s ->
                    Column(Modifier.imePadding().navigationBarsPadding().padding(10.dp).fillMaxWidth().glass(b, 34.dp, under = c.scrim).clickable(remember { MutableInteractionSource() }, null) {}.verticalScroll(rememberScrollState()).padding(20.dp, 26.dp, 20.dp, 18.dp)) { SheetBody(s, ui, on, look) }
                }
            }
        }
    }
}

@Composable private fun H(text: String) = T(text, size = 24.sp, weight = 700, tight = true, lines = 2)
@Composable private fun P(text: String) = T(text, Modifier.padding(top = 8.dp, bottom = 18.dp), lines = 4)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.SheetBody(s: Sheet, ui: Ui, on: Do, look: (String) -> Look) {
    val soft = c.ink.copy(alpha = .09f)
    @Composable fun part(label: String, body: @Composable () -> Unit) { T(label, Modifier.padding(bottom = 8.dp), 15.sp, 500); FlowRow(Modifier.padding(bottom = 18.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { body() } }
    when (s) {
        is Sheet.Suggest -> { H("Send ${s.word}s to ${s.dest}?".replace("ss to", "s to")); P("Matches any file named “${s.word}”."); Main("Make it a rule", onClick = on::acceptSuggestion); Plain("Not now", onClick = on::closeSheet) }
        is Sheet.EditRule -> {
            H(if (s.index == null) "New rule" else "Edit rule"); Gap(18.dp)
            part("When a file is") { if (s.fixed != null) Pill(s.fixed, true, soft, 13.dp) {} else for (k in listOf(Kind.PDF, Kind.IMAGE, Kind.VIDEO, Kind.MUSIC, Kind.DOC, Kind.APP)) Pill(k.label, s.kind == k, soft, 13.dp) { on.ruleKind(k) } }
            part("And it’s in") { for (x in ui.sources.filter { it.picked }) Pill(x.look.name, s.source == x.id, soft, 13.dp) { on.ruleSource(x.id) }; Pill("Any folder", s.source == null, soft, 13.dp) { on.ruleSource(null) } }
            if (s.dest.isNotEmpty()) part("Move it to") { for (d in (listOf("Work", "Receipts", "PDFs") + s.dest).distinct()) Pill(d, s.dest == d, soft, 13.dp) { on.ruleDest(d) }; Pill("Other", false, soft, 13.dp) { on.ruleDest(null) } }
            if (s.matches != null) T("${files(s.matches)} ${if (s.matches == 1) "matches" else "match"} right now", Modifier.padding(top = 2.dp, bottom = 16.dp), weight = 500)
            Main("Save rule", onClick = on::saveRule)
            if (s.index != null) Row { if (s.index > 0) Plain("Move up", Modifier.weight(1f), on::raiseRule); Plain("Delete rule", Modifier.weight(1f), on::deleteRule) }
        }
        is Sheet.File -> {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { Thumb(s.item, Modifier.size(84.dp, 102.dp), em = 17.dp); Column(Modifier.weight(1f)) { T(s.item.name, size = 20.sp, weight = 700, lines = 3, tight = true); T(s.sub, Modifier.padding(top = 6.dp), 15.sp) } }
            Row(Modifier.padding(top = 22.dp, bottom = 6.dp).fillMaxWidth()) { for ((ic, n, f) in listOf(Triple(Ic.OPEN, "Open", on::view), Triple(Ic.SHARE, "Share", on::share), Triple(Ic.MOVE, "Move", on::move), Triple(Ic.PEN, "Rename", on::rename))) Column(Modifier.weight(1f).tap { f() }, Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) { Box(Modifier.size(58.dp).background(soft, CircleShape), Alignment.Center) { Icon(ic, 24.dp) }; T(n, size = 15.sp, weight = 600) } }
            Plain("Move to Trash", onClick = on::trashFile)
        }
        is Sheet.Folders -> { H(s.title); Grid(ui.folders, on::chooseFolder, on::newFolder) }
        is Sheet.Genre -> { H(s.artist ?: "No artist name"); Grid(Genres.all.map(look), on::setGenre, null) }
        is Sheet.Name -> {
            H(s.title); T("Name", Modifier.padding(top = 16.dp, bottom = 8.dp), 15.sp, 500)
            val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Field(s.text, on::typed, Modifier.fillMaxWidth().focusRequester(focus).background(soft, RoundedCornerShape(20.dp)).padding(18.dp, 17.dp), on::submitName)
            Gap(18.dp); Main(s.button, enabled = s.text.isNotBlank(), onClick = on::submitName); Plain("Cancel", onClick = on::closeSheet)
        }
        is Sheet.Clash -> {
            H(if (s.names.size == 1) "1 name is already taken" else "${s.names.size} names are already taken"); P("Nothing in ${s.dest} gets replaced.")
            Column(Modifier.padding(bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
                for ((a, b) in s.names.take(4)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { PaperCard(Kind.of(a).paper, 40.dp, 48.dp, 8.dp, 9.dp); Column { T(a, weight = 600); T("Will be saved as $b", size = 15.sp) } }
                if (s.names.size > 4) T("and ${s.names.size - 4} more", weight = 500)
            }
            Main("Keep both and sort") { on.clash(true) }; Plain(if (s.names.size == 1) "Skip this one" else "Skip these ${s.names.size}") { on.clash(false) }
        }
        is Sheet.Compare -> ui.dupes?.getOrNull(s.index)?.let { Compare(s.index, it, ui, on, soft) }
        is Sheet.Confirm -> { H(s.title); P(s.body); Main(s.button, onClick = on::confirm); Plain("Cancel", onClick = on::closeSheet) }
    }
}

@Composable
private fun Grid(all: List<Look>, pick: (String) -> Unit, new: (() -> Unit)?) = Column(Modifier.padding(top = 24.dp, bottom = 8.dp), Arrangement.spacedBy(22.dp)) {
    val cells: List<Look?> = all + if (new != null) listOf(null) else emptyList()
    for (row in cells.chunked(3)) Row {
        for (l in row) Column(Modifier.weight(1f).tap { if (l != null) pick(l.name) else new?.invoke() }, horizontalAlignment = Alignment.CenterHorizontally) {
            if (l != null) Folder(l.color, 7.8.dp, l.papers) else { val m = c.mute; Box(Modifier.padding(top = 4.5.dp).size(78.dp, 61.dp).drawBehind { drawRoundRect(m, cornerRadius = CornerRadius(12.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))) }, Alignment.Center) { Icon(Ic.PLUS, 24.dp) } }
            T(l?.name ?: "New folder", Modifier.padding(top = 8.dp), 15.sp, 600)
        }
        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
    }
}

@Composable
private fun Compare(i: Int, d: DupeUi, ui: Ui, on: Do, soft: androidx.compose.ui.graphics.Color) {
    val g = d.group; val n = g.versions.size
    H(if (g.identical) "Which copy stays?" else "Which version stays?")
    P(when { d.keep == null && g.keep == null -> g.why.text + "."; d.keep == null -> "Tap one to keep only that."; d.keep == g.keep -> g.why.text + "."; else -> "Your pick. The others go to Trash." })
    for (row in g.versions.indices.chunked(if (n == 4) 2 else 3)) Row(Modifier.padding(bottom = 10.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        for (v in row) {
            val on1 = d.keep == null || d.keep == v; val f = g.versions[v]
            Column(Modifier.weight(1f).semantics { stateDescription = if (on1) "Keep" else "Remove" }.tap { on.keep(i, v) }.alpha(if (on1) 1f else .62f).background(soft, RoundedCornerShape(22.dp)).then(if (on1) Modifier.border(3.dp, Blue, RoundedCornerShape(22.dp)) else Modifier).padding(8.dp, 8.dp, 8.dp, 12.dp)) {
                Thumb(f.item, Modifier.fillMaxWidth().height(104.dp), 15.dp, if (row.size > 2) 15.dp else 19.dp)
                Column(Modifier.padding(4.dp, 10.dp, 0.dp, 0.dp)) { T(if (on1) "Keep" else "Remove", weight = 700); if (f.quality != Sizes.text(f.item.size)) T(f.quality, size = 14.sp); T(Sizes.text(f.item.size), size = 14.sp); T(placeName(f.item.folder), size = 14.sp) }
            }
        }
    }
    val kept = d.kept
    if (kept != null && Names.tidy(kept.name) != null) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(d.newName ?: kept.name, weight = 600); T(if (d.newName != null) "Takes “${Names.dropped(kept.name)}” off the name" else "Keeps the name as it is", size = 15.sp) }; Toggle(d.newName != null, "Tidy this name") { on.tidyOne(i) } }
    val all = if (n == 2) "both" else "all $n"
    Gap(10.dp); Main(if (d.keep == null) "Keep $all" else "Keep this one", onClick = on::closeSheet)
    if (d.keep != null) Plain("Keep $all instead") { on.keep(i, null) }
}
