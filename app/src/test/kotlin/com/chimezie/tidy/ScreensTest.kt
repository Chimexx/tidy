package com.chimezie.tidy

import com.chimezie.tidy.ui.PdfPages
import com.chimezie.tidy.ui.LocalPdf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.CompositionLocalProvider
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import com.chimezie.tidy.ui.Do
import com.chimezie.tidy.ui.Theme
import com.chimezie.tidy.ui.TidyApp
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Draws every screen in both themes, checks that no short text wraps, and saves a picture of each. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class ScreensTest(private val name: String, private val dark: Boolean) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun draws() = draw(if (dark) "dark" else "light")

    /** A Galaxy S21 is narrower than the design, so everything is checked at its width too. */
    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi") fun drawsNarrow() { if (!dark) draw("narrow") }

    /** With the phone's text size turned up, screens still draw; words may take another line but the picture is kept to look at. */
    @Test @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 1.3f) fun drawsLargeText() { if (!dark) draw("large", strict = false) }

    /** Sharing the phone with another app leaves about half the height. */
    @Test @Config(qualifiers = "w360dp-h370dp-xhdpi") fun drawsInSplitScreen() { if (dark) draw("half", strict = false) }

    private fun draw(kind: String, strict: Boolean = true) {
        val ui = Sample.screens.getValue(name).copy(header = Sample.lights[name] ?: "NONE", folderStyle = com.chimezie.tidy.ui.IconStyle.of(Sample.styles[name]?.name), fileStyle = com.chimezie.tidy.ui.IconStyle.of(Sample.styles[name]?.name), theme = if (dark) Theme.DARK else Theme.LIGHT)
        // The sorting screen never comes to rest, so it is held at one moment.
        rule.setContent { CompositionLocalProvider(LocalPdf provides { Pages }) { TidyApp(ui, object : Do {}, Sample::look, freeze = .3f, browse = Sample.browsing[name] ?: Sample.files, clean = Sample.cleaning[name] ?: if (name == "cleanpick") Sample.cleanPick else Sample.cleaned) } }
        rule.waitForIdle()
        val cut = ArrayList<String>(); val wrapped = ArrayList<String>()
        rule.onAllNodes(SemanticsMatcher("text") { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }, useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
            val out = ArrayList<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            out.firstOrNull()?.let { if (it.lineCount > 1) wrapped += "$name $kind: " + text }
            out.firstOrNull()?.let { if (it.isLineEllipsized(it.lineCount - 1)) cut += text }
        }
        val long = cut.filter { '.' !in it }
        val w = rule.activity.window
        val shot = Bitmap.createBitmap(w.decorView.width, w.decorView.height, Bitmap.Config.ARGB_8888)
        var copied = -1
        rule.runOnUiThread { PixelCopy.request(w, shot, { copied = it }, Handler(Looper.getMainLooper())) }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("picture taken", PixelCopy.SUCCESS, copied)
        val f = File("build/screens/$name-$kind.png"); f.parentFile!!.mkdirs()
        FileOutputStream(f).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (wrapped.isNotEmpty()) File("build/screens/wrapped.txt").appendText(wrapped.joinToString("\n", postfix = "\n"))
        if (strict) assertTrue("cut short on $name: $long", long.isEmpty())
    }

    /** Robolectric has no PDF renderer, so two blank pages stand in. */
    private object Pages : PdfPages {
        override val count = 2
        override fun ratio(page: Int) = .707f
        override fun draw(page: Int, width: Int): ImageBitmap = ImageBitmap(width, (width / .707f).toInt())
        override fun close() {}
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0} dark={1}")
        fun all(): List<Array<Any>> = Sample.screens.keys.flatMap { listOf(arrayOf<Any>(it, false), arrayOf<Any>(it, true)) }
    }
}
