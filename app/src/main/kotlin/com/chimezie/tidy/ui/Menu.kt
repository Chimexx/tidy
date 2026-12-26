package com.chimezie.tidy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One thing to do, as a button in the group at the top or a line in its menu. */
data class Action(val icon: Ic, val label: String, val on: Boolean = false, val run: () -> Unit)

/** A menu's name and its lines, in groups with a divider between them. */
data class MenuList(val title: String, val groups: List<List<Action>>)

/** Which menu is open. The app draws it over whatever screen asked. */
class MenuState { var open by mutableStateOf<MenuList?>(null) }

val LocalMenu = staticCompositionLocalOf { MenuState() }

/** The places the app can go, with a tick on the one showing. */
fun places(on: Do, here: Screen): List<List<Action>> {
    fun place(s: Screen, icon: Ic, label: String) = Action(icon, label, s == here) { on.go(s) }
    return listOf(
        listOf(place(Screen.HOME, Ic.HOME, "Home"), place(Screen.BROWSE, Ic.FOLDER, "Files"), place(Screen.SORT, Ic.WAND, "Tidy up"), place(Screen.HISTORY, Ic.HISTORY, "History")),
        listOf(place(Screen.SETTINGS, Ic.GEAR, "Settings")),
    )
}

/** The buttons at the top right: joined into one shape, the last of them opening [menu]. */
@Composable
fun ButtonGroup(quick: List<Action>, menu: () -> MenuList, modifier: Modifier = Modifier) {
    val state = LocalMenu.current
    // Frosted like the rest: the page's own colour shows through.
    val fill = c.ink.copy(alpha = if (c.dark) .14f else .07f); val lit = c.ink.copy(alpha = if (c.dark) .3f else .16f)
    val all = quick + Action(Ic.DOTS, "More options") { state.open = menu() }
    Row(modifier, Arrangement.spacedBy(2.dp)) {
        all.forEachIndexed { i, a ->
            val first = i == 0; val last = i == all.lastIndex
            val shape = RoundedCornerShape(topStart = if (first) 21.dp else 8.dp, bottomStart = if (first) 21.dp else 8.dp, topEnd = if (last) 21.dp else 8.dp, bottomEnd = if (last) 21.dp else 8.dp)
            Box(
                Modifier.size(46.dp, 42.dp).semantics { contentDescription = a.label }.tap(sink = .92f, onClick = a.run)
                    .background(if (last && state.open != null) lit else fill, shape),
                Alignment.Center,
            ) { Icon(a.icon, 21.dp, weight = if (a.icon == Ic.DOTS) 3f else 1.8f) }
        }
    }
}

/** The open menu: a frosted card under the buttons. A tap anywhere else puts it away. */
@Composable
fun MenuCard(state: MenuState, b: Backdrop) {
    val last = remember { arrayOfNulls<MenuList>(1) }
    state.open?.let { last[0] = it }
    val up = state.open != null
    val dim = Color.Black.copy(alpha = .22f)
    if (up) Box(Modifier.fillMaxSize().semantics { contentDescription = "Close menu" }.clickable(remember { MutableInteractionSource() }, null) { state.open = null }.background(dim))
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 52.dp, end = 8.dp, start = 8.dp, bottom = 8.dp), Alignment.TopEnd) {
        val corner = TransformOrigin(1f, 0f)
        AnimatedVisibility(up, enter = scaleIn(spring(.75f, 600f), .7f, corner) + fadeIn(tween(120)), exit = scaleOut(tween(130), .8f, corner) + fadeOut(tween(130))) {
            val list = last[0] ?: return@AnimatedVisibility
            Column(
                Modifier.widthIn(min = 232.dp, max = 300.dp).width(IntrinsicSize.Max).glass(b, 28.dp, under = dim)
                    .clickable(remember { MutableInteractionSource() }, null) {}.verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
            ) {
                T(list.title, Modifier.padding(24.dp, 8.dp, 24.dp, 6.dp), 14.sp, color = c.mute, lines = 4)
                list.groups.forEachIndexed { g, group ->
                    if (g > 0) Box(Modifier.padding(22.dp, 6.dp).fillMaxWidth().height(1.dp).background(c.mute.copy(alpha = .3f)))
                    for (a in group) Row(
                        Modifier.fillMaxWidth().semantics { if (a.on) stateDescription = "Selected" }.tap(sink = .98f) { state.open = null; a.run() }.heightIn(min = 50.dp).padding(horizontal = 24.dp),
                        Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
                    ) {
                        val color = if (a.on) c.accent else c.ink
                        Icon(a.icon, 21.dp, color)
                        T(a.label, size = 16.sp, weight = if (a.on) 600 else 400, color = color)
                    }
                }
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
