package com.chimezie.tidy.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.chimezie.tidy.core.FileItem
import com.chimezie.tidy.core.Group
import com.chimezie.tidy.core.Kind
import com.chimezie.tidy.core.Rule
import com.chimezie.tidy.core.Session
import com.chimezie.tidy.core.Trashed

enum class Screen { WELCOME, ACCESS, PICK, HOME, INBOX, RULES, HISTORY, PREVIEW, SORTING, DONE, STOPPED, GENRES, ARTISTS, MEMES, SEARCH, DUPES, LARGE, SETTINGS, AUTO, TRASH, SESSION }
enum class Theme { SYSTEM, LIGHT, DARK }
enum class When(val short: String) { ARRIVE("On arrival"), NIGHT("Nightly"), OFF("Off") }
enum class Switch { WHATSAPP, ONLINE, TIDY, SUMMARY, HAPTICS }

/** A folder as drawn: a colour and what pokes out of it. */
@Immutable data class Look(val name: String, val color: Color, val papers: List<Paper>, val icon: Ic? = null)
@Immutable data class SourceUi(val id: String, val look: Look, val count: Int, val sub: String, val picked: Boolean = true, val auto: Boolean = false)
@Immutable data class GroupUi(val look: Look, val files: List<FileItem>, val on: Boolean = true, val open: Boolean = false, val sub: String = "${files.size} ${if (files.size == 1) "file" else "files"}", val count: Int = files.size)
@Immutable data class SortUi(val look: Look, val title: String, val total: Int, val moved: Int, val into: List<GroupUi>, val copied: Boolean, val full: Boolean = false, val auto: Boolean = false, val canKeep: Boolean = true, val failed: Int = 0)
@Immutable data class ArtistUi(val name: String?, val songs: Int, val genre: String?, val color: Color)
@Immutable data class MemeUi(val item: FileItem, val on: Boolean, val paper: Paper)
@Immutable data class DupeUi(val group: Group, val keep: Int?, val tidy: Boolean) {
    val kept get() = keep?.let { group.versions[it].item }
    val gone get() = if (keep == null) emptyList() else group.versions.filterIndexed { i, _ -> i != keep }.map { it.item }
}

sealed interface Sheet {
    data class Suggest(val word: String, val dest: String) : Sheet
    data class EditRule(val index: Int?, val kind: Kind?, val source: String?, val dest: String, val fixed: String?, val matches: Int?) : Sheet
    data class File(val item: FileItem, val sub: String) : Sheet
    data class Folders(val title: String) : Sheet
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
    val inbox: List<FileItem> = emptyList(), val bins: List<Look> = emptyList(), val filed: Int = 0,
    val rules: List<Rule> = emptyList(),
    val sessions: List<Session> = emptyList(), val session: Session? = null,
    val genres: List<GroupUi> = emptyList(), val genreNote: String = "", val artists: List<ArtistUi> = emptyList(),
    val memes: List<MemeUi> = emptyList(), val maybe: List<MemeUi> = emptyList(), val maybeTab: Boolean = false,
    val query: String = "", val filter: Kind? = null, val hits: List<FileItem> = emptyList(),
    val tidyAll: Boolean = true,
    val picked: Set<String> = emptySet(),
    val folders: List<Look> = emptyList(),
    val whenAuto: When = When.ARRIVE, val switches: Set<Switch> = emptySet(),
    val trash: List<Trashed> = emptyList(),
    val setup: Boolean = false,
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
    fun sort() {}
    fun clash(keepBoth: Boolean) {}
    fun stop() {}
    fun resume() {}
    fun undoSort() {}
    fun keepSorted() {}
    fun file(bin: Int) {}
    fun skip() {}
    fun undoInbox() {}
    fun acceptSuggestion() {}
    fun editRule(i: Int?) {}
    fun ruleKind(k: Kind) {}
    fun ruleSource(id: String?) {}
    fun ruleDest(name: String?) {}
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
    fun filter(k: Kind?) {}
    fun openFile(f: FileItem) {}
    fun view() {}
    fun share() {}
    fun move() {}
    fun rename() {}
    fun trashFile() {}
    fun chooseFolder(name: String) {}
    fun newFolder() {}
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
    fun theme(t: Theme) {}
    fun switch(s: Switch) {}
    fun auto(w: When) {}
    fun autoSource(id: String) {}
    fun pickSource(id: String) {}
    fun addSource() {}
    fun pickDone() {}
    fun restore(t: Trashed) {}
    fun emptyTrash() {}
}
