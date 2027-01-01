package com.chimezie.tidy

import android.os.storage.StorageVolume
import android.os.storage.StorageManager
import android.speech.RecognizerIntent
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.FileProvider
import android.widget.Toast
import com.chimezie.tidy.core.browse.Mime
import com.chimezie.tidy.core.view.Opens
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.chimezie.tidy.browse.Arrivals
import com.chimezie.tidy.browse.BrowseAsk
import com.chimezie.tidy.browse.BrowseModel
import com.chimezie.tidy.browse.Drives
import com.chimezie.tidy.browse.Notices
import com.chimezie.tidy.browse.Queue
import com.chimezie.tidy.clean.CleanModel
import com.chimezie.tidy.clean.KeptApps
import com.chimezie.tidy.clean.PhoneCaches
import com.chimezie.tidy.clean.PhoneTaps
import com.chimezie.tidy.clean.ShizukuReach
import com.chimezie.tidy.data.Engine
import com.chimezie.tidy.ui.ClearingCover
import com.chimezie.tidy.ui.Place
import com.chimezie.tidy.ui.Skin
import com.chimezie.tidy.ui.Screen
import com.chimezie.tidy.ui.Theme
import com.chimezie.tidy.ui.TidyApp
import java.io.File
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: TidyModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = TidyModel(Engine.get(applicationContext)) as T
        }
    }
    private val files: BrowseModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = BrowseModel(Engine.get(applicationContext), Queue.get(applicationContext), Drives(applicationContext)::all, bin = Queue.bin(applicationContext)) as T
        }
    }
    private val cleaner: CleanModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val reach = ShizukuReach.get(applicationContext); var own: CleanModel? = null; val tidy = model
                // Drawn over Settings, so it is given what it needs rather than this activity.
                val taps = PhoneTaps(applicationContext, reach) {
                    val ui by tidy.ui.collectAsStateWithLifecycle(); val m = own
                    if (m != null) { val clean by m.ui.collectAsStateWithLifecycle(); Skin(ui, 360f) { ClearingCover(clean, m::stop) } }
                }
                return CleanModel(reach, PhoneCaches(applicationContext), taps, KeptApps(applicationContext)).also { own = it } as T
            }
        }
    }
    private var saving = ""
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.saved(runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(saving.toByteArray()) } }.isSuccess)
    }
    private val load = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // A rules file is small, so nothing past 2 MB is worth reading.
        if (uri != null) model.loaded(runCatching { contentResolver.openInputStream(uri)!!.use { val b = ByteArray(2_000_000); var n = 0; while (n < b.size) { val k = it.read(b, n, b.size - n); if (k < 0) break; n += k }; b.decodeToString(0, n) } }.getOrNull())
    }
    private val listen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(model::searchFor)
    }
    private val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (model.ui.value.screen != Screen.BROWSE) model.notifyAllowed(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { model.ask.collect(::answer) }
        lifecycleScope.launch { files.ask.collect(::answer) }
        // Turning the phone brings the same intent back, which was already dealt with.
        if (savedInstanceState == null) arrive(intent)
        setContent {
            val ui by model.ui.collectAsStateWithLifecycle()
            val dark = when (ui.theme) { Theme.SYSTEM -> isSystemInDarkTheme(); Theme.LIGHT -> false; Theme.DARK -> true }
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(style, style)
                if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
            }
            val browse by files.ui.collectAsStateWithLifecycle()
            // A setting changed elsewhere, such as hidden files, shows at once.
            val opened = remember { booleanArrayOf(false) }
            LaunchedEffect(ui.screen, ui.showHidden) {
                // Coming to the front has just done this.
                if (!opened[0]) { opened[0] = true; return@LaunchedEffect }
                if (ui.screen == Screen.HOME || ui.screen == Screen.BROWSE) files.refresh()
            }
            val clean by cleaner.ui.collectAsStateWithLifecycle()
            // Once Shizuku is ready the page carries on by itself.
            LaunchedEffect(ui.screen, clean.link) { if (ui.screen == Screen.CLEAN) cleaner.opened() }
            TidyApp(ui, model, model::look, browse = browse, files = files, clean = clean, cleaner = cleaner)
        }
    }

    /** A card put in or taken out while Tidy is open shows at once. */
    private val cards = object : StorageManager.StorageVolumeCallback() {
        override fun onStateChanged(volume: StorageVolume) { files.refresh() }
    }
    override fun onStart() { super.onStart(); Notices.opened(this); getSystemService(StorageManager::class.java)?.registerStorageVolumeCallback(mainExecutor, cards) }
    // While Tidy is away, any app can change anything.
    override fun onStop() { Notices.closed(); Engine.get(applicationContext).forget(); getSystemService(StorageManager::class.java)?.unregisterStorageVolumeCallback(cards); super.onStop() }

    override fun onResume() { super.onResume(); model.resumed(); files.refresh(); if (model.ui.value.screen == Screen.CLEAN) cleaner.opened() else cleaner.check() }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); arrive(intent) }

    /** A file from another app, or a tap on the copy notification, which opens the folder the files went to. */
    private fun arrive(intent: Intent) {
        // Coming back from the recent apps brings the old intent again.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        Arrivals.of(this, intent, Engine.get(applicationContext).root)?.let { sent ->
            if (!model.ui.value.setup || !model.ui.value.access) return Toast.makeText(this, "Finish setting up Tidy, then share it again", Toast.LENGTH_LONG).show()
            model.go(Screen.BROWSE); files.receive(sent)
            return
        }
        val path = intent.getStringExtra(Notices.OPEN) ?: return
        if (!File(path).isDirectory || !model.ui.value.setup) return
        files.openHere(path); model.go(Screen.BROWSE)
    }

    private fun answer(a: BrowseAsk) {
        when (a) {
            is BrowseAsk.View -> send(a.path) { uri, type ->
                val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                // Tidy can be the usual app for these, so asking for another one has to leave it out.
                if (Opens.of(a.path.substringAfterLast('/')) == null) view
                else Intent.createChooser(view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(componentName))
            }
            is BrowseAsk.Share -> share(a.paths)
            BrowseAsk.Notify -> if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun share(paths: List<String>) {
        if (paths.size == 1) return answer(Ask.Share(paths[0]))
        val uris = ArrayList(paths.mapNotNull { runCatching { FileProvider.getUriForFile(this, "$packageName.files", File(it)) }.getOrNull() })
        if (uris.isEmpty()) return
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The chooser only passes on permission for what is named in the clip.
        intent.clipData = android.content.ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
        open(Intent.createChooser(intent, null))
    }

    private fun answer(a: Ask) {
        when (a) {
            Ask.Access -> open(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")), Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            Ask.Notify -> if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
            is Ask.Save -> { saving = a.text; try { save.launch(a.name) } catch (_: ActivityNotFoundException) { model.saved(false) } }
            Ask.Load -> try { load.launch(arrayOf("application/json", "text/*", "application/octet-stream")) } catch (_: ActivityNotFoundException) { model.loaded(null) }
            Ask.Buzz -> if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)) else window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            Ask.Speak -> try {
                listen.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a file name"))
            } catch (_: ActivityNotFoundException) { Toast.makeText(this, "This phone has no speech input", Toast.LENGTH_SHORT).show() }
            is Ask.View -> send(a.path) { uri, type -> Intent(Intent.ACTION_VIEW).setDataAndType(uri, type) }
            is Ask.To -> when (a.place) {
                Place.GET_SHIZUKU -> open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${ShizukuReach.APP}")), Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
                Place.SHIZUKU -> packageManager.getLaunchIntentForPackage(ShizukuReach.APP)?.let { open(it) } ?: open()
                // Until Developer options is turned on it can't be opened, but the page that turns it on can.
                Place.DEVELOPER -> if (Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1) open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) else open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), Intent(Settings.ACTION_SETTINGS))
                Place.APP_SIZES -> open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            is Ask.Share -> send(a.path) { uri, type -> Intent.createChooser(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null) }
        }
    }

    private fun open(vararg tries: Intent) {
        for (i in tries) try { startActivity(i); return } catch (_: ActivityNotFoundException) { continue } catch (_: SecurityException) { continue }
        Toast.makeText(this, "No app on this phone can open that", Toast.LENGTH_SHORT).show()
    }

    private fun send(path: String, make: (Uri, String) -> Intent) {
        val f = File(path)
        val uri = runCatching { FileProvider.getUriForFile(this, "$packageName.files", f) }.getOrNull() ?: return run { Toast.makeText(this, "Android won’t let that file be shared", Toast.LENGTH_SHORT).show() }
        val type = Mime.of(f.extension) { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        // An app file only makes sense to the installer, so it isn't offered to anything else.
        val anything = if (type == "application/vnd.android.package-archive") emptyList() else listOf(make(uri, "*/*"))
        open(*(listOf(make(uri, type)) + anything).map { it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }.toTypedArray())
    }
}
