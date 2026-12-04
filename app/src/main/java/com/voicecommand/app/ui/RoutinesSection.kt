package com.voicecommand.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voicecommand.app.R
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.routines.Parsed
import com.voicecommand.app.routines.Routine
import com.voicecommand.app.routines.RoutineScript
import com.voicecommand.app.routines.Step
import kotlinx.coroutines.launch

@Composable
fun RoutinesSection(app: VoiceCommandApp) {
    val scope = rememberCoroutineScope()
    val flow = remember(app) { app.routines.routines }
    val routines by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    var editing by remember { mutableStateOf<Routine?>(null) }
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    val exampleName = stringResource(R.string.routine_example_name)
    val exampleScript = stringResource(R.string.routine_example_script)

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.routines), style = MaterialTheme.typography.titleMedium)
        routines.forEach { routine ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(modifier = Modifier.weight(1f), onClick = { editing = routine }) {
                    Text(routine.name)
                }
                Switch(
                    checked = routine.enabled,
                    onCheckedChange = { on -> scope.launch { app.routines.save(routine.copy(enabled = on)) } },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { editing = Routine(name = "", phrases = "", script = "") }) {
                Text(stringResource(R.string.routine_new))
            }
            OutlinedButton(
                onClick = { editing = Routine(name = exampleName, phrases = exampleName, script = exampleScript) },
            ) { Text(stringResource(R.string.routine_example)) }
        }
    }

    editing?.let { original ->
        RoutineEditor(
            original = original,
            onDismiss = { editing = null },
            onDelete = {
                scope.launch { app.routines.delete(original.id) }
                editing = null
            },
            onSave = { routine, steps ->
                scope.launch { app.routines.save(routine) }
                if (steps.any { it is Step.Sms }) smsPermission.launch(Manifest.permission.SEND_SMS)
                editing = null
            },
        )
    }
}

@Composable
private fun RoutineEditor(
    original: Routine,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (Routine, List<Step>) -> Unit,
) {
    var name by remember(original) { mutableStateOf(original.name) }
    var phrases by remember(original) { mutableStateOf(original.phrases) }
    var script by remember(original) { mutableStateOf(original.script) }
    val parsed = RoutineScript.parse(script)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.routines)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.routine_name)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = phrases,
                    onValueChange = { phrases = it },
                    label = { Text(stringResource(R.string.routine_phrases)) },
                    minLines = 2,
                )
                OutlinedTextField(
                    value = script,
                    onValueChange = { script = it },
                    label = { Text(stringResource(R.string.routine_steps)) },
                    // Step keywords are English, so lines must not be reordered in Arabic.
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    minLines = 5,
                )
                Text(stringResource(R.string.routine_help), style = MaterialTheme.typography.bodySmall)
                if (parsed is Parsed.Error && parsed.line > 0) {
                    Text(stringResource(R.string.routine_error, parsed.line), color = MaterialTheme.colorScheme.error)
                }
                if (original.id != 0L) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.routine_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && parsed is Parsed.Ok,
                onClick = {
                    if (parsed is Parsed.Ok) {
                        onSave(original.copy(name = name, phrases = phrases, script = script), parsed.steps)
                    }
                },
            ) { Text(stringResource(R.string.routine_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.confirm_cancel)) }
        },
    )
}
