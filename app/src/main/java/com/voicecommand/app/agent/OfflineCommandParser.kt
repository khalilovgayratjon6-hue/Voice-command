package com.voicecommand.app.agent

sealed interface ScreenCommand {
    data object ReadScreen : ScreenCommand
    data class Scroll(val down: Boolean) : ScreenCommand
    data object Back : ScreenCommand
    data object Home : ScreenCommand
    data object Notifications : ScreenCommand
    data class Open(val app: String) : ScreenCommand
    data class Tap(val target: String) : ScreenCommand
    data class Type(val text: String) : ScreenCommand
}

/** Basic commands that work with no network and no language model. */
object OfflineCommandParser {

    private val polite = listOf("please", "пожалуйста", "من فضلك").map(TextNorm::phrase)

    private val fixed: List<Pair<ScreenCommand, List<String>>> = listOf(
        ScreenCommand.ReadScreen to listOf(
            "read screen", "read the screen", "what is on the screen", "what's on my screen",
            "прочитай экран", "что на экране", "اقرأ الشاشة", "ماذا على الشاشة",
        ),
        ScreenCommand.Scroll(true) to listOf(
            "scroll down", "прокрути вниз", "листай вниз", "مرر لأسفل", "مرر للأسفل", "انزل",
        ),
        ScreenCommand.Scroll(false) to listOf(
            "scroll up", "прокрути вверх", "листай вверх", "مرر لأعلى", "مرر للأعلى", "اطلع",
        ),
        ScreenCommand.Back to listOf("back", "go back", "назад", "вернись", "ارجع", "رجوع"),
        ScreenCommand.Home to listOf(
            "go home", "home screen", "домой", "на главный экран", "الشاشة الرئيسية",
        ),
        ScreenCommand.Notifications to listOf(
            "show notifications", "open notifications", "покажи уведомления", "открой уведомления",
            "اعرض الإشعارات", "افتح الإشعارات",
        ),
    ).map { (command, phrases) -> command to phrases.map(TextNorm::phrase) }

    private val openVerbs = listOf("open", "launch", "открой", "запусти", "افتح", "شغل")
    private val tapVerbs = listOf(
        "tap on", "click on", "tap", "click", "press", "нажми на", "нажми", "اضغط على", "اضغط", "انقر على", "انقر",
    )
    private val typeVerbs = listOf("type", "write", "напиши", "напечатай", "введи", "اكتب")

    fun parse(input: String): ScreenCommand? {
        var words = input.trim().trimEnd('.', '!', '?', '؟').split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (courtesy in polite) {
            val size = courtesy.split(' ').size
            if (words.size > size && TextNorm.phrase(words.take(size).joinToString(" ")) == courtesy) {
                words = words.drop(size)
            }
            if (words.size > size && TextNorm.phrase(words.takeLast(size).joinToString(" ")) == courtesy) {
                words = words.dropLast(size)
            }
        }
        val whole = TextNorm.phrase(words.joinToString(" "))
        fixed.firstOrNull { whole in it.second }?.let { return it.first }
        argument(words, openVerbs)?.let { return ScreenCommand.Open(it.trimEnd(',')) }
        argument(words, tapVerbs)?.let { return ScreenCommand.Tap(it) }
        argument(words, typeVerbs)?.let { return ScreenCommand.Type(it) }
        return null
    }

    /** Text after a leading verb, in the speaker's original spelling. */
    private fun argument(words: List<String>, verbs: List<String>): String? {
        for (verb in verbs) {
            val size = verb.split(' ').size
            if (words.size > size &&
                TextNorm.phrase(words.take(size).joinToString(" ")) == TextNorm.phrase(verb)
            ) {
                return words.drop(size).joinToString(" ")
            }
        }
        return null
    }
}
