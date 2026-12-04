package com.voicecommand.app.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voicecommand.app.R
import com.voicecommand.app.VoiceCommandApp
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.service.AssistantForegroundService
import com.voicecommand.app.ui.GlassCard
import com.voicecommand.app.ui.SetupCard
import com.voicecommand.app.ui.describe
import com.voicecommand.app.ui.orb.VoiceOrb
import com.voicecommand.app.ui.orb.VoiceWaves
import com.voicecommand.app.ui.orb.loudness
import com.voicecommand.app.ui.orb.mood
import com.voicecommand.app.voice.VoiceBus
import com.voicecommand.app.voice.VoiceRequest
import com.voicecommand.app.voice.VoiceState
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(app: VoiceCommandApp, settings: VoiceSettings) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val running by AssistantForegroundService.running.collectAsStateWithLifecycle()
    val state by VoiceBus.state.collectAsStateWithLifecycle()
    val exchange by VoiceBus.lastExchange.collectAsStateWithLifecycle()
    val note by VoiceBus.step.collectAsStateWithLifecycle()
    var startFailed by remember { mutableStateOf(false) }

    val busy = state is VoiceState.Listening || state is VoiceState.Processing || state is VoiceState.Speaking
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "press",
    )

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp),
        )
        val actionLabel = stringResource(
            when {
                !running -> R.string.tap_to_start
                busy -> R.string.tap_to_stop
                else -> R.string.tap_to_talk
            },
        )
        VoiceOrb(
            mood = state.mood(),
            level = state.loudness(),
            modifier = Modifier
                .size(280.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .clickable(
                    interactionSource = press,
                    indication = null,
                    onClickLabel = actionLabel,
                    role = Role.Button,
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    when {
                        !running -> startFailed = !AssistantForegroundService.start(context)
                        busy -> VoiceBus.send(VoiceRequest.CANCEL)
                        else -> VoiceBus.send(VoiceRequest.ACTIVATE)
                    }
                },
        )
        VoiceWaves(state.mood(), state.loudness(), Modifier.fillMaxWidth().height(64.dp))

        val title = describe(state, settings)
        AnimatedContent(
            targetState = title,
            transitionSpec = {
                (fadeIn() + slideInVertically(spring(dampingRatio = 0.7f)) { it / 2 }) togetherWith fadeOut()
            },
            label = "state",
        ) { text ->
            Text(
                text,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val detail = when (val now = state) {
            is VoiceState.Listening -> now.partial
            is VoiceState.Processing -> note?.let { describe(it) } ?: now.command
            else -> actionLabel
        }
        Text(detail, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        if (startFailed && !running) {
            Text(stringResource(R.string.status_microphone_needed), color = MaterialTheme.colorScheme.error)
        }

        SetupCard(app, settings)

        AnimatedVisibility(
            visible = exchange != null,
            enter = fadeIn() + slideInVertically(spring(dampingRatio = 0.65f)) { it },
        ) {
            exchange?.let {
                GlassCard {
                    Text(stringResource(R.string.last_command, it.command), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.last_reply, it.reply))
                }
            }
        }

        RotatingHint()

        if (running) {
            TextButton(onClick = { AssistantForegroundService.stop(context) }) {
                Text(stringResource(R.string.stop_assistant))
            }
        }
    }
}

@Composable
private fun RotatingHint() {
    val hints = stringArrayResource(R.array.hints)
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(hints.size) {
        while (true) {
            delay(4_000)
            index = (index + 1) % hints.size
        }
    }
    GlassCard {
        Text(stringResource(R.string.try_saying), style = MaterialTheme.typography.labelMedium)
        AnimatedContent(
            targetState = hints[index % hints.size],
            transitionSpec = { (fadeIn() + slideInVertically { it }) togetherWith fadeOut() },
            label = "hint",
        ) { Text("“$it”", style = MaterialTheme.typography.titleMedium) }
    }
}
