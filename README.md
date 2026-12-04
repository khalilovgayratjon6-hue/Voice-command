# Voice Command

Native Android voice agent. Kotlin + Jetpack Compose. minSdk 29 (Android 10), targetSdk 36, compileSdk 37.1.
Languages: English, Russian, Arabic.

## Layout
    app/src/main/java/com/voicecommand/app/
      core/       shared configuration
      routines/   saved routines (Room), step script and runner
      llm/        Gemini and Groq clients, multi-step task loop
      agent/      screen reading, actions, safety policy, offline commands
      voice/      wake word, speech in and out, session loop
      service/    microphone foreground service, accessibility service
      security/   confirmation gate for risky actions
      ui/         animated orb, home, routines, settings, floating pill, theme
    app/src/main/res/xml/   accessibility config, backup rules, locales

## Module plan
1. Foundation (done)
2. Voice engine: Vosk wake word, SpeechRecognizer, TextToSpeech (done)
3. Screen agent: reading, tapping, app blacklist, biometric confirmation (done)
4. AI brain: offline commands, Gemini / Groq function calling (done)
5. Macros: Room database and multi-step routines (done)
6. Interface: animated voice orb, floating pill, haptics, settings (done)

## Decisions
- Wake word runs on the small English or Russian Vosk model. Arabic commands are supported after waking.
- No boot auto-start: Android 14+ forbids starting a microphone service from the background.
- API keys are entered in the app, never compiled into it.
- Gemini free-tier content may be used by Google to improve its products.

## Testing the voice loop
Finish the setup card on the home screen, tap the orb to start, then say "hey nova" or tap again to talk.
 Use the wake word while inside another app:
"open settings", "scroll down", "read screen", "tap <name>", "type <text>", "go back".

## Safety rules
- Banking, wallet, password and authenticator apps are never read or controlled.
- No typing into password fields; no actions on payment-card forms, installers or reset screens.
- Send, post, call and similar need a tap. Pay, buy, transfer and delete need biometrics or screen lock.
- Nothing runs while the phone is locked.
- These rules rely on app ids and on-screen labels, so they reduce risk but cannot guarantee it.

## Cloud AI
Off by default. Paste a free key from aistudio.google.com or console.groq.com, then enable it.
Simple commands stay on the phone. A task stops after 14 steps, 3 minutes, a block or your refusal.

## Routines
Say a routine's name or trigger phrase. One step per line: `say`, `open`, `link`, `wifi on|off`,
`sms +number: text` (always asks on screen), `wait 1-30`, `do <any command>` (complex ones need cloud AI).
A routine stops at the first step that fails, is blocked or is refused. Replace the example phone number.

## Toolchain
AGP 9.5.3, Gradle 9.6.0, JDK 17+, Kotlin 2.4.21. Install Android SDK Platform 37.1.
