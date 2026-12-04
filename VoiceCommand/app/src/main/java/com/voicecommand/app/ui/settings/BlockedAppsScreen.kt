package com.voicecommand.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.voicecommand.app.R
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.agent.AppCatalog
import com.voicecommand.app.agent.InstalledApp
import com.voicecommand.app.agent.SafetyPolicy
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.ui.SwitchRow
import kotlinx.coroutines.launch

@Composable
fun BlockedAppsScreen(app: VoiceCommandApp, settings: VoiceSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val builtIn = remember { SafetyPolicy(context.packageName) }
    val apps by produceState<List<InstalledApp>?>(initialValue = null) {
        value = AppCatalog(context.applicationContext).all()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.back_button)) }
        Text(stringResource(R.string.blocked_apps), style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.search_apps)) },
            singleLine = true,
        )
        val list = apps
        if (list == null) {
            CircularProgressIndicator()
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list.filter { it.label.contains(query.trim(), ignoreCase = true) }, key = { it.packageName }) { item ->
                    val locked = builtIn.appBlock(item.packageName, item.label) != null
                    SwitchRow(
                        label = item.label,
                        checked = locked || item.packageName in settings.blockedApps,
                        enabled = !locked,
                        detail = if (locked) stringResource(R.string.blocked_builtin) else null,
                    ) { on ->
                        scope.launch {
                            app.settings.update {
                                it.copy(
                                    blockedApps = if (on) it.blockedApps + item.packageName
                                    else it.blockedApps - item.packageName,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
