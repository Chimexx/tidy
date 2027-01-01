package com.chimezie.tidy.clean

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.UiAutomation
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.TimeUnit

/**
 * Taps "Clear cache" on an app's page in Settings. It runs on Shizuku's side and uses what Android gives a computer for testing apps,
 * so no accessibility service has to be turned on, and it ends with the helper.
 */
@SuppressLint("WrongConstant", "PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
class Fingers(private val context: Context) {
    private var thread: HandlerThread? = null
    private var eyes: UiAutomation? = null
    private var screen: VirtualDisplay? = null
    private var paper: ImageReader? = null
    private val words by lazy { Words.of(context) }

    fun open(hidden: Boolean): String? {
        close()
        val t = HandlerThread("fingers").also { it.start(); thread = it }
        val link = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance()
        val e = UiAutomation::class.java.getDeclaredConstructor(Looper::class.java, Class.forName("android.app.IUiAutomationConnection")).apply { isAccessible = true }.newInstance(t.looper, link)
        // Told not to turn off anyone's screen reader while it works.
        UiAutomation::class.java.getDeclaredMethod("connect", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(e, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        eyes = e
        e.serviceInfo = e.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        if (hidden) hide(Handler(t.looper))
        return null
    }

    /** A screen that exists only in memory. What is drawn on it is thrown away. */
    private fun hide(on: Handler) {
        val page = ImageReader.newInstance(WIDE, TALL, PixelFormat.RGBA_8888, 3).also { paper = it }
        page.setOnImageAvailableListener({ r -> runCatching { r.acquireLatestImage()?.close() } }, on)
        val shell = context.createPackageContext("com.android.shell", 0)
        var flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or TOUCH or GONE_WITH_IT
        if (Build.VERSION.SDK_INT >= 33) flags = flags or TRUSTED or OWN_GROUP or UNLOCKED
        if (Build.VERSION.SDK_INT >= 34) flags = flags or OWN_FOCUS
        screen = shell.getSystemService(DisplayManager::class.java).createVirtualDisplay("Tidy", WIDE, TALL, DENSE, page.surface, flags) ?: error("no hidden screen")
    }

    fun clear(id: String, name: String): String? {
        val eyes = eyes ?: return "not open"
        val p = ProcessBuilder("am", "start", "--display", (screen?.display?.displayId ?: 0).toString(), "-f", FLAGS, "-a", "android.settings.APPLICATION_DETAILS_SETTINGS", "-d", "package:$id", SETTINGS).redirectErrorStream(true).start()
        if (!p.waitFor(10, TimeUnit.SECONDS)) { p.destroyForcibly(); return "Settings didn’t open" }
        val said = p.inputStream.bufferedReader().use { it.readText() }
        if ("Error" in said || "Exception" in said) return said.lines().first { "Error" in it || "Exception" in it }.take(160)
        // The last app's page may still be showing, so nothing is tapped until this one's name is there.
        val title = setOf(Words.plain(name))
        until(6_000) { eyes.page { it.find(title) != null && it.find(words.clear) == null } } ?: return "its page didn’t show. ${eyes.seen()}"
        val storage = until(5_000) { eyes.page()?.let { s -> s.find(words.storage) ?: run { s.scroll(); null } } } ?: return "no Storage. ${eyes.seen()}"
        if (!storage.press()) return "Storage didn’t take the tap"
        until(6_000) { eyes.page()?.find(words.clear) } ?: return "no Clear cache. ${eyes.seen()}"
        // It stays grey while Settings adds the app up, and for good when there is nothing to clear.
        val button = until(3_000) { eyes.page()?.find(words.clear)?.takeIf { it.usable } } ?: return null
        if (!button.press()) return "Clear cache didn’t take the tap"
        until(1_500) { eyes.page()?.find(words.clear)?.takeIf { !it.usable } }
        return null
    }

    fun close() {
        // The hidden screen takes its pages with it. In plain sight, Tidy comes back to the front instead.
        val seen = eyes != null && screen == null
        runCatching { screen?.release() }; runCatching { paper?.close() }
        eyes?.let { e -> runCatching { UiAutomation::class.java.getDeclaredMethod("disconnect").apply { isAccessible = true }.invoke(e) } }
        thread?.quitSafely()
        screen = null; paper = null; eyes = null; thread = null
        if (seen) ProcessBuilder("am", "start", "-n", "com.chimezie.tidy/.MainActivity").start().waitFor(5, TimeUnit.SECONDS)
    }

    private companion object {
        const val WIDE = 1080; const val TALL = 2340; const val DENSE = 320
        /** A new task, emptied first, without animation or a place in the recent apps. */
        const val FLAGS = "0x10818000"
        // Android's own names for these are hidden.
        const val TOUCH = 1 shl 6; const val GONE_WITH_IT = 1 shl 8; const val TRUSTED = 1 shl 10; const val OWN_GROUP = 1 shl 11; const val UNLOCKED = 1 shl 12; const val OWN_FOCUS = 1 shl 14
    }
}

private const val SETTINGS = "com.android.settings"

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

private fun <T : Any> until(wait: Long, f: () -> T?): T? {
    val end = System.nanoTime() + wait * 1_000_000
    while (true) { f()?.let { return it }; if (System.nanoTime() > end) return null; Thread.sleep(70) }
}

/** The page of Settings that is [right], on whichever screen it is. */
private fun UiAutomation.page(right: (AccessibilityNodeInfo) -> Boolean = { true }): AccessibilityNodeInfo? {
    val all = windowsOnAllDisplays
    // The hidden screen has the highest number, and the phone's own might have Settings open too.
    for (i in all.size() - 1 downTo 0) for (w in all.valueAt(i)) w.root?.takeIf { it.packageName == SETTINGS && right(it) }?.let { return it }
    return null
}
/** The first words on the page, to tell what a phone unlike the ones tested shows. */
private fun UiAutomation.seen() = page()?.all()?.mapNotNull { it.text?.toString()?.trim() }?.filter { it.isNotEmpty() }?.take(14)?.joinToString(", ")?.let { "Settings shows: $it" } ?: "Settings isn’t showing."

private fun AccessibilityNodeInfo.all(): Sequence<AccessibilityNodeInfo> = sequence { yield(this@all); for (i in 0 until childCount) getChild(i)?.let { yieldAll(it.all()) } }
private fun AccessibilityNodeInfo.find(words: Set<String>) = all().firstOrNull { Words.plain(it.text) in words || Words.plain(it.contentDescription) in words }
/** Words are often only part of what takes the tap. */
private val AccessibilityNodeInfo.target get() = generateSequence(this) { it.parent }.take(6).firstOrNull { it.isClickable }
private val AccessibilityNodeInfo.usable get() = isEnabled && target?.isEnabled == true
private fun AccessibilityNodeInfo.press() = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
private fun AccessibilityNodeInfo.scroll() { all().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) }
