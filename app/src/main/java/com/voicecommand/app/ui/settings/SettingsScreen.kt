package com.voicecommand.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voicecommand.app.R
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.core.AppLanguage
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.ui.BrainSettingsSection
import com.voicecommand.app.ui.GlassCard
import com.voicecommand.app.ui.LanguageChips
import com.voicecommand.app.ui.SetupCard
import com.voicecommand.app.ui.SwitchRow
import com.voicecommand.app.ui.modelLabel
import com.voicecommand.app.voice.ModelState
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(app: VoiceCommandApp, settings: VoiceSettings, onBlockedApps: () -> Unit) {
    val scope = rememberCoroutineScope()
    val models by app.models.states.collectAsStateWithLifecycle()
    fun save(transform: (VoiceSettings) -> VoiceSettings) {
        scope.launch { app.settings.update(transform) }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineSmall)
        SetupCard(app, settings)

        GlassCard {
            Text(stringResource(R.string.command_language), style = MaterialTheme.typography.titleMedium)
            LanguageChips(AppLanguage.entries, settings.commandLanguage) { language ->
                save { it.copy(commandLanguage = language) }
            }
            SwitchRow(stringResource(R.string.spoken_replies), settings.spokenReplies) { on ->
                save { it.copy(spokenReplies = on) }
            }
            SwitchRow(stringResource(R.string.pill_enabled), settings.pillEnabled) { on ->
                save { it.copy(pillEnabled = on) }
            }
        }

        GlassCard {
            SwitchRow(stringResource(R.string.wake_enabled), settings.wakeEnabled) { on ->
                save { it.copy(wakeEnabled = on) }
            }
            Text(stringResource(R.string.wake_language))
            LanguageChips(listOf(AppLanguage.ENGLISH, AppLanguage.RUSSIAN), settings.wakeLanguage) { language ->
                save { it.copy(wakeLanguage = language) }
            }
            val model = models[settings.wakeLanguage] ?: ModelState.Missing
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = model == ModelState.Missing || model == ModelState.Failed,
                onClick = { app.models.install(settings.wakeLanguage) },
            ) { Text(modelLabel(model)) }
        }

        GlassCard { BrainSettingsSection(app, settings) }

        GlassCard {
            Text(stringResource(R.string.blocked_apps), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.blocked_apps_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onBlockedApps) {
                Text(stringResource(R.string.blocked_apps_manage, settings.blockedApps.size))
            }
        }
    }
}
