package com.chimezie.tidy

import com.chimezie.tidy.clean.*
import com.chimezie.tidy.core.Sort
import com.chimezie.tidy.core.Narrow
import com.chimezie.tidy.core.Age
import com.chimezie.tidy.core.view.TextDoc
import com.chimezie.tidy.core.view.Table
import com.chimezie.tidy.core.archive.Packing
import com.chimezie.tidy.core.archive.Packed
import com.chimezie.tidy.browse.Viewer
import androidx.compose.ui.graphics.Color
import com.chimezie.tidy.browse.*
import com.chimezie.tidy.browse.Sheet as Menu
import com.chimezie.tidy.core.browse.*
import com.chimezie.tidy.core.browse.Entry as Listed
import com.chimezie.tidy.browse.Place as Spot
import com.chimezie.tidy.core.*
import com.chimezie.tidy.data.*
import com.chimezie.tidy.ui.*
import java.io.File

/** The design's own sample content, so a screen can be laid beside the drawing it came from. */
object Sample {
    private const val DAY = 86_400_000L
    val now: Long = java.time.LocalDateTime.of(2026, 12, 26, 8, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun f(path: String, mb: Double = 1.2) = FileItem("/s/$path", (mb * 1_000_000).toLong(), now - 200 * DAY)
    private fun many(dir: String, n: Int, vararg names: String) = names.map { f("$dir/$it") } + List((n - names.size).coerceAtLeast(0)) { f("$dir/x$it.${names[0].substringAfterLast('.')}") }

    fun look(n: String): Look = plain(n).let { l -> if (l.path.isEmpty()) l.copy(path = builtInDests.firstOrNull { it.look.name == n }?.path ?: "") else l }
    private fun plain(n: String): Look = if (n.startsWith("/")) folderLook(n) else genreLooks.firstOrNull { it.name == n } ?: builtInDests.firstOrNull { it.look.name == n }?.look ?: builtInSources.firstOrNull { it.look.name == n }?.look ?: customDest(n).look

    private fun src(id: String, n: Int, on: Boolean = true, auto: Boolean = false, sub: String = "$n to sort") = SourceUi(id, builtInSources.first { it.id == id }.look, n, sub, on, auto)
    val sources = listOf(src("downloads", 148, auto = true), src("screenshots", 63, auto = true), src("whatsapp", 37, false), src("documents", 13), src("camera", 2140, false, sub = "2,140 files"), src("bluetooth", 4, false, sub = "4 files"))

    val groups = listOf(
        GroupUi(look("PDFs"), many("Download", 42, "Tenancy agreement signed.pdf", "Bank statement Nov.pdf", "Boarding pass LOS-ABV.pdf").take(3), open = true, count = 42, sub = "42 files", from = "Downloads", to = "Documents › PDFs"),
        GroupUi(look("Images"), many("Download", 57, "a.jpg"), from = "Downloads", to = "Pictures › Images"), GroupUi(look("Videos"), many("Download", 11, "a.mp4"), from = "VidMate › Video", to = "Movies › Videos"), GroupUi(look("Music"), many("Download", 16, "a.mp3"), from = "Downloads and 3 other folders", to = "Music"), GroupUi(look("Apps"), many("Download", 22, "a.apk"), from = "Downloads", to = "Downloads › Apps", new = true),
    )
    fun sort(moved: Int, title: String = "Downloads is sorted") = SortUi(sources[0].look, title, 148, moved, groups.zip(if (moved == 148) listOf(42, 57, 11, 16, 22) else listOf(26, 35, 7, 10, 14)) { g, n -> g.copy(count = n, open = true) }, false)

    private fun v(p: String, q: String, mb: Double) = Version(f(p, mb), q)
    val dupes = listOf(
        Group(listOf(v("Camera/IMG_20261219_184402.jpg", "4080×3060", 3.4), v("WhatsApp/IMG-20261220-WA0009.jpg", "1600×1200", .2), v("Downloads/IMG_20261219_184402 (1).jpg", "2040×1530", .9)), 0, Why.CAMERA, false),
        Group(listOf(v("Images/cover art - Copy.png", "3000×3000", 5.1), v("Downloads/cover art.png", "640×640", .3)), 0, Why.LARGEST, false),
        Group(listOf(v("Music/Kola Vibez - Midnight (1).mp3", "320 kbps", 9.2), v("Downloads/Kola Vibez - Midnight.mp3", "128 kbps", 3.7)), 0, Why.SOUND, false),
        Group(listOf(v("Videos/birthday speech.mov", "186 MB", 186.0), v("Downloads/birthday speech (1).mov", "186 MB", 186.0)), 0, Why.OLDEST, true),
        Group(listOf(v("Videos/kitchen tour (1).mp4", "121 MB", 121.0), v("Downloads/kitchen tour.mp4", "121 MB", 121.0)), 0, Why.SORTED, true),
        Group(listOf(v("PDFs/Tenancy agreement signed (2).pdf", "4 MB", 4.0), v("Downloads/Tenancy agreement signed.pdf", "4 MB", 4.0), v("WhatsApp/Tenancy agreement signed (1).pdf", "4 MB", 4.0)), 0, Why.SORTED, true),
        Group(listOf(v("Camera/IMG_20261102_170311.jpg", "Original", 3.9), v("Camera/IMG_20261102_170311~2.jpg", "Edited", 4.2)), null, Why.EDITED, false),
    ).map { DupeUi(it, it.keep, true) }

    val rules = RuleEngine.starter
    private fun songs(n: String, k: Int) = GroupUi(look(n), many("Music", k, "a.mp3"), sub = "$k songs", from = "Music and 2 other folders", to = if (n == "Hip-hop" || n == "R&B") "Music › Hip-hop &RnB" else "Music › $n", home = n != "Pop" && n != "Fuji")
    private fun act(from: String, to: String, n: String) = Entry(Act.MOVE, "/s/$from/$n", "/s/$to/$n")
    private val entries = listOf(act("Downloads", "PDFs", "Tenancy agreement signed.pdf"), act("Downloads", "PDFs", "Bank statement Nov.pdf"), act("Downloads", "Images", "IMG_20261219_184402.jpg"), act("Downloads", "Images", "wallpaper-dunes.png"), act("Downloads", "Videos", "screen-recording-1217.mp4"), act("Downloads", "Videos", "birthday speech.mov"), act("Downloads", "Music", "mixdown v2.wav"))
    private fun ses(ago: Double, t: String, s: String, n: Int) = Session(now - (ago * DAY).toLong(), t, s, false, List(n) { entries[it % entries.size] })
    val sessions = listOf(ses(.05, "Downloads sorted", "Downloads", 96), ses(1.0, "3 new files moved", "PDFs", 3), ses(2.0, "Screenshots sorted", "Screenshots", 41), ses(4.0, "WhatsApp copied", "WhatsApp", 18), ses(8.0, "Documents sorted", "Documents", 27))

    private fun meme(i: Int, on: Boolean) = MemeUi(f("WhatsApp/m$i.jpg"), on, Paper.entries[Paper.MEME1.ordinal + (i * 5) % 6])
    private fun gone(n: String, days: Int) = Trashed(File("/s/.TidyTrash/$n"), "/s/Download/$n", now - (30 - days) * DAY)

    private fun spot(p: String, n: Int, all: Int = n) = SpotUi(folderLook(p), p, n, all)
    private val spots = listOf(spot("DCIM", 0, 2140), spot("DCIM/Camera", 2140), spot("Documents", 13, 61), spot("Documents/School", 24), spot("Documents/School work", 9), spot("Documents/Work", 15), spot("Download", 148, 190), spot("Download/Telegram", 42), spot("Music", 384), spot("Pictures", 0), spot("Pictures/Edits", 0), spot("VidMate", 0, 12), spot("VidMate/Audio", 9), spot("VidMate/Video", 3))
    private val vids = listOf("Lagos street food.mp4", "Highlife live set.mkv", "Wedding dance.mp4").map { f("VidMate/Video/$it", 48.0) }
    val base = Ui(
        root = "/s", empties = listOf(EmptyUi("Pictures/Edits", folderLook("Pictures/Edits"), 0), EmptyUi("Old app", folderLook("Old app"), 3), EmptyUi("Documents/Untitled", folderLook("Documents/Untitled"), 0)),
        theme = Theme.LIGHT, sources = sources, songs = 384, memeSummary = "96 pictures, 116 to check", dupes = dupes,
        large = listOf("Wedding full cut.mp4" to 1100.0, "screen-recording-1103.mp4" to 740.0, "Course module 6.mp4" to 520.0, "old phone backup.zip" to 410.0, "drone clip 02.mov" to 330.0, "live set raw.wav" to 240.0, "game-installer.apk" to 200.0, "Atlas scans.pdf" to 160.0, "panorama stitch.tif" to 100.0).map { f("Download/${it.first}", it.second) },
        preview = sources[0], groups = groups, sort = sort(92), rules = rules, sessions = sessions, session = sessions[0],
        inbox = listOf(f("Download/Invoice_0412.pdf"), f("Download/Invoice_0398.pdf"), f("WhatsApp/IMG-20261224-WA0017.jpg", 3.4), f("Download/recording 12.m4a"), f("Documents/scan 3.pdf")), bins = listOf("PDFs", "Receipts", "Work").map(::look),
        genres = listOf(songs("Pop", 106), songs("Hip-hop", 71).copy(open = true, files = many("Music", 2, "Drake - Hotline.mp3"), count = 2, sub = "2 songs"), songs("Afrobeats", 96), songs("Gospel", 58), songs("R&B", 41), songs("Amapiano", 23), songs("Highlife", 19), songs("Reggae", 15), songs("Fuji", 0).copy(files = emptyList()), songs("Highlife", 0).copy(look = look("Highlife").copy(id = "h2"), files = emptyList(), count = 0)),
        artists = listOf(ArtistUi("Kola Vibez", 12, "Afrobeats", look("Afrobeats").color), ArtistUi("Sister Adaeze", 9, "Gospel", look("Gospel").color), ArtistUi("DJ Mellow K", 8, null, Color.Gray), ArtistUi("Tobi North", 5, null, Color.Gray), ArtistUi(null, 3, null, Color.Gray)),
        memes = List(96) { meme(it, it != 4) }, maybe = List(116) { meme(it, it == 0 || it == 5) }, picked = setOf("/s/Download/Wedding full cut.mp4", "/s/Download/old phone backup.zip"),
        query = "dec", hits = listOf(f("Music/sermon 14 Dec.mp3", 8.6), f("Receipts/Transfer receipt 12 Dec.png"), f("Receipts/Fuel 09 Dec.jpg", 8.6), f("Work/Meeting notes 11 Dec.docx", 3.4)),
        folders = builtInDests.map { it.look }, switches = Switch.entries.toSet(), trash = listOf(gone("old invoice draft.docx", 29), gone("blurry_0092.jpg", 24), gone("installer-old.apk", 12), gone("voice test.m4a", 3)), setup = true, now = now, spots = spots, near = listOf("/Documents/School", "Music", "Afrobeats", "Work", "Images").map(::look), fresh = listOf("PDFs", "Receipts", "Apps").map(::look),
        chats = listOf(ChatUi(Kind.IMAGE, true, look("/Pictures/WhatsApp copies")), ChatUi(Kind.VIDEO, false, look("/Movies/WhatsApp copies")), ChatUi(Kind.DOC, true, look("/Documents/WhatsApp copies")), ChatUi(Kind.MUSIC, false, look("/Music/WhatsApp copies"))),
    )
    private val endings = listOf("pdf" to 42, "jpg" to 31, "docx" to 12, "mp3" to 9, "apk" to 6, "zip" to 3, "xyz" to 1)
    private val pdfs = listOf("Tenancy agreement signed.pdf", "Bank statement Nov.pdf", "Boarding pass LOS-ABV.pdf").map { f("Download/$it") } + List(39) { f("Download/doc $it.pdf") }
    private val move = DraftUi(once = true, by = By.ALL, from = look("Downloads"), to = look("/Documents/School"), endings = endings, matches = pdfs, inside = 18)
    private val rule = DraftUi(by = By.KIND, kinds = setOf(Kind.PDF), from = look("Downloads"), to = look("Work"), endings = endings, matches = pdfs)

    private val apps = listOf("Instagram" to 1_240, "TikTok" to 1_090, "YouTube" to 684, "Chrome" to 412, "Google Play services" to 268, "Facebook" to 214, "Spotify" to 176, "WhatsApp" to 92, "Maps" to 41).map { (n, mb) -> AppCache("sample.$n", n, mb * 1_000_000L) }
    val cleaned = CleanUi(Link.READY, Stage.RESULTS, Room(128_000_000_000, 35_000_000_000), apps)
    val cleaning: Map<String, CleanUi> = mapOf(
        "cleansetup" to CleanUi(Link.MISSING), "cleanpair" to CleanUi(Link.STOPPED), "cleanallow" to CleanUi(Link.ASKING), "cleanscan" to cleaned.copy(stage = Stage.SCANNING, part = .46f, found = 2_600_000_000), "cleanfound" to cleaned,
        "cleanstopped" to cleaned.copy(link = Link.STOPPED), "cleannothing" to cleaned.copy(apps = emptyList()), "cleanblind" to cleaned.copy(stage = Stage.IDLE, apps = null, failed = true), "cleangoing" to cleaned.copy(stage = Stage.CLEARING), "cleansome" to cleaned.copy(kept = setOf("sample.Spotify", "sample.WhatsApp")), "cleantaps" to cleaned.copy(stage = Stage.CLEARING, kept = setOf("sample.Spotify"), at = 3, of = 8),
        "cleandone" to cleaned.copy(stage = Stage.DONE, apps = emptyList(), freed = 4_217_000_000, was = cleaned.room, room = Room(128_000_000_000, 39_200_000_000)),
    )
    /** The list with some left out. */
    val cleanPick = cleaned.copy(kept = setOf("sample.Spotify", "sample.WhatsApp"))
    val screens: Map<String, Ui> get() = sorting + cleaning.keys.associateWith { base.copy(screen = Screen.CLEAN) } + mapOf("cleanpick" to base.copy(screen = Screen.CLEAN_APPS), "cleanapps" to base.copy(screen = Screen.CLEAN_APPS), "cleanready" to base.copy(screen = Screen.CLEAN_SETUP)) + browsing.keys.associateWith { base.copy(screen = Screen.BROWSE) }

    private val sorting: Map<String, Ui> by lazy { mapOf(
        "home" to base, "tidy" to base.copy(screen = Screen.SORT, untidy = 41), "look" to base.copy(screen = Screen.LOOK), "preview" to base.copy(screen = Screen.PREVIEW), "sorting" to base.copy(screen = Screen.SORTING), "done" to base.copy(screen = Screen.DONE, sort = sort(148)), "songsdone" to base.copy(screen = Screen.DONE, sort = SortUi(look("Music"), "Songs are sorted", 347, 347, listOf("Amapiano", "Afrobeats", "Highlife", "Hip-hop", "Amapiano").map { songs(it, 40).copy(open = true) }, false)), "stopped" to base.copy(screen = Screen.STOPPED), "nospace" to base.copy(screen = Screen.STOPPED, sort = SortUi(sources[2].look, "WhatsApp is copied", 37, 23, groups, true, full = true)),
        "inbox" to base.copy(screen = Screen.INBOX, picked = emptySet()), "inboxticked" to base.copy(screen = Screen.INBOX, picked = base.inbox.take(2).map { it.path }.toSet()), "inboxcard" to base.copy(screen = Screen.INBOX, single = true), "filed" to base.copy(screen = Screen.INBOX, inbox = emptyList(), filed = 5), "rules" to base.copy(screen = Screen.RULES), "history" to base.copy(screen = Screen.HISTORY), "session" to base.copy(screen = Screen.SESSION),
        "genres" to base.copy(screen = Screen.GENRES), "artists" to base.copy(screen = Screen.ARTISTS), "memes" to base.copy(screen = Screen.MEMES), "maybe" to base.copy(screen = Screen.MEMES, maybeTab = true),
        "search" to base.copy(screen = Screen.SEARCH), "searchstart" to base.copy(screen = Screen.SEARCH, query = "", hits = emptyList(), searches = listOf("movie", "resum", "micro", "invoice", "2026", "apk")), "searchfilters" to base.copy(screen = Screen.SEARCH, query = "", narrow = Narrow(Age.WEEK, Sort.VIDEO, "mkv"), searches = listOf("movie")), "searchused" to base.copy(screen = Screen.SEARCH, narrow = Narrow(sort = Sort.DOCUMENT, inside = true)), "searchnone" to base.copy(screen = Screen.SEARCH, query = "zebra", hits = emptyList()), "dupes" to base.copy(screen = Screen.DUPES), "large" to base.copy(screen = Screen.LARGE), "settings" to base.copy(screen = Screen.SETTINGS), "auto" to base.copy(screen = Screen.AUTO), "trash" to base.copy(screen = Screen.TRASH),
        "welcome" to base.copy(screen = Screen.WELCOME), "access" to base.copy(screen = Screen.ACCESS), "pick" to base.copy(screen = Screen.PICK), "noaccess" to base.copy(screen = Screen.SORT, access = false), "clear" to base.copy(screen = Screen.SORT, inbox = emptyList(), sources = sources.map { it.copy(count = 0, sub = "All sorted", picked = it.id != "whatsapp") }),
        "homevideo" to base.copy(screen = Screen.SORT, sources = listOf(SourceUi("x:VidMate/Video", folderLook("VidMate/Video").copy(icon = Ic.FOLDER, id = "x:VidMate/Video"), 2, "2 to sort", where = "VidMate")) + sources.drop(1).map { it.copy(count = 0) }),
        "homemixed" to base.copy(screen = Screen.SORT, sources = sources.map { it.copy(count = if (it.id == "downloads") 5 else 0, picked = it.id != "whatsapp") }), "homelooking" to base.copy(screen = Screen.SORT, busy = true, inbox = emptyList(), sources = sources.map { it.copy(count = 0, sub = "Looking…", picked = true) }),
        "toast" to base.copy(screen = Screen.SORT, toast = Toast("8 copies removed", true, 1)),
        "suggest" to base.copy(screen = Screen.INBOX, sheet = Sheet.Suggest("invoice", "Receipts")), "newrule" to base.copy(screen = Screen.EDIT, edit = rule), "editrule" to base.copy(screen = Screen.EDIT, edit = rule.copy(index = 1, to = look("PDFs"))),
        "ruleending" to base.copy(screen = Screen.EDIT, edit = rule.copy(by = By.EXT, exts = setOf("docx", "xyz"), matches = pdfs.take(2))), "rulename" to base.copy(screen = Screen.EDIT, edit = rule.copy(by = By.NAME, word = "", matches = emptyList())), "rulesongs" to base.copy(screen = Screen.EDIT, edit = rule.copy(index = 3, fixed = "Songs, by the artist’s genre", toGenre = true, to = null)),
        "movefiles" to base.copy(screen = Screen.EDIT, edit = move), "movestart" to base.copy(screen = Screen.EDIT, edit = DraftUi(once = true, by = By.ALL)),
        "folders" to base.copy(screen = Screen.FOLDERS, picker = Picker("Move them to", false, false, Screen.EDIT)), "from" to base.copy(screen = Screen.FOLDERS, picker = Picker("Look in", true, true, Screen.EDIT)),
        "pickfiles" to base.copy(screen = Screen.FILES, start = "VidMate/Video", opened = mapOf("VidMate" to emptyList(), "VidMate/Video" to vids), picked = setOf(vids[0].path)), "tree" to base.copy(screen = Screen.FOLDERS, picker = Picker("Move 3 files to", false, false, Screen.EDIT), start = "VidMate/Video", opened = mapOf("VidMate" to emptyList(), "VidMate/Video" to vids)),
        "types" to base.copy(screen = Screen.TYPES, typed = setOf("mp4", "mkv"), types = listOf(TypeUi("mp4", Kind.VIDEO, 44, 2_100_000_000, 6), TypeUi("mkv", Kind.VIDEO, 8, 5_400_000_000, 2), TypeUi("pdf", Kind.PDF, 61, 240_000_000, 9), TypeUi("apk", Kind.APP, 18, 900_000_000, 2), TypeUi("docx", Kind.DOC, 12, 9_000_000, 3))),
        "found" to base.copy(screen = Screen.FOUND, typed = setOf("mp4", "mkv"), found = vids + f("Download/clip.mp4", 9.0) + f("Movies/Videos/old.mp4", 80.0), filedIn = setOf("/s/Movies/Videos"), picked = (vids.map { it.path } + "/s/Download/clip.mp4").toSet()),
        "empty" to base.copy(screen = Screen.EMPTY, spared = setOf("Pictures/Edits")), "offer" to base.copy(screen = Screen.DONE, sort = SortUi(look("Videos"), "They’re in Videos", 56, 56, listOf(GroupUi(look("Videos"), emptyList(), count = 56, open = true, to = "Movies › Videos")), false, canKeep = false, offer = ".mkv, .mp4 files to Videos", offered = true)),
        "like" to base.copy(screen = Screen.EDIT, edit = rule, sheet = Sheet.Like(3, ".pdf", "invoice")),
        "merge" to base.copy(screen = Screen.MERGE, marked = setOf("/Documents/School", "/Documents/School work")), "mergeinto" to base.copy(screen = Screen.MERGE, marked = setOf("/Documents/School", "/Documents/School work"), sheet = Sheet.MergeInto(spots.subList(3, 5), "/Documents/School", 9)),
        "whatsapp" to base.copy(screen = Screen.WHATSAPP), "whatsappoff" to base.copy(screen = Screen.WHATSAPP, chats = base.chats.map { it.copy(on = false) }),
        "peekpicture" to base.copy(screen = Screen.INBOX, peek = f("WhatsApp/IMG-20261224-WA0017.jpg", 3.4)), "peeksong" to base.copy(screen = Screen.SEARCH, peek = f("Music/sermon 14 Dec.mp3", 8.6)),
        "inboxalike" to base.copy(screen = Screen.INBOX, single = true, alike = true), "inboxmoved" to base.copy(screen = Screen.INBOX, toast = Toast("Moved to Work", true, 1)), "inboxapp" to base.copy(screen = Screen.INBOX, single = true, inbox = List(18) { f("Applications/com.samsung.android.qstuner_8.1.02.21-810221000_$it.apk", 18.0) }, bins = listOf("Apps", "/Download", "Work").map(::look)),
        "inboxmusic" to base.copy(screen = Screen.INBOX, single = true, inbox = List(16) { f("Music/Alan Walker Mega Mashup Faded x Alone $it.mp3", 4.0) }, bins = listOf("Reggae", "/Music/Hip Hop+RnB", "Afrobeats").map(::look)),
        "filesheet" to base.copy(screen = Screen.SEARCH, sheet = Sheet.File(base.hits[1], "In Receipts, 1.2 MB")), "genrepick" to base.copy(screen = Screen.ARTISTS, sheet = Sheet.Genre("DJ Mellow K")),
        "compare" to base.copy(screen = Screen.DUPES, sheet = Sheet.Compare(0)), "comparename" to base.copy(screen = Screen.DUPES, sheet = Sheet.Compare(1)), "compareedit" to base.copy(screen = Screen.DUPES, sheet = Sheet.Compare(6)),
        "confirm" to base.copy(screen = Screen.DUPES, sheet = Sheet.Confirm("Remove 8 and tidy 4 names?", "They stay in Trash for 30 days. Undo brings back the old names too.", "Remove and tidy")),
        "clash" to base.copy(screen = Screen.PREVIEW, sheet = Sheet.Clash(listOf("Timeline.xlsx" to "Timeline (2).xlsx", "Q4 outline.docx" to "Q4 outline (2).docx"), "Work")), "name" to base.copy(screen = Screen.SEARCH, sheet = Sheet.Name("New folder", "Create folder", "School")),
    ) }

    // ---- the file browser

    private const val R = "/s"
    private val today = now - 3_600_000
    private fun dir(n: String, items: Int, at: String = "$R/Download") = Listed("$at/$n", true, 0, now - 9 * DAY, items)
    private fun file(n: String, mb: Double, at: Long = now - 9 * DAY, dir: String = "$R/Download") = Listed("$dir/$n", false, (mb * 1_000_000).toLong(), at)
    private val download = listOf(
        dir(".thumbnails", 64), dir("Invoices", 14), file(".nomedia", 0.0), file("Holiday photos.zip", 86.0, today), file("IMG_2041.jpg", 3.4, today), file("Lagos nights.mp3", 7.8, now - DAY),
        file("Match highlights.mp4", 248.0, today), file("Tenancy agreement.pdf", 1.1), file("Tidy.apk", 9.6, today), file("Wedding.mkv", 1200.0), file("Shopping list.txt", .001),
    )
    private fun pane(id: Int, path: String, rows: List<Listed>?, vararg names: String) = Pane(id, path, names.last(), Spot.FOLDER, names.mapIndexed { i, n -> n to if (i == names.lastIndex) path else "$R/$i" }, rows)
    private val panes = listOf(
        pane(1, "$R/Download", download, "Phone", "Download"),
        pane(2, "$R/VidMate/Video", listOf(file("Wedding.mkv", 1200.0, dir = "$R/VidMate/Video")), "Phone", "VidMate", "Video"),
        pane(3, "$R/Documents", listOf(dir("School", 12, "$R/Documents")), "Phone", "Documents"),
    )
    val files = BrowseUi(root = R, panes = panes, at = 0, now = now, home = Home(download.filter { !it.folder && !it.hidden }, 6, listOf("$R/Download", "$R/DCIM"), listOf(Volume("Phone", R, 128_000_000_000, 41_800_000_000, false), Volume("SD card", "/card", 64_000_000_000, 52_400_000_000, true)), 1_200_000_000))
    private fun front(f: (Pane) -> Pane) = files.copy(panes = listOf(f(panes[0])) + panes.drop(1))
    private val three = setOf("$R/Download/IMG_2041.jpg", "$R/Download/Match highlights.mp4", "$R/Download/Wedding.mkv")
    private val clip = Clip(Op.COPY, three.toList(), "Download", "3 files")

    private fun text(path: String, body: String) = Viewer.Text(path, TextDoc.read(body.toByteArray())!!)
    private fun seen(v: Viewer) = files.copy(viewers = listOf(v))
    private val zip get() = Viewer.Archive("$R/Download/Holiday photos.zip", listOf(Packed("Day one", true, 0, now), Packed("Day one/IMG_1.jpg", false, 3_400_000, now), Packed("readme.txt", false, 1_200, now), Packed("route.pdf", false, 640_000, now)))

    /** Folders and files drawn in each style. */
    val styles: Map<String, com.chimezie.tidy.ui.IconStyle> = com.chimezie.tidy.ui.IconStyle.entries.associateBy { "style" + it.name.lowercase() }

    /** Folders drawn with a coloured path. */
    val lights: Map<String, String> = listOf("AURORA", "SUNSET", "GOLD", "ORCHID", "MATCH", "MOON").associateBy { "light" + it.lowercase() }

    val browsing: Map<String, BrowseUi> = lights.keys.associateWith { files.copy(tabsBottom = it.length % 2 == 0) } + styles.keys.associateWith { files } + mapOf(
        "files" to files, "filesdetails" to front { it.copy(view = ViewMode.DETAILS) }, "filesgrid" to front { it.copy(view = ViewMode.GRID) }, "fileslarge" to front { it.copy(view = ViewMode.LARGE) },
        "filesselect" to files.copy(selected = three), "filesclip" to files.copy(at = 1, clip = clip), "filesclipsame" to files.copy(clip = clip),
        "filesmoving" to files.copy(at = 1, moving = Moving(Op.COPY, "3 files", "Video", "$R/VidMate/Video", 900_000_000, 1_500_000_000, 12, 48_000_000, false, 0)),
        "filestoast" to files.copy(at = 1, toast = Toast("3 files copied to Video", true, 1), arrived = setOf("$R/VidMate/Video/Wedding.mkv")),
        "filesclosed" to front { it.copy(rows = emptyList(), closed = true) }, "filesempty" to front { it.copy(rows = emptyList()) }, "tabs" to files.copy(overview = true),
        "viewsheet" to files.copy(sheet = Menu.View), "createsheet" to files.copy(sheet = Menu.Create), "newfolder" to files.copy(sheet = Menu.Name(Naming.FOLDER, "New folder")),
        "itemsheet" to files.copy(sheet = Menu.Item(download[9], false)),
        "filesbottom" to files.copy(tabsBottom = true), "filesbottomselect" to files.copy(tabsBottom = true, selected = three), "filesbottomclip" to files.copy(tabsBottom = true, at = 1, clip = clip),
        "viewtext" to seen(text("$R/Download/Shopping list.txt", "Rice\nTomatoes\nPepper")), "viewedit" to seen(text("$R/Download/Shopping list.txt", "Rice\nTomatoes").copy(editing = true, text = "Rice\nTomatoes\nPepper")),
        "viewjson" to seen(text("$R/Download/settings.json", "{\n  \"name\": \"Tidy\",\n  \"tabs\": 2,\n  \"dark\": true\n}")), "viewunsaved" to seen(text("$R/Download/Shopping list.txt", "Rice").copy(editing = true, text = "Beans", leaving = true)),
        "viewmarkdown" to seen(text("$R/Download/notes.md", "# Trip to Ibadan\nPack **light** and leave by `7am`.\n\n- [x] Fuel\n- [ ] Snacks\n\n> Call Ada first\n\n| Item | Cost |\n|---|---|\n| Fuel | 20,000 |")),
        "viewcsv" to seen(Viewer.Grid("$R/Download/expenses.csv", Table.read("Item,Amount,Paid by\nRent,450000,Ada\nData,15000,Chimezie\nFuel,20000,Ada"))),
        "viewpdf" to seen(Viewer.Pdf("$R/Download/Tenancy agreement.pdf")), "viewfailed" to seen(Viewer.Failed("$R/Download/broken.zip", "It may be damaged")),
        "viewzip" to seen(zip), "viewzipmarked" to seen(zip.copy(marked = setOf("readme.txt"))),
        "viewzipto" to seen(zip.copy(choosing = true, places = listOf("$R/VidMate/Video" to "Video, open in a tab", "$R/Documents" to "Documents, open in a tab"))),
        "arrivedsheet" to files.copy(sheet = Menu.Arrived(listOf("/data/cache/shared/1/Tenancy agreement.pdf"), "Tenancy agreement.pdf", 1_100_000)), "savehere" to files.copy(clip = Clip(Op.COPY, listOf("/data/cache/shared/1/Tenancy agreement.pdf"), "Another app", "Tenancy agreement.pdf", true)),
        "filesclean" to front { it.copy(rows = listOf("12.12.12.S01E01.(THENKIRI.COM).mkv", "100.Days.of.Deception.S01E01.(THENKIRI.COM).mkv", "Apollo.Has.Fallen.S02E03.(THENKIRI.COM).mkv", "Clayface.(THENKIRI.COM).2026.WEB-DL.720p.mkv").map { n -> file(n, 131.0) }) },
        "filessmall" to files.copy(at = 1, small = true, moving = Moving(Op.COPY, "3 folders", "Alarms", "$R/Alarms", 30, 100, 40, 5, false, 0), deleting = Moving(Op.MOVE, "12 folders", "Trash", R, 64, 100, 9, 5, false, 0, "Deleting", true)),
        "filesdeleting" to files.copy(deleting = Moving(Op.MOVE, "12 folders", "Trash", R, 64, 100, 9, 5, false, 0, "Deleting", true)),
        "packsheet" to files.copy(sheet = Menu.Pack(three.toList(), "$R/Download", "Download", Packing.ZIP, null)), "manysheet" to files.copy(selected = three, sheet = Menu.Many(three.toList(), "3 files")),
        "sidebarsheet" to files.copy(sheet = Menu.SideBar), "favsheet" to files.copy(sheet = Menu.Favourites(files.root, listOf("${files.root}/DCIM", "${files.root}/Download", "${files.root}/Music"), setOf("${files.root}/Music"))), "pathsheet" to files.copy(sheet = Menu.GoTo("Download/Invoices")), "clashsheet" to files.copy(at = 1, sheet = Menu.Clash(Request(Op.COPY, three.toList(), "$R/VidMate/Video"), "Video already has Wedding.mkv", "1.2 GB here, 1.2 GB coming in", OnClash.KEEP_BOTH, "Wedding (2).mkv")),
    )
}
