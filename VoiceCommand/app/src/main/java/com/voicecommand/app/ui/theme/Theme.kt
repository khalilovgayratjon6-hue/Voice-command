package com.voicecommand.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val VoidBlack = Color(0xFF05060F)
val DeepSpace = Color(0xFF0E1022)
val PlasmaCyan = Color(0xFF35E6FF)
val PlasmaViolet = Color(0xFF8B5CFF)
val PlasmaMagenta = Color(0xFFFF4FD8)
val Starlight = Color(0xFFE8EAFF)

private val Colors = darkColorScheme(
    primary = PlasmaCyan,
    onPrimary = VoidBlack,
    secondary = PlasmaViolet,
    tertiary = PlasmaMagenta,
    background = VoidBlack,
    onBackground = Starlight,
    surface = DeepSpace,
    onSurface = Starlight,
)

@Composable
fun VoiceCommandTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
