package com.voicecommand.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voicecommand.app.R
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.core.LlmProvider
import com.voicecommand.app.core.VoiceSettings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrainSettingsSection(app: VoiceCommandApp, settings: VoiceSettings) {
    val scope = rememberCoroutineScope()
    val saved by app.secrets.saved.collectAsStateWithLifecycle()
    val provider = settings.provider
    // Not saveable on purpose: a typed key must never land in saved instance state.
    val keyField = remember(provider) { TextFieldState() }
    fun save(transform: (VoiceSettings) -> VoiceSettings) {
        scope.launch { app.settings.update(transform) }
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.cloud_enabled))
            Switch(checked = settings.cloudEnabled, onCheckedChange = { on -> save { it.copy(cloudEnabled = on) } })
        }
        Text(stringResource(R.string.cloud_privacy), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LlmProvider.entries.forEach { option ->
                FilterChip(
                    selected = option == provider,
                    onClick = { save { it.copy(provider = option) } },
                    label = { Text(option.displayName) },
                )
            }
        }
        OutlinedSecureTextField(
            state = keyField,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(if (provider in saved) R.string.key_saved else R.string.key_hint)) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = keyField.text.isNotBlank(),
                onClick = {
                    val value = keyField.text.toString()
                    scope.launch { if (app.secrets.save(provider, value)) keyField.clearText() }
                },
            ) { Text(stringResource(R.string.key_save)) }
            OutlinedButton(enabled = provider in saved, onClick = { app.secrets.remove(provider) }) {
                Text(stringResource(R.string.key_remove))
            }
        }
        val model = if (provider == LlmProvider.GEMINI) settings.geminiModel else settings.groqModel
        val modelField = remember(provider, model) { TextFieldState(model) }
        OutlinedTextField(
            state = modelField,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.model_name)) },
        )
        OutlinedButton(
            enabled = modelField.text.isNotBlank() && modelField.text.toString() != model,
            onClick = {
                val value = modelField.text.toString().trim()
                save {
                    if (provider == LlmProvider.GEMINI) it.copy(geminiModel = value)
                    else it.copy(groqModel = value)
                }
            },
        ) { Text(stringResource(R.string.model_save)) }
    }
}
