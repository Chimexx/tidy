package com.chimezie.tidy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.chimezie.tidy.ui.Do
import com.chimezie.tidy.ui.Sheet
import com.chimezie.tidy.ui.TidyApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Fingers on the screen: dragging, tapping and typing reach the right action. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class TouchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val did = ArrayList<String>()
    private var ui by mutableStateOf(Sample.base)
    private val on = object : Do {
        override fun file(bin: Int) { did += "file $bin" }
        override fun openSource(id: String) { did += "open $id" }
        override fun sort() { did += "sort" }
        override fun typed(text: String) { did += text; ui = ui.copy(sheet = (ui.sheet as Sheet.Name).copy(text = text)) }
        override fun peek(f: com.chimezie.tidy.core.FileItem?) { did += "peek ${f?.name}" }
        override fun peekMove() { did += "peekMove" }
        override fun closeSheet() { did += "close"; ui = ui.copy(sheet = null) }
    }
    private fun show(name: String) { ui = Sample.screens.getValue(name); rule.setContent { TidyApp(ui, on, Sample::look) }; rule.waitForIdle() }

    private fun drag(to: String) {
        val a = rule.onNodeWithText("Invoice_0412.pdf").fetchSemanticsNode().boundsInRoot.center
        val b = rule.onNodeWithContentDescription("Move to $to").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithText("Invoice_0412.pdf").performTouchInput { down(center); repeat(20) { moveBy((b - a) / 20f) }; up() }
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(1000)
    }

    @Test fun draggingACardOntoAFolderFilesIt() { show("inbox"); drag("Work"); assertEquals(listOf("file 2"), did) }
    @Test fun lettingGoElsewhereFilesNothing() {
        show("inbox")
        rule.onNodeWithText("Invoice_0412.pdf").performTouchInput { down(center); repeat(10) { moveBy(Offset(4f, -8f)) }; up() }
        rule.waitForIdle(); assertEquals(emptyList<String>(), did); rule.onNodeWithText("Invoice_0412.pdf").assertIsDisplayed()
    }
    @Test fun tappingAFolderFilesTooForAnyoneWhoCannotDrag() { show("inbox"); rule.onNodeWithContentDescription("Move to Receipts").performClick(); rule.waitForIdle(); rule.mainClock.advanceTimeBy(1000); assertEquals(listOf("file 1"), did) }
    @Test fun draggingOntoOtherOpensTheFolderList() { show("inbox"); drag("another folder"); assertEquals(listOf("file 3"), did) }
    @Test fun tappingThePictureLooksInside() { show("inbox"); rule.onNodeWithContentDescription("Look inside").performClick(); assertEquals(listOf("peek Invoice_0412.pdf"), did) }
    @Test fun choosingFromAPreview() { show("peeksong"); rule.onNodeWithText("Choose folder").performClick(); assertEquals(listOf("peekMove"), did) }
    @Test fun openingAFolderAndSorting() { show("home"); rule.onNodeWithText("Downloads").performClick(); assertEquals(listOf("open downloads"), did) }
    @Test fun sortButton() { show("preview"); rule.onNodeWithText("Sort 148 files").performClick(); assertEquals(listOf("sort"), did) }
    @Test fun typingGoesAfterTheOldName() { show("name"); rule.onNode(hasSetTextAction() and isFocused()).performTextInput(" fees"); rule.waitForIdle(); assertEquals("School fees", did.last()) }
    @Test fun tappingOutsideASheetClosesIt() { show("confirm"); rule.onNodeWithContentDescription("Close").performTouchInput { down(Offset(40f, 40f)); up() }; assertEquals(listOf("close"), did) }
}
