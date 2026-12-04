package com.voicecommand.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voicecommand.app.R
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.ui.home.HomeScreen
import com.voicecommand.app.ui.orb.AuroraBackground
import com.voicecommand.app.ui.settings.BlockedAppsScreen
import com.voicecommand.app.ui.settings.SettingsScreen
import com.voicecommand.app.ui.theme.DeepSpace
import com.voicecommand.app.ui.theme.Starlight
import com.voicecommand.app.ui.theme.VoidBlack

private enum class Page(val title: Int, val tab: Boolean = true) {
    HOME(R.string.tab_home),
    ROUTINES(R.string.tab_routines),
    SETTINGS(R.string.tab_settings),
    BLOCKED(R.string.blocked_apps, tab = false),
}

@Composable
fun AppRoot() {
    val app = LocalContext.current.applicationContext as VoiceCommandApp
    val flow = remember(app) { app.settings.settings }
    val settings by flow.collectAsStateWithLifecycle(initialValue = VoiceSettings())
    var page by rememberSaveable { mutableStateOf(Page.HOME) }

    BackHandler(enabled = page != Page.HOME) {
        page = if (page == Page.BLOCKED) Page.SETTINGS else Page.HOME
    }

    Surface(Modifier.fillMaxSize(), color = VoidBlack, contentColor = Starlight) {
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            AnimatedContent(
                targetState = page,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn() + slideInHorizontally(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) {
                        it / 4 * direction
                    }) togetherWith fadeOut()
                },
                label = "page",
            ) { shown ->
                when (shown) {
                    Page.HOME -> HomeScreen(app, settings)
                    Page.ROUTINES -> Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    ) { GlassCard { RoutinesSection(app) } }
                    Page.SETTINGS -> SettingsScreen(app, settings) { page = Page.BLOCKED }
                    Page.BLOCKED -> BlockedAppsScreen(app, settings) { page = Page.SETTINGS }
                }
            }
            TabBar(if (page == Page.BLOCKED) Page.SETTINGS else page) { page = it }
        }
    }
    }
}

@Composable
private fun TabBar(selected: Page, onSelect: (Page) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(CircleShape)
            .background(DeepSpace.copy(alpha = 0.92f))
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Page.entries.filter { it.tab }.forEach { tab ->
            val active = tab == selected
            val line by animateDpAsState(
                targetValue = if (active) 28.dp else 0.dp,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "indicator",
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .selectable(selected = active, role = Role.Tab) { onSelect(tab) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(tab.title),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Box(
                    Modifier.padding(top = 4.dp).width(line).height(3.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}
