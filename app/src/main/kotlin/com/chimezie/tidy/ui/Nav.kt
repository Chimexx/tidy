package com.chimezie.tidy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Home, Files, Tidy up and History, floating along the bottom. */
@Composable
fun NavBar(b: Backdrop, screen: Screen, on: Do, modifier: Modifier = Modifier) {
    val at = when (screen) { Screen.INBOX, Screen.RULES -> Screen.SORT; else -> screen }
    Row(modifier.navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 14.dp).fillMaxWidth().height(60.dp).glass(b, 24.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((s, ic, label) in listOf(Triple(Screen.HOME, Ic.HOME, "Home"), Triple(Screen.BROWSE, Ic.FOLDER, "Files"), Triple(Screen.SORT, Ic.WAND, "Tidy up"), Triple(Screen.HISTORY, Ic.HISTORY, "History"))) {
            val here = at == s; val col = if (here) c.ink else c.mute
            Column(Modifier.weight(1f).fillMaxHeight().semantics { if (here) stateDescription = "Selected" }.tap(sink = .92f) { on.go(s) }, Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(ic, 22.dp, col, fill = if (here) .16f else 0f); T(label, size = 11.5.sp, weight = if (here) 600 else 500, color = col)
            }
        }
    }
}

/** A short message with a way back, if there is one. */
@Composable
fun ToastBar(b: Backdrop, t: Toast, undo: () -> Unit, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().heightIn(min = 52.dp).glass(b, 22.dp).padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
    T(t.text, Modifier.weight(1f).padding(end = 12.dp, top = 10.dp, bottom = 10.dp), size = 15.sp, weight = 500, lines = 2)
    if (t.undo) Box(Modifier.height(52.dp).tap(onClick = undo).padding(horizontal = 18.dp), Alignment.Center) { T("Undo", size = 15.sp, weight = 600, color = c.accent) }
}
