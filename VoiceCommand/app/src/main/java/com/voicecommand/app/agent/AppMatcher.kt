package com.voicecommand.app.agent

data class InstalledApp(val label: String, val packageName: String)

fun interface AppFinder {
    suspend fun find(spoken: String): InstalledApp?
}

/** Resolves a spoken app name against the launcher list, including Russian and Arabic spellings. */
object AppMatcher {

    private val aliases: Map<String, String> = mapOf(
        "телеграм" to "telegram", "телеграмм" to "telegram", "تيليجرام" to "telegram", "تلغرام" to "telegram",
        "инстаграм" to "instagram", "انستقرام" to "instagram", "انستغرام" to "instagram",
        "ватсап" to "whatsapp", "واتساب" to "whatsapp",
        "ютуб" to "youtube", "يوتيوب" to "youtube",
        "хром" to "chrome", "كروم" to "chrome",
        "яндекс го" to "yandex go", "ياندكس جو" to "yandex go",
    ).mapKeys { TextNorm.phrase(it.key) }

    private val settingsNames =
        listOf("settings", "настройки", "الإعدادات", "الاعدادات").map(TextNorm::phrase)

    fun meansSettings(spoken: String): Boolean = TextNorm.phrase(spoken) in settingsNames

    fun best(spoken: String, apps: List<InstalledApp>): InstalledApp? {
        val heard = TextNorm.phrase(spoken)
        val wanted = aliases[heard] ?: heard
        if (wanted.length < 2) return null
        return apps.firstOrNull { TextNorm.phrase(it.label) == wanted }
            ?: apps.filter { TextNorm.phrase(it.label).startsWith("$wanted ") }.minByOrNull { it.label.length }
            ?: apps.filter { " ${TextNorm.phrase(it.label)} ".contains(" $wanted ") }.minByOrNull { it.label.length }
    }
}
