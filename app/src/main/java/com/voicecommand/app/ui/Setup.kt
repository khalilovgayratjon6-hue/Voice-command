package com.voicecommand.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voicecommand.app.R
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.service.VoiceAccessibilityService
import com.voicecommand.app.voice.ModelState

private fun Context.granted(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

private fun Context.openAppDetails() {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
}

/** Lists only what is still missing, each with a button that fixes it. Hidden once complete. */
@Composable
fun SetupCard(app: VoiceCommandApp, settings: VoiceSettings) {
    val context = LocalContext.current
    val accessibility by VoiceAccessibilityService.instance.collectAsStateWithLifecycle()
    val models by app.models.states.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    // Permissions can change in system settings while the app is in the background.
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose {}
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        refresh++
        if (!ok) context.openAppDetails()
    }

    val microphone = remember(refresh) { context.granted(Manifest.permission.RECORD_AUDIO) }
    val notifications = remember(refresh) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.granted(Manifest.permission.POST_NOTIFICATIONS)
    }
    val model = models[settings.wakeLanguage] ?: ModelState.Missing
    val wakeReady = !settings.wakeEnabled || model == ModelState.Ready
    if (microphone && notifications && wakeReady && accessibility != null) return

    GlassCard {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium)
        if (!microphone) {
            SetupRow(stringResource(R.string.setup_mic), stringResource(R.string.setup_fix)) {
                request.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        if (accessibility == null) {
            SetupRow(stringResource(R.string.setup_screen), stringResource(R.string.setup_fix)) {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        if (!notifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            SetupRow(stringResource(R.string.setup_notifications), stringResource(R.string.setup_fix)) {
                request.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (!wakeReady) {
            SetupRow(stringResource(R.string.setup_wake_model), modelLabel(model)) {
                app.models.install(settings.wakeLanguage)
            }
        }
    }
}

@Composable
fun modelLabel(model: ModelState): String = when (model) {
    ModelState.Missing -> stringResource(R.string.model_download)
    is ModelState.Downloading -> stringResource(R.string.model_downloading, model.percent)
    ModelState.Installing -> stringResource(R.string.model_installing)
    ModelState.Ready -> stringResource(R.string.model_ready)
    ModelState.Failed -> stringResource(R.string.model_failed)
}

@Composable
private fun SetupRow(label: String, action: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(action) }
    }
}
