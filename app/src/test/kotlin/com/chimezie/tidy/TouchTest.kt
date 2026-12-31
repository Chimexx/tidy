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
import androidx.compose.ui.test.performScrollToNode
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
        override fun go(s: com.chimezie.tidy.ui.Screen) { did += "go $s" }
        override fun typed(text: String) { did += text; ui = ui.copy(sheet = (ui.sheet as Sheet.Name).copy(text = text)) }
        override fun peek(f: com.chimezie.tidy.core.FileItem?) { did += "peek ${f?.name}" }
        override fun chooseFolder(name: String) { did += "choose $name" }
        override fun tick(files: List<com.chimezie.tidy.core.FileItem>, on: Boolean) { did += "tick ${files.joinToString { it.name }} $on" }
        override fun deleteTicked() { did += "deleteTicked" }
        override fun moveTicked() { did += "moveTicked" }
        override fun open(path: String) { did += "open $path" }
        override fun tickFolder(path: String, on: Boolean) { did += "folder $path $on" }
        override fun togglePick(f: com.chimezie.tidy.core.FileItem) { did += "pick ${f.name}" }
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

    @Test fun draggingACardOntoAFolderFilesIt() { show("inboxcard"); drag("Work"); assertEquals(listOf("file 2"), did) }
    @Test fun lettingGoElsewhereFilesNothing() {
        show("inboxcard")
        rule.onNodeWithText("Invoice_0412.pdf").performTouchInput { down(center); repeat(10) { moveBy(Offset(4f, -8f)) }; up() }
        rule.waitForIdle(); assertEquals(emptyList<String>(), did); rule.onNodeWithText("Invoice_0412.pdf").assertIsDisplayed()
    }
    @Test fun tappingAFolderFilesTooForAnyoneWhoCannotDrag() { show("inboxcard"); rule.onNodeWithContentDescription("Move to Receipts").performClick(); rule.waitForIdle(); rule.mainClock.advanceTimeBy(1000); assertEquals(listOf("file 1"), did) }
    @Test fun draggingOntoOtherOpensTheFolderList() { show("inboxcard"); drag("another folder"); assertEquals(listOf("file 3"), did) }
    @Test fun tappingThePictureLooksInside() { show("inboxcard"); rule.onNodeWithContentDescription("Look inside").performClick(); assertEquals(listOf("peek Invoice_0412.pdf"), did) }
    @Test fun choosingFromAPreview() { show("peeksong"); rule.onNodeWithText("Choose folder").performClick(); assertEquals(listOf("peekMove"), did) }
    @Test fun searchingForAFolderKeepsTheKeyboard() {
        show("folders")
        for (x in listOf("s", "c", "h")) { rule.onNode(hasSetTextAction()).also { if (x == "s") it.performClick() }; rule.onNode(hasSetTextAction() and isFocused()).performTextInput(x); rule.waitForIdle() }
        rule.onNode(hasSetTextAction() and isFocused()).assertIsDisplayed(); rule.onNodeWithText("School").assertIsDisplayed(); rule.onNodeWithText("Create “sch”").assertIsDisplayed()
        rule.onNodeWithText("School").performClick(); rule.waitForIdle(); assertEquals("a tap only opens it", listOf("open Documents/School"), did)
        rule.onNodeWithContentDescription("Choose School").performClick(); assertEquals("choose /Documents/School", did.last())
    }
    @Test fun reachingAFileInsideAFolderInsideAFolder() {
        show("tree"); rule.onNodeWithText("Wedding dance.mp4").assertExists()
        ui = Sample.screens.getValue("pickfiles").copy(start = null); rule.waitForIdle(); did.clear()
        val scroll = rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
        scroll.performScrollToNode(androidx.compose.ui.test.hasText("VidMate")); rule.onNodeWithText("VidMate").performClick(); rule.waitForIdle()
        scroll.performScrollToNode(androidx.compose.ui.test.hasText("Video")); rule.onNodeWithText("Video").performClick(); rule.waitForIdle()
        scroll.performScrollToNode(androidx.compose.ui.test.hasText("Highlife live set.mkv")); rule.onNodeWithText("Highlife live set.mkv").performClick()
        assertEquals(listOf("open VidMate", "open VidMate/Video", "pick Highlife live set.mkv"), did)
        rule.onNodeWithContentDescription("Pick everything in Video").performClick(); assertEquals("folder VidMate/Video true", did.last())
    }
    @Test fun tickingThenDeletingOrMoving() {
        show("inbox"); rule.onNodeWithText("scan 3.pdf").performClick(); assertEquals(listOf("tick scan 3.pdf true"), did)
        ui = Sample.screens.getValue("inboxticked"); rule.waitForIdle(); rule.onNodeWithText("Delete").performClick(); rule.onNodeWithText("Move 2").performClick(); assertEquals(listOf("deleteTicked", "moveTicked"), did.drop(1))
    }
    @Test fun openingAFolderAndSorting() { show("tidy"); rule.onNodeWithText("Downloads").performClick(); assertEquals(listOf("open downloads"), did) }
    @Test fun sortedFoldersFoldAwayAndOpenOnATap() {
        show("homemixed"); rule.onNodeWithText("4 folders sorted").assertIsDisplayed(); rule.onNodeWithContentDescription("Move files from Camera").assertDoesNotExist()
        rule.onNodeWithText("4 folders sorted").performClick(); rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Camera")); rule.onNodeWithText("Camera").assertIsDisplayed()
    }
    @Test fun theMenuTakesYouAround() {
        show("home"); rule.onNodeWithContentDescription("More options").performClick(); rule.waitForIdle()
        rule.onNodeWithText("History").assertIsDisplayed().performClick(); rule.waitForIdle()
        assertEquals(listOf("go HISTORY"), did); rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
    }
    @Test fun aTapOutsidePutsTheMenuAway() {
        show("tidy"); rule.onNodeWithContentDescription("More options").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Close menu").performTouchInput { down(Offset(40f, 600f)); up() }; rule.waitForIdle()
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist(); assertEquals(emptyList<String>(), did)
    }
    @Test fun sortButton() { show("preview"); rule.onNodeWithText("Sort 148 files").performClick(); assertEquals(listOf("sort"), did) }
    @Test fun typingGoesAfterTheOldName() { show("name"); rule.onNode(hasSetTextAction() and isFocused()).performTextInput(" fees"); rule.waitForIdle(); assertEquals("School fees", did.last()) }
    @Test fun typingReplacesASuggestedNameButNotItsEnding() {
        var files by mutableStateOf(Sample.files.copy(sheet = com.chimezie.tidy.browse.Sheet.Name(com.chimezie.tidy.browse.Naming.FILE, "Note.txt")))
        val act = object : com.chimezie.tidy.browse.BrowseDo {
            override fun typed(text: String) { did += text; files = files.copy(sheet = (files.sheet as com.chimezie.tidy.browse.Sheet.Name).copy(text = text)) }
        }
        rule.setContent { TidyApp(Sample.base.copy(screen = com.chimezie.tidy.ui.Screen.BROWSE), on, Sample::look, browse = files, files = act) }; rule.waitForIdle()
        rule.onNode(hasSetTextAction() and isFocused()).performTextInput("List"); rule.waitForIdle(); assertEquals("List.txt", did.last())
    }
    @Test fun tappingOutsideASheetClosesIt() { show("confirm"); rule.onNodeWithContentDescription("Close").performTouchInput { down(Offset(40f, 40f)); up() }; assertEquals(listOf("close"), did) }
}
