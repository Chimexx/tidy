package com.chimezie.tidy.ui

import com.chimezie.tidy.core.Narrow
import com.chimezie.tidy.core.isWhatsApp
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Group
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Rule
import com.chimezie.tidy.core.Session
import com.chimezie.tidy.core.Trashed
import com.chimezie.tidy.core.browse.OnClash

enum class Screen { WELCOME, ACCESS, PICK, HOME, BROWSE, SORT, LOOK, INBOX, RULES, HISTORY, PREVIEW, SORTING, DONE, STOPPED, GENRES, ARTISTS, MEMES, SEARCH, DUPES, LARGE, SETTINGS, AUTO, TRASH, SESSION, EDIT, FOLDERS, FILES, MERGE, WHATSAPP, TYPES, FOUND, EMPTY, CLEAN, CLEAN_APPS, CLEAN_SETUP }
/** Somewhere outside Tidy that only the person can go through. */
enum class Place { GET_SHIZUKU, SHIZUKU, DEVELOPER, APP_SIZES }
enum class Theme { SYSTEM, LIGHT, DARK }
/** [scale] is applied on top of the phone's own text size. */
enum class TextSize(val label: String, val scale: Float) { COMPACT("Compact", .92f), STANDARD("Standard", 1f), LARGE("Large", 1.12f) }
enum class When(val short: String) { ARRIVE("On arrival"), NIGHT("Nightly"), OFF("Off") }
enum class Switch { WHATSAPP, ONLINE, TIDY, SUMMARY, HAPTICS }

/** A folder as drawn: a colour and what pokes out of it. */
@Immutable data class Look(val name: String, val color: Color, val papers: List<Paper>, val icon: Ic? = null, val id: String = name, val path: String = "")
/** A folder already on the phone. [files] are directly in it, [all] counts the folders inside too. */
@Immutable data class SpotUi(val look: Look, val path: String, val files: Int, val all: Int) {
    val place get() = com.chimezie.tidy.core.trail(path.substringBeforeLast('/', "").let { if (it == "storage") "" else it })
}
/** What decides which files a rule or a move takes. */
enum class By(val label: String) { ALL("All"), KIND("Type"), EXT("Ending"), NAME("Name"), FILES("Pick") }
/** A move or a rule being put together. [once] moves files now, and [keep] saves it as a rule as well. */
@Immutable data class DraftUi(
    val index: Int? = null, val once: Boolean = false, val by: By = By.KIND, val kinds: Set<Kind> = emptySet(), val exts: Set<String> = emptySet(), val word: String = "",
    val fixed: String? = null, val from: Look? = null, val to: Look? = null, val toGenre: Boolean = false, val keep: Boolean = false, val deep: Boolean = false, val inside: Int = 0,
    val endings: List<Pair<String, Int>> = emptyList(), val files: List<FileItem> = emptyList(), val matches: List<FileItem>? = null,
) {
    val narrowed get() = fixed != null || when (by) { By.ALL -> from != null; By.KIND -> kinds.isNotEmpty(); By.EXT -> exts.isNotEmpty(); By.NAME -> word.isNotBlank(); By.FILES -> files.isNotEmpty() }
    val ready get() = narrowed && (to != null || toGenre) && (!once || (from != null || by == By.FILES) && !matches.isNullOrEmpty())
}
/** Every file with one ending, wherever it is. */
@Immutable data class TypeUi(val ext: String, val kind: Kind, val files: Int, val bytes: Long, val folders: Int)
/** A folder holding nothing, with how many empty folders are inside it. */
@Immutable data class EmptyUi(val path: String, val look: Look, val inside: Int)
@Immutable data class Picker(val title: String, val from: Boolean, val any: Boolean, val back: Screen, val base: String = "Documents")
@Immutable data class ChatUi(val kind: Kind, val on: Boolean, val to: Look)
@Immutable data class SourceUi(val id: String, val look: Look, val count: Int, val sub: String, val picked: Boolean = true, val auto: Boolean = false, val where: String = "")
/** [from] and [to] are the folders' whole paths. [home] is false while nobody has said where these go, and [new] is true when that folder isn't there yet. */
@Immutable data class GroupUi(val look: Look, val files: List<FileItem>, val on: Boolean = true, val open: Boolean = false, val sub: String = "${files.size} ${if (files.size == 1) "file" else "files"}", val count: Int = files.size, val from: String = "", val to: String = "", val home: Boolean = true, val new: Boolean = false)
@Immutable data class SortUi(val look: Look, val title: String, val total: Int, val moved: Int, val into: List<GroupUi>, val copied: Boolean, val full: Boolean = false, val auto: Boolean = false, val canKeep: Boolean = true, val offer: String? = null, val offered: Boolean = false, val failed: Int = 0)
@Immutable data class ArtistUi(val name: String?, val songs: Int, val genre: String?, val color: Color)
@Immutable data class MemeUi(val item: FileItem, val on: Boolean, val paper: Paper)
@Immutable data class DupeUi(val group: Group, val keep: Int?, val tidy: Boolean) {
    val kept get() = keep?.let { group.versions[it].item }
    val gone get() = if (keep == null) emptyList() else group.versions.filterIndexed { i, v -> i != keep && !isWhatsApp(v.item.path) }.map { it.item }
}

sealed interface Sheet {
    data class Suggest(val word: String, val dest: String) : Sheet
    data class Like(val files: Int, val endings: String, val word: String?) : Sheet
    data class MergeInto(val folders: List<SpotUi>, val into: String, val files: Int) : Sheet
    data class File(val item: FileItem, val sub: String) : Sheet
    data class Genre(val artist: String?) : Sheet
    data class Name(val title: String, val button: String, val text: String) : Sheet
    data class Clash(val names: List<Pair<String, String>>, val dest: String) : Sheet
    data class Compare(val index: Int) : Sheet
    data class Confirm(val title: String, val body: String, val button: String) : Sheet
}

@Immutable data class Toast(val text: String, val undo: Boolean, val id: Long)

@Immutable
data class Ui(
    val screen: Screen = Screen.HOME,
    val theme: Theme = Theme.SYSTEM,
    val access: Boolean = true,
    val sheet: Sheet? = null,
    val toast: Toast? = null,
    /** A line shown while something is being looked at, in place of a count. */
    val busy: Boolean = false,
    val sources: List<SourceUi> = emptyList(),
    val opening: String? = null,
    val songs: Int? = null, val memeSummary: String = "",
    val dupes: List<DupeUi>? = null, val large: List<FileItem>? = null,
    val preview: SourceUi? = null, val copies: Boolean = false, val groups: List<GroupUi> = emptyList(),
    val sort: SortUi? = null,
    val inbox: List<FileItem> = emptyList(), val bins: List<Look> = emptyList(), val filed: Int = 0, val alike: Boolean = false, val single: Boolean = false,
    /** Folders worth offering first, and ready-made ones that aren't on the phone yet. */
    val near: List<Look> = emptyList(), val fresh: List<Look> = emptyList(),
    val edit: DraftUi? = null, val picker: Picker? = null, val spots: List<SpotUi>? = null, val marked: Set<String> = emptySet(), 
    /** What's directly inside each folder that has been opened in the tree. */
    val opened: Map<String, List<FileItem>> = emptyMap(), val start: String? = null,
    val types: List<TypeUi>? = null, val typed: Set<String> = emptySet(), val found: List<FileItem>? = null, val filedIn: Set<String> = emptySet(), val empties: List<EmptyUi>? = null, val spared: Set<String> = emptySet(),
    val peek: FileItem? = null, val chats: List<ChatUi> = emptyList(),
    val rules: List<Rule> = emptyList(),
    val sessions: List<Session> = emptyList(), val session: Session? = null,
    val genres: List<GroupUi> = emptyList(), val genreNote: String = "", val artists: List<ArtistUi> = emptyList(),
    val memes: List<MemeUi> = emptyList(), val maybe: List<MemeUi> = emptyList(), val maybeTab: Boolean = false,
    val query: String = "", /** Emptying Trash, when it takes a while. */
    val emptying: com.chimezie.tidy.browse.Moving? = null,
    val narrow: Narrow = Narrow(), val hits: List<FileItem> = emptyList(),
    /** Rises when the query is filled in by something other than typing. */
    val asked: Int = 0, val searches: List<String> = emptyList(), val finding: Boolean = false,
    val tidyAll: Boolean = true,
    val picked: Set<String> = emptySet(),
    val folders: List<Look> = emptyList(),
    val whenAuto: When = When.ARRIVE, val switches: Set<Switch> = emptySet(),
    val trash: List<Trashed> = emptyList(),
    val setup: Boolean = false, val root: String = "",
    val accent: String = "Ocean", val header: String = "NONE", val folderStyle: IconStyle = IconStyle.GLASS, val fileStyle: IconStyle = IconStyle.GLASS, val darkGrey: Boolean = false, val textSize: TextSize = TextSize.STANDARD,
    val untidy: Int? = null, val showHidden: Boolean = false, val reopen: Boolean = false, val onClash: OnClash = OnClash.KEEP_BOTH,
    val now: Long = 0L,
)

/** Everything a tap can do. Each has an empty default so screens can be drawn without the app behind them. */
interface Do {
    fun go(s: Screen) {}
    fun back() {}
    fun access() {}
    fun closeSheet() {}
    fun undoToast() {}
    fun openSource(id: String) {}
    fun toggleGroup(name: String) {}
    fun expand(name: String) {}
    fun retarget(id: String) {}
    fun sort() {}
    fun clash(keepBoth: Boolean) {}
    fun stop() {}
    fun resume() {}
    fun undoSort() {}
    fun keepSorted() {}
    fun file(bin: Int) {}
    fun skip() {}
    fun inboxView() {}
    fun tick(files: List<FileItem>, on: Boolean) {}
    fun moveTicked() {}
    fun deleteTicked() {}
    fun deleteTop() {}
    fun peekDelete() {}
    fun undoInbox() {}
    fun acceptSuggestion() {}
    fun editRule(i: Int?) {}
    fun moveFiles() {}
    fun moveFrom(id: String) {}
    fun ruleBy(b: By) {}
    fun ruleKind(k: Kind) {}
    fun ruleExt(x: String?) {}
    fun ruleWord(w: String) {}
    fun ruleFrom() {}
    fun ruleTo() {}
    fun ruleKeep() {}
    fun ruleDeep() {}
    fun useFiles() {}
    fun open(path: String) {}
    fun tickFolder(path: String, on: Boolean) {}
    fun pickType(ext: String) {}
    fun showTypes() {}
    fun moveFound() {}
    fun deleteFound() {}
    fun saveOffer() {}
    fun spare(path: String?) {}
    fun clearEmpties() {}
    fun exportRules() {}
    fun importRules() {}
    fun likeThese(b: By) {}
    fun chooseSource(id: String?) {}
    fun mark(id: String) {}
    fun merge() {}
    fun mergeInto(id: String?) {}
    fun mergeNow() {}
    fun chat(k: Kind) {}
    fun chatFolder(k: Kind) {}
    fun peek(f: FileItem?) {}
    fun peekMove() {}
    fun peekOpen() {}
    fun alike() {}
    fun saveRule() {}
    fun deleteRule() {}
    fun raiseRule() {}
    fun toggleRule(i: Int) {}
    fun openSession(s: Session) {}
    fun undoSession(s: Session) {}
    fun undoEntry(i: Int) {}
    fun pickGenreFolder(genre: String) {}
    fun chooseArtist(a: ArtistUi) {}
    fun setGenre(genre: String) {}
    fun memeTab(maybe: Boolean) {}
    fun toggleMeme(m: MemeUi) {}
    fun search(q: String) {}
    fun narrow(n: Narrow) {}
    /** Fills in the search box, from a recent search or from speech. */
    fun searchFor(q: String) {}
    /** Remembers what was searched for. */
    fun keepSearch() {}
    fun forgetSearch(q: String) {}
    fun forgetSearches() {}
    fun speak() {}
    fun openFile(f: FileItem) {}
    fun view() {}
    fun share() {}
    fun move() {}
    fun rename() {}
    fun trashFile() {}
    fun chooseFolder(name: String) {}
    fun newFolder() {}
    fun makeFolder(name: String) {}
    fun typed(s: String) {}
    fun submitName() {}
    fun toggleDupe(i: Int) {}
    fun compare(i: Int) {}
    fun keep(i: Int, version: Int?) {}
    fun tidyAll() {}
    fun tidyOne(i: Int) {}
    fun acceptDupes() {}
    fun togglePick(f: FileItem) {}
    fun removeLarge() {}
    fun confirm() {}
    /** Asks first, and does [yes] only if the answer is yes. */
    fun sure(s: Sheet.Confirm, yes: () -> Unit) {}
    fun place(p: Place) {}
    fun theme(t: Theme) {}
    fun accent(name: String) {}
    fun header(name: String) {}
    fun folderStyle(s: IconStyle) {}
    fun fileStyle(s: IconStyle) {}
    fun darkGrey(on: Boolean) {}
    fun textSize(s: TextSize) {}
    fun showHiddenByDefault() {}
    fun reopenTabs() {}
    fun clashDefault() {}
    fun tidyNames() {}
    /** Runs the rules on one folder. */
    fun sortFolder(path: String) {}
    fun switch(s: Switch) {}
    fun auto(w: When) {}
    fun autoSource(id: String) {}
    fun pickSource(id: String) {}
    fun addSource() {}
    fun pickDone() {}
    fun restore(t: Trashed) {}
    fun emptyTrash() {}
    fun stopEmptying() {}
}
