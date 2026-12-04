package com.voicecommand.app.routines

import com.voicecommand.app.agent.TextNorm

data class Routine(
    val id: Long = 0,
    val name: String,
    /** One trigger phrase per line; the name also works. */
    val phrases: String,
    val script: String,
    val enabled: Boolean = true,
)

sealed interface Step {
    data class Say(val text: String) : Step
    data class Open(val app: String) : Step
    data class Link(val uri: String) : Step
    data class Wifi(val on: Boolean) : Step
    data class Sms(val number: String, val text: String) : Step
    data class Wait(val seconds: Int) : Step
    data class Do(val command: String) : Step
}

sealed interface Parsed {
    data class Ok(val steps: List<Step>) : Parsed

    /** [line] is 1-based; 0 means the script has no steps. */
    data class Error(val line: Int) : Parsed
}

/** One step per line, e.g. `wifi off` or `sms +998901234567: On my way`. */
object RoutineScript {

    const val MAX_STEPS = 20
    private val number = Regex("\\+?[0-9][0-9 ()-]{1,19}")
    private val forbiddenSchemes = setOf("intent", "file", "content", "javascript", "data", "android-app")
    private val scheme = Regex("([a-zA-Z][a-zA-Z0-9+.-]*):\\S+")

    fun parse(script: String): Parsed {
        val steps = mutableListOf<Step>()
        script.lines().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val step = step(line)
            if (step == null || steps.size == MAX_STEPS) return Parsed.Error(index + 1)
            steps += step
        }
        return if (steps.isEmpty()) Parsed.Error(0) else Parsed.Ok(steps)
    }

    private fun step(line: String): Step? {
        val keyword = line.substringBefore(' ').lowercase()
        val rest = line.substringAfter(' ', "").trim()
        if (rest.isEmpty()) return null
        return when (keyword) {
            "say" -> Step.Say(rest)
            "open" -> Step.Open(rest)
            "link" -> scheme.matchEntire(rest)
                ?.takeIf { it.groupValues[1].lowercase() !in forbiddenSchemes }
                ?.let { Step.Link(rest) }
            "wifi" -> when (rest.lowercase()) {
                "on" -> Step.Wifi(true)
                "off" -> Step.Wifi(false)
                else -> null
            }
            "sms" -> {
                val to = rest.substringBefore(':').trim()
                val text = rest.substringAfter(':', "").trim()
                if (number.matches(to) && text.isNotEmpty()) Step.Sms(to, text) else null
            }
            "wait" -> rest.toIntOrNull()?.takeIf { it in 1..30 }?.let { Step.Wait(it) }
            "do" -> Step.Do(rest)
            else -> null
        }
    }
}

object RoutineMatcher {

    private val prefixes = listOf(
        "run routine", "start routine", "run", "запусти сценарий", "сценарий", "شغل روتين", "روتين",
    ).map(TextNorm::phrase)

    fun find(command: String, routines: List<Routine>): Routine? {
        val heard = TextNorm.phrase(command)
        if (heard.isEmpty()) return null
        val candidates = listOf(heard) +
            prefixes.filter { heard.startsWith("$it ") }.map { heard.removePrefix("$it ") }
        return candidates.firstNotNullOfOrNull { said ->
            routines.firstOrNull { routine ->
                routine.enabled &&
                    (routine.phrases.lines() + routine.name).any { TextNorm.phrase(it) == said }
            }
        }
    }
}
