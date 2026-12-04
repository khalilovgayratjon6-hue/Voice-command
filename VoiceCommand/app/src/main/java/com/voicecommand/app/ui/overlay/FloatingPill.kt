package com.voicecommand.app.ui.overlay

import android.app.KeyguardManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voicecommand.app.R
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.ui.describe
import com.voicecommand.app.ui.orb.VoiceOrb
import com.voicecommand.app.ui.orb.loudness
import com.voicecommand.app.ui.orb.mood
import com.voicecommand.app.ui.theme.DeepSpace
import com.voicecommand.app.ui.theme.PlasmaCyan
import com.voicecommand.app.ui.theme.PlasmaMagenta
import com.voicecommand.app.ui.theme.Starlight
import com.voicecommand.app.voice.VoiceBus
import com.voicecommand.app.voice.VoiceRequest
import com.voicecommand.app.voice.VoiceState

/** Compact live status shown over other apps while the assistant listens and acts. */
@Composable
fun FloatingPill(visible: Boolean) {
    val context = LocalContext.current
    val live by VoiceBus.state.collectAsState()
    // While fading out, keep showing the last active state instead of the idle one.
    val held = remember { arrayOf(live) }
    if (visible) held[0] = live
    val state = held[0]
    val note by VoiceBus.step.collectAsState()
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val shown by animateFloatAsState(
        targetValue = if (visible && entered) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "shown",
    )
    // Spoken text and screen labels stay private on a locked phone.
    val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
    val detail = if (locked) "" else when (val now = state) {
        is VoiceState.Listening -> now.partial
        is VoiceState.Processing -> note?.let { describe(it) } ?: now.command
        is VoiceState.Speaking -> now.reply
        else -> ""
    }

    Surface(
        modifier = Modifier
            .padding(8.dp)
            .graphicsLayer {
                alpha = shown.coerceIn(0f, 1f)
                scaleX = 0.7f + 0.3f * shown
                scaleY = 0.7f + 0.3f * shown
            },
        shape = CircleShape,
        color = DeepSpace.copy(alpha = 0.96f),
        contentColor = Starlight,
        border = BorderStroke(1.5.dp, Brush.horizontalGradient(listOf(PlasmaCyan, PlasmaMagenta))),
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .animateContentSize(spring(dampingRatio = 0.75f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VoiceOrb(state.mood(), state.loudness(), Modifier.size(48.dp))
            Column(Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)) {
                Text(describe(state, VoiceSettings()), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            TextButton(onClick = { VoiceBus.send(VoiceRequest.CANCEL) }) {
                Text(stringResource(R.string.pill_stop))
            }
        }
    }
}
