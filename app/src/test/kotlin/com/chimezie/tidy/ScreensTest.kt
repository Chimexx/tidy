package com.chimezie.tidy

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import com.chimezie.tidy.ui.Do
import com.chimezie.tidy.ui.Theme
import com.chimezie.tidy.ui.TidyApp
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** Draws every screen in both themes, checks that no short text wraps, and saves a picture of each. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class ScreensTest(private val name: String, private val dark: Boolean) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun draws() {
        val ui = Sample.screens.getValue(name).copy(theme = if (dark) Theme.DARK else Theme.LIGHT)
        // The sorting screen never comes to rest, so it is held at one moment.
        rule.setContent { TidyApp(ui, object : Do {}, Sample::look, freeze = .3f) }
        rule.waitForIdle()
        val cut = ArrayList<String>()
        rule.onAllNodes(SemanticsMatcher("text") { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }, useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
            val out = ArrayList<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
            out.firstOrNull()?.let { if (it.isLineEllipsized(it.lineCount - 1)) cut += text }
        }
        val long = cut.filter { '.' !in it }
        val shot = rule.onRoot().captureToImage().asAndroidBitmap()
        val f = File("build/screens/$name-${if (dark) "dark" else "light"}.png"); f.parentFile!!.mkdirs()
        FileOutputStream(f).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("cut short on $name: $long", long.isEmpty())
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0} dark={1}")
        fun all(): List<Array<Any>> = Sample.screens.keys.flatMap { listOf(arrayOf<Any>(it, false), arrayOf<Any>(it, true)) }
    }
}
