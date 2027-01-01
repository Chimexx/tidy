package com.chimezie.tidy.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import android.os.Build
import com.chimezie.tidy.browse.BrowseDo
import com.chimezie.tidy.browse.BrowseUi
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
import androidx.compose.foundation.layout.statusBarsPadding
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
import com.chimezie.tidy.clean.CleanDo
import com.chimezie.tidy.clean.CleanUi
import com.chimezie.tidy.core.placeName
import com.chimezie.tidy.core.Genres
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Names
import com.chimezie.tidy.core.Sizes
import com.chimezie.tidy.core.Why

/** The chosen colours, text size and icons, for a page that was [drawn] this wide. */
@Composable
fun Skin(ui: Ui, drawn: Float, content: @Composable () -> Unit) {
    val dark = when (ui.theme) { Theme.SYSTEM -> isSystemInDarkTheme(); Theme.LIGHT -> false; Theme.DARK -> true }
    val context = LocalContext.current
    var accent = Accent.of(ui.accent)
    var shade = if (dark) accent.night else accent.light; var tint = accent.tint
    parseHex(ui.accent)?.let { own -> shade = readable(own, dark); tint = own }
    if (parseHex(ui.accent) == null && accent == Accent.WALLPAPER && Build.VERSION.SDK_INT >= 31) {
        shade = Color(context.getColor(if (dark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600))
        tint = Color(context.getColor(android.R.color.system_accent1_400))
    }
    // The first screens were drawn 390 wide and the newer ones 360. A narrower phone shows either a little smaller, so nothing wraps or gets cut that didn't in the design.
    val real = LocalDensity.current; val width = LocalConfiguration.current.screenWidthDp
    val fit = (width / drawn).coerceIn(.88f, 1f)
    CompositionLocalProvider(
        Colors provides palette(dark, ui.darkGrey, shade, tint), LocalDensity provides Density(real.density * fit, real.fontScale * ui.textSize.scale),
        Header provides HeaderArt.of(ui.header), FolderStyle provides ui.folderStyle, FileStyle provides ui.fileStyle,
        Root provides ui.root, Zoom provides ui.textSize.scale, content = content,
    )
}

@Composable
fun TidyApp(ui: Ui, on: Do, look: (String) -> Look, freeze: Float? = null, browse: BrowseUi = BrowseUi(), files: BrowseDo = object : BrowseDo {}, clean: CleanUi = CleanUi(), cleaner: CleanDo = object : CleanDo {}) =
    Skin(ui, if (ui.screen in newer) 360f else 390f) { Pages(ui, on, look, freeze, browse, files, clean, cleaner) }

@Composable
private fun Pages(ui: Ui, on: Do, look: (String) -> Look, freeze: Float?, browse: BrowseUi, files: BrowseDo, clean: CleanUi, cleaner: CleanDo) {
    val menus = remember { MenuState() }
    // A menu belongs to the screen it was opened on.
    LaunchedEffect(ui.screen, ui.sheet, browse.sheet) { menus.open = null }
    CompositionLocalProvider(LocalMenu provides menus) {
        val browsing = ui.screen == Screen.BROWSE
        val borrows = ui.screen == Screen.HOME || ui.screen == Screen.SETTINGS
        val homeSheet = borrows && browse.sheet != null
        val viewing = browse.viewer?.takeIf { browsing || ui.screen == Screen.HOME }
        BackHandler(viewing != null || homeSheet || menus.open != null || ui.peek != null || ui.sheet != null || ui.screen !in setOf(Screen.HOME, Screen.WELCOME)) {
            if (menus.open != null) menus.open = null else if (ui.peek != null) on.peek(null) else if (ui.sheet != null) on.closeSheet() else if (homeSheet) files.sheet(null) else if (viewing != null) files.back() else if (!browsing || !files.back()) on.back()
        }
        val b = rememberBackdrop()
        Box(Modifier.fillMaxSize().background(c.bg)) {
            Box(Modifier.fillMaxSize().behindGlass(b)) {
                AnimatedContent(ui.screen, transitionSpec = { (fadeIn(tween(130)) + scaleIn(tween(220, easing = CubicBezierEasing(.2f, .8f, .2f, 1f)), .975f)) togetherWith fadeOut(tween(70)) }, label = "screen") { s ->
                    // The same object when nothing differs, so a page that hasn't changed isn't rebuilt.
                    val here = if (s == ui.screen) ui else ui.copy(screen = s)
                    when (s) {
                        Screen.WELCOME -> Welcome(on); Screen.ACCESS -> Access(on); Screen.PICK -> Pick(here, on)
                        Screen.HOME -> HomePage(here.access, browse.home, browse.root, browse.now, on, files); Screen.BROWSE -> Files(browse, files, on, browse.toast ?: here.toast)
                        Screen.SORT -> TidyPage(here, clean, on); Screen.LOOK -> LookPage(here, on)
                        Screen.INBOX -> Inbox(here, on); Screen.RULES -> Rules(here, on, look); Screen.HISTORY -> HistoryPage(here, on)
                        Screen.PREVIEW -> Preview(here, on); Screen.SORTING -> Sorting(here, on, freeze); Screen.DONE -> Done(here, on); Screen.STOPPED -> Stopped(here, on)
                        Screen.GENRES -> GenresPage(here, on); Screen.ARTISTS -> ArtistsPage(here, on); Screen.MEMES -> MemesPage(here, on)
                        Screen.SEARCH -> SearchPage(here, on, browse.clean); Screen.DUPES -> DupesPage(here, on); Screen.LARGE -> LargePage(here, on)
                        Screen.SETTINGS -> SettingsPage(here, browse, clean, on, files); Screen.AUTO -> AutoPage(here, on); Screen.TRASH -> TrashPage(here, on); Screen.SESSION -> SessionPage(here, on)
                        Screen.EDIT -> EditPage(here, on); Screen.FOLDERS -> FoldersPage(here, on); Screen.FILES -> FilesPage(here, on); Screen.MERGE -> MergePage(here, on); Screen.WHATSAPP -> WhatsAppPage(here, on); Screen.TYPES -> TypesPage(here, on); Screen.FOUND -> FoundPage(here, on); Screen.EMPTY -> EmptyPage(here, on)
                        Screen.CLEAN -> CleanPage(here, clean, on, cleaner); Screen.CLEAN_APPS -> CleanAppsPage(clean, on, cleaner); Screen.CLEAN_SETUP -> SetupPage(clean, on, cleaner)
                    }
                }
            }
            viewing?.let { ViewerScreen(it, browse.toast, files, it.path in browse.lent) }
            // Unsorted shows its own messages at the top, where they don't cover the folders, and Files places its own.
            val message = if (ui.screen == Screen.INBOX || browsing || viewing != null) null else ui.toast ?: browse.toast
            message?.let { t ->
                val low = if (ui.screen == Screen.RULES) 90.dp else 24.dp
                ToastBar(b, t, { if (ui.toast != null) on.undoToast() else files.undo() }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, low))
            }
            // Home shows the menu of a held file and Settings the side bar, so the browser's sheets appear there too.
            val menu = if (browsing || borrows) browse.sheet else null
            val up = ui.sheet != null || menu != null
            fun close() = if (ui.sheet != null) on.closeSheet() else files.sheet(null)
            AnimatedVisibility(up, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) { Box(Modifier.fillMaxSize().background(c.scrim).semantics { contentDescription = "Close" }.clickable(remember { MutableInteractionSource() }, null) { close() }) }
            // The last sheet stays drawn while it slides away.
            val last = remember { arrayOfNulls<Any>(1) }; if (up) last[0] = ui.sheet ?: menu
            AnimatedVisibility(up, Modifier.align(Alignment.BottomCenter), slideInVertically(spring(.82f, 420f)) { it }, slideOutVertically(tween(200)) { it }) {
                last[0]?.let { s ->
                    val inset = if (s is Sheet) Modifier.padding(20.dp, 26.dp, 20.dp, 18.dp) else Modifier.padding(top = 20.dp, bottom = 12.dp)
                    // A tall sheet stops short of the status bar and scrolls instead.
                    Column(Modifier.statusBarsPadding().padding(top = 28.dp).imePadding().navigationBarsPadding().padding(8.dp).fillMaxWidth().glass(b, 30.dp, under = c.scrim).clickable(remember { MutableInteractionSource() }, null) {}.verticalScroll(rememberScrollState()).then(inset)) {
                        if (s is Sheet) SheetBody(s, ui, on, look) else BrowseSheet(s as com.chimezie.tidy.browse.Sheet, browse, files, on)
                    }
                }
            }
            MenuCard(menus, b)
            val held = remember { arrayOfNulls<com.chimezie.tidy.core.FileItem>(1) }; if (ui.peek != null) held[0] = ui.peek
            AnimatedVisibility(ui.peek != null, enter = fadeIn(tween(180)) + scaleIn(spring(.8f, 500f), .94f), exit = fadeOut(tween(140))) { held[0]?.let { f -> Peek(f, ui.screen, on) } }
        }
    }
}

private val newer = setOf(Screen.HOME, Screen.BROWSE, Screen.SORT, Screen.HISTORY, Screen.SETTINGS, Screen.LOOK, Screen.CLEAN, Screen.CLEAN_APPS, Screen.CLEAN_SETUP)

@Composable private fun H(text: String) = T(text, size = 19.sp, weight = 600, lines = 2)
@Composable private fun P(text: String) = T(text, Modifier.padding(top = 4.dp, bottom = 16.dp), 15.sp, color = c.mute, lines = 4)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.SheetBody(s: Sheet, ui: Ui, on: Do, look: (String) -> Look) {
    val soft = c.ink.copy(alpha = .09f)
    when (s) {
        is Sheet.Suggest -> { H("Send ${s.word}s to ${look(s.dest).name}?".replace("ss to", "s to")); P("Matches any file named “${s.word}”."); Main("Make it a rule", onClick = on::acceptSuggestion); Plain("Not now", onClick = on::closeSheet) }
        is Sheet.File -> {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { Thumb(s.item, Modifier.semantics { contentDescription = "Look inside" }.tap { on.peek(s.item) }.size(84.dp, 102.dp), em = 17.dp); Column(Modifier.weight(1f)) { T(shownName(s.item), size = 20.sp, weight = 700, lines = 3, tight = true); T(s.sub, Modifier.padding(top = 6.dp), 15.sp) } }
            Row(Modifier.padding(top = 22.dp, bottom = 6.dp).fillMaxWidth()) { for ((ic, n, f) in listOf(Triple(Ic.OPEN, "Open", on::view), Triple(Ic.SHARE, "Share", on::share), Triple(Ic.MOVE, "Move", on::move), Triple(Ic.PEN, "Rename", on::rename))) Column(Modifier.weight(1f).tap { f() }, Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) { Box(Modifier.size(58.dp).background(soft, CircleShape), Alignment.Center) { Icon(ic, 24.dp) }; T(n, size = 15.sp, weight = 600) } }
            Plain("Move to Trash", onClick = on::trashFile)
        }
        is Sheet.Like -> {
            H("What do these files share?"); P("The rule will move new files like them.")
            if (s.endings.isNotEmpty()) Choice("Every ${s.endings} file", "Matches how the name ends") { on.likeThese(By.EXT) }
            if (s.word != null) Choice("Names with “${s.word}”", "Matches a word they all have") { on.likeThese(By.NAME) }
            Choice("Just ${if (s.files == 1) "this file" else "these ${s.files} files"}", "Moves once, with no rule") { on.likeThese(By.FILES) }
        }
        is Sheet.MergeInto -> {
            H("Which folder stays?"); P("The rest move into it. Emptied folders are removed.")
            val all = s.folders.map { Triple(it.look, "${it.place}, ${files(it.all)}", "/" + it.path) } + if (s.folders.none { "/" + it.path == s.into }) listOf(Triple(look(s.into), "Picked by you", s.into)) else emptyList()
            for ((l, sub, id) in all) { val o = id == s.into; Row3(Modifier.semantics { stateDescription = if (o) "Selected" else "Not selected" }.tap { on.mergeInto(id) }, 11.dp) { Folder(l.color, 4.dp, l.papers); Words(l.name, sub); Box(Modifier.size(26.dp).border(if (o) 8.dp else 2.dp, if (o) c.accent else c.mute, CircleShape)) } }
            Row(Modifier.height(60.dp).tap { on.mergeInto(null) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(Ic.PLUS); T("Another folder", weight = 600) }
            Gap(6.dp); Main(if (s.files == 0) "Merge" else "Merge ${files(s.files)}", onClick = on::mergeNow); Plain("Cancel", onClick = on::closeSheet)
        }
        is Sheet.Genre -> { H(s.artist ?: "No artist name"); P("What kind of music is it?"); androidx.compose.foundation.layout.FlowRow(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (g in Genres.all) Pill(g, false, soft, 18.dp, 48.dp) { on.setGenre(g) } } }
        is Sheet.Name -> {
            H(s.title); T("Name", Modifier.padding(top = 16.dp, bottom = 8.dp), 15.sp, 500)
            val focus = remember { FocusRequester() }; LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Field(s.text, on::typed, Modifier.fillMaxWidth().focusRequester(focus).background(soft, RoundedCornerShape(20.dp)).padding(18.dp, 17.dp), done = on::submitName)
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
private fun Choice(title: String, sub: String, go: () -> Unit) = Row3(Modifier.tap(onClick = go), 14.dp, inset = 0.dp) { Words(title, sub); Icon(Ic.NEXT, 18.dp, c.mute) }

@Composable
internal fun Grid(all: List<Look>, pick: (String) -> Unit, new: (() -> Unit)?) = Column(Modifier.padding(top = 24.dp, bottom = 8.dp), Arrangement.spacedBy(22.dp)) {
    val cells: List<Look?> = all + if (new != null) listOf(null) else emptyList()
    for (row in cells.chunked(3)) Row {
        for (l in row) Column(Modifier.weight(1f).tap { if (l != null) pick(l.id) else new?.invoke() }, horizontalAlignment = Alignment.CenterHorizontally) {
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
            Column(Modifier.weight(1f).semantics { stateDescription = if (on1) "Keep" else "Remove" }.tap { on.keep(i, v) }.alpha(if (on1) 1f else .62f).background(soft, RoundedCornerShape(22.dp)).then(if (on1) Modifier.border(3.dp, c.accent, RoundedCornerShape(22.dp)) else Modifier).padding(8.dp, 8.dp, 8.dp, 12.dp)) {
                Thumb(f.item, Modifier.fillMaxWidth().height(104.dp), 15.dp, if (row.size > 2) 15.dp else 19.dp)
                Column(Modifier.padding(4.dp, 10.dp, 0.dp, 0.dp)) { T(if (on1) "Keep" else "Remove", weight = 700); if (f.quality != Sizes.text(f.item.size)) T(f.quality, size = 14.sp); T(Sizes.text(f.item.size), size = 14.sp); T(where(f.item.folder), size = 14.sp, lines = 2) }
            }
        }
    }
    val kept = d.kept
    if (kept != null && Names.tidy(kept.name) != null) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(d.newName ?: kept.name, weight = 600); T(if (d.newName != null) "Takes “${Names.dropped(kept.name)}” off the name" else "Keeps the name as it is", size = 15.sp) }; Toggle(d.newName != null, "Tidy this name") { on.tidyOne(i) } }
    val all = if (n == 2) "both" else "all $n"
    Gap(10.dp); Main(if (d.keep == null) "Keep $all" else "Keep this one", onClick = on::closeSheet)
    if (d.keep != null) Plain("Keep $all instead") { on.keep(i, null) }
}
