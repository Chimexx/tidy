package com.chimezie.tidy

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.DocumentsContract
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
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.chimezie.tidy.data.Engine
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
    private val tree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) model.sourceChosen(relative(uri)) }
    private val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { model.notifyAllowed(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { model.ask.collect(::answer) }
        setContent {
            val ui by model.ui.collectAsStateWithLifecycle()
            val dark = when (ui.theme) { Theme.SYSTEM -> isSystemInDarkTheme(); Theme.LIGHT -> false; Theme.DARK -> true }
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(style, style)
                if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
            }
            TidyApp(ui, model, model::look)
        }
    }

    override fun onResume() { super.onResume(); model.resumed() }

    private fun answer(a: Ask) {
        when (a) {
            Ask.Access -> open(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")), Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            Ask.Notify -> if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
            Ask.Tree -> try { tree.launch(null) } catch (_: ActivityNotFoundException) { model.sourceChosen(null) }
            Ask.Buzz -> if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)) else window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            is Ask.View -> send(a.path) { uri, type -> Intent(Intent.ACTION_VIEW).setDataAndType(uri, type) }
            is Ask.Share -> send(a.path) { uri, type -> Intent.createChooser(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null) }
        }
    }

    private fun open(vararg tries: Intent) { for (i in tries) try { startActivity(i); return } catch (_: ActivityNotFoundException) { continue } }

    private fun send(path: String, make: (Uri, String) -> Intent) {
        val f = File(path)
        val uri = runCatching { FileProvider.getUriForFile(this, "$packageName.files", f) }.getOrNull() ?: return
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        open(make(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), make(uri, "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    /** "Download/Work" for a folder on the phone's own storage, or null for an SD card or cloud folder. */
    private fun relative(uri: Uri): String? = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()?.takeIf { it.startsWith("primary:") }?.removePrefix("primary:")?.trim('/')
}
