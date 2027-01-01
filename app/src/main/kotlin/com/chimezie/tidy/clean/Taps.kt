package com.chimezie.tidy.clean

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Clears chosen apps one at a time, which Android allows nobody but its own Settings to do. */
interface Taps {
    /** Tells [at] which one it has come to. Returns the apps it couldn't clear, or null if it couldn't begin. */
    suspend fun clear(apps: List<AppCache>, at: (Int) -> Unit): List<AppCache>?
}

/** [cover] is drawn over Settings while its pages come and go underneath. */
class PhoneTaps(private val context: Context, private val reach: Reach, private val cover: @Composable () -> Unit) : Taps {
    override suspend fun clear(apps: List<AppCache>, at: (Int) -> Unit): List<AppCache>? = withContext(Dispatchers.Default) {
        TapService.wanted = true
        try {
            if (TapService.live.value == null && !reach.allowTaps(ComponentName(context, TapService::class.java).flattenToString())) return@withContext null
            val s = withTimeoutOrNull(10_000) { TapService.live.filterNotNull().first() } ?: return@withContext null
            withContext(Dispatchers.Main) { s.show(cover) }
            val words = Words.of(context)
            apps.filterIndexed { i, a ->
                // Android or the person can turn the service off part way, and then waiting for each page would take minutes.
                if (TapService.live.value !== s) return@filterIndexed true
                at(i); !s.clear(a, words)
            }
        } finally {
            // Whatever happens, Tidy comes back to the front and the service is never left on.
            withContext(NonCancellable + Dispatchers.Main) {
                TapService.wanted = false
                TapService.live.value?.let { s ->
                    context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { runCatching { s.startActivity(it) } }
                    delay(400)
                    s.hide(); s.disableSelf()
                }
            }
        }
    }
}

/** What the phone's own Settings calls the two things to tap, in whatever language it is in. */
data class Words(val storage: Set<String>, val clear: Set<String>) {
    companion object {
        fun of(context: Context): Words {
            val theirs = runCatching { context.packageManager.getResourcesForApplication(SETTINGS) }.getOrNull()
            fun say(vararg names: String) = names.mapNotNull { n -> theirs?.runCatching { getIdentifier(n, "string", SETTINGS).takeIf { it != 0 }?.let(::getString) }?.getOrNull() }
            return Words(tidy(say("storage_settings_for_app", "storage_label", "storage_settings") + listOf("Storage", "Storage & cache", "Storage and cache", "Storage usage")), tidy(say("clear_cache_btn_text") + "Clear cache"))
        }
        private fun tidy(all: List<String>) = all.map(::plain).filter { it.isNotEmpty() }.toSet()
        fun plain(s: CharSequence?) = s?.toString()?.trim()?.lowercase().orEmpty()
    }
}

private const val SETTINGS = "com.android.settings"

class TapService : AccessibilityService() {
    private var cover: Cover? = null

    /** On without being asked for, as after a crash, it turns itself off. */
    override fun onServiceConnected() { if (wanted) live.value = this else disableSelf() }
    override fun onUnbind(intent: Intent?): Boolean { hide(); live.value = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun show(content: @Composable () -> Unit) { if (cover == null) cover = Cover(this, content) }
    fun hide() { cover?.close(); cover = null }

    suspend fun clear(app: AppCache, words: Words): Boolean {
        val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.id, null)).setPackage(SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        if (runCatching { startActivity(page) }.isFailure) return false
        // The last app's page may still be showing, so nothing is tapped until this one's name is there.
        val name = setOf(Words.plain(app.name))
        until(6_000) { page()?.takeIf { it.find(name) != null && it.find(words.clear) == null } } ?: return false
        val storage = until(5_000) { page()?.let { p -> p.find(words.storage) ?: run { p.scroll(); null } } } ?: return false
        if (!storage.press()) return false
        until(6_000) { page()?.find(words.clear) } ?: return false
        // It stays grey while Settings adds the app up, and for good when there is nothing to clear.
        val button = until(3_000) { page()?.find(words.clear)?.takeIf { it.usable } } ?: return true
        if (!button.press()) return false
        until(1_500) { page()?.find(words.clear)?.takeIf { !it.usable } }
        return true
    }

    private fun page(): AccessibilityNodeInfo? = runCatching { windows.firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName == SETTINGS } } }.getOrNull()

    companion object {
        /** The service while it is on and wanted. */
        val live = MutableStateFlow<TapService?>(null)
        @Volatile var wanted = false
    }
}

private suspend fun <T : Any> until(wait: Long, f: () -> T?): T? = withTimeoutOrNull(wait) {
    var found = f()
    while (found == null) { delay(80); found = f() }
    found
}

private fun AccessibilityNodeInfo.all(): Sequence<AccessibilityNodeInfo> = sequence { yield(this@all); for (i in 0 until childCount) getChild(i)?.let { yieldAll(it.all()) } }
private fun AccessibilityNodeInfo.find(words: Set<String>) = all().firstOrNull { Words.plain(it.text) in words || Words.plain(it.contentDescription) in words }
/** Words are often only part of what takes the tap. */
private val AccessibilityNodeInfo.target get() = generateSequence(this) { it.parent }.take(6).firstOrNull { it.isClickable }
private val AccessibilityNodeInfo.usable get() = isEnabled && target?.isEnabled == true
private fun AccessibilityNodeInfo.press() = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
private fun AccessibilityNodeInfo.scroll() { all().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) }

/** A page of Tidy's that lies over everything. Compose needs to be told when it is alive, since no activity holds it. */
private class Cover(context: Context, content: @Composable () -> Unit) : SavedStateRegistryOwner {
    private val life = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = life
    override val savedStateRegistry get() = saved.savedStateRegistry
    private val windows = context.getSystemService(WindowManager::class.java)
    private val view = ComposeView(context)

    init {
        saved.performRestore(null)
        view.setViewTreeLifecycleOwner(this); view.setViewTreeSavedStateRegistryOwner(this); view.setContent(content)
        // Settings keeps the focus, so it goes on working underneath.
        val look = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.OPAQUE)
        look.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        windows.addView(view, look)
        life.currentState = Lifecycle.State.RESUMED
    }

    fun close() { life.currentState = Lifecycle.State.DESTROYED; runCatching { windows.removeView(view) } }
}
