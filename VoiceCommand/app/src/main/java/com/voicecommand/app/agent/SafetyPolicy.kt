package com.voicecommand.app.agent

enum class ConfirmLevel { MANUAL, BIOMETRIC }

sealed interface Verdict {
    data object Allow : Verdict
    data class Confirm(val level: ConfirmLevel) : Verdict
    data class Block(val reason: BlockReason) : Verdict
}

/**
 * Hard rules enforced in code, outside any language model. Text on screen or a model reply can
 * never relax them. Keyword matching is a safety net, not a proof; unknown cases lean to asking.
 */
class SafetyPolicy(private val ownPackage: String, private val userBlocked: Set<String> = emptySet()) {

    fun appBlock(packageName: String, label: String): BlockReason? {
        val id = packageName.lowercase()
        if (userBlocked.any { it.equals(id, ignoreCase = true) } || id in sensitivePackages) return BlockReason.SENSITIVE_APP
        if (id in guardedPackages) return BlockReason.SYSTEM_GUARD
        val parts = id.split('.', '_')
        val moneyId = parts.any { part ->
            idFragments.any { it in part } || part == "pay" || (part.endsWith("pay") && part != "gameplay")
        }
        val name = TextNorm.fold(label)
        val moneyName = labelFragments.any { it in name } || TextNorm.words(label).any { it == "pay" }
        return if (moneyId || moneyName) BlockReason.SENSITIVE_APP else null
    }

    fun screenBlock(screen: ScreenSnapshot): BlockReason? {
        appBlock(screen.packageName, screen.appLabel)?.let { return it }
        val paymentForm = screen.nodes.any { node ->
            node.role == Role.INPUT &&
                TextNorm.phrase("${node.label} ${node.viewId}").let { text -> cardMarkers.any { it in text } }
        }
        if (paymentForm) return BlockReason.PAYMENT_FORM
        if ("settings" in screen.packageName) {
            val critical = screen.nodes.any { node ->
                val text = TextNorm.phrase(node.label)
                criticalMarkers.any { it in text }
            }
            if (critical) return BlockReason.CRITICAL_SETTING
        }
        return null
    }

    fun evaluate(action: AgentAction.OnNode, target: ScreenNode, screen: ScreenSnapshot): Verdict {
        if (screen.packageName == ownPackage) return Verdict.Block(BlockReason.OWN_APP)
        screenBlock(screen)?.let { return Verdict.Block(it) }
        return when (action) {
            is AgentAction.TypeText ->
                if (target.password) Verdict.Block(BlockReason.PASSWORD_FIELD) else Verdict.Allow
            // Enter submits in many apps, so it is treated like a send button.
            is AgentAction.PressEnter ->
                if (target.password) Verdict.Block(BlockReason.PASSWORD_FIELD)
                else Verdict.Confirm(ConfirmLevel.MANUAL)
            is AgentAction.Tap, is AgentAction.LongPress -> tapVerdict(target)
        }
    }

    private fun tapVerdict(target: ScreenNode): Verdict {
        if (target.role == Role.INPUT) return Verdict.Allow
        val labelWords = TextNorm.words(target.label)
        val idWords = TextNorm.words(target.viewId.substringAfterLast('/'))
        // Long labels are content (a chat preview, an article), not a command button.
        val words = idWords + if (labelWords.size <= MAX_BUTTON_WORDS) labelWords else labelWords.take(2)
        return when {
            risk(words, strongExact, strongPrefix, strongArabic) -> Verdict.Confirm(ConfirmLevel.BIOMETRIC)
            risk(words, mildExact, mildPrefix, mildArabic) -> Verdict.Confirm(ConfirmLevel.MANUAL)
            // An unnamed button could be anything.
            labelWords.isEmpty() && idWords.isEmpty() -> Verdict.Confirm(ConfirmLevel.MANUAL)
            else -> Verdict.Allow
        }
    }

    private fun risk(
        words: List<String>,
        exact: Set<String>,
        prefixes: List<String>,
        arabic: List<String>,
    ): Boolean {
        val joined = words.joinToString("")
        return words.any { word ->
            word in exact || prefixes.any { word.startsWith(it) } || arabic.any { it in word }
        } || exact.any { it.length > 5 && it in joined }
    }

    private companion object {
        const val MAX_BUTTON_WORDS = 8

        val sensitivePackages = setOf(
            "com.google.android.apps.walletnfcrel",
            "com.google.android.apps.nbu.paisa.user",
            "com.samsung.android.spay",
            "com.paypal.android.p2pmobile",
            "com.eg.android.alipaygphone",
            "ru.sberbankmobile",
            "com.idamob.tinkoff.android",
            "ru.vtb24.mobilebanking.android",
            "ru.alfabank.mobile.android",
            "com.revolut.revolut",
            "com.binance.dev",
            "uz.dida.payme",
            "air.com.ssdsoftwaresolutions.clickuz",
            "com.x8bit.bitwarden",
            "com.lastpass.lpandroid",
            "com.agilebits.onepassword",
            "keepass2android.keepass2android",
            "com.google.android.apps.authenticator2",
            "com.azure.authenticator",
            "com.authy.authy",
        )
        val guardedPackages = setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller",
        )
        val idFragments = listOf("bank", "wallet", "payme", "paypal", "alipay", "crypto", "authenticator", "password")
        val labelFragments = listOf(
            "bank", "wallet", "payme", "paypal", "crypto", "authenticator", "password",
            "банк", "кошелек", "пароли", "بنك", "مصرف", "محفظه",
        )
        val cardMarkers = listOf(
            "cvv", "cvc", "card number", "cardnumber", "card num", "номер карты", "رقم البطاقه",
        )
        val criticalMarkers = listOf(
            "factory reset", "factory data reset", "erase all data", "device admin",
            "developer options", "сброс до заводских", "стереть все данные", "администраторы устройства",
            "для разработчиков", "اعاده ضبط المصنع", "مسح جميع البيانات", "مشرف الجهاز", "خيارات المطور",
        )

        // Money and destruction: fingerprint, face or screen lock.
        val strongExact = setOf(
            "pay", "buy", "purchase", "order", "checkout", "transfer", "withdraw", "donate",
            "subscribe", "delete", "erase", "reset", "wipe",
        )
        val strongPrefix = listOf(
            "оплат", "заплат", "купи", "куплю", "покуп", "заказ", "перевест", "перевед", "перевод",
            "удал", "стере", "сброс",
        )
        val strongArabic = listOf("دفع", "شراء", "اشتر", "تحويل", "حذف", "امسح", "طلب", "تبرع", "اشتراك")

        // Speaking for the user or changing access: one deliberate tap.
        val mildExact = setOf(
            "send", "post", "publish", "share", "tweet", "reply", "forward", "confirm", "call",
            "submit", "install", "uninstall", "remove", "block", "logout", "signout", "allow",
            "agree", "accept", "ok", "yes",
        )
        val mildPrefix = listOf(
            "отправ", "опубликов", "подели", "переслат", "перешл", "ответить", "подтвер", "позвон",
            "вызов", "вызват", "установ", "выйти", "заблокир", "разреш", "принять", "соглас",
        )
        val mildArabic = listOf(
            "ارسال", "ارسل", "نشر", "مشاركه", "تاكيد", "اتصال", "اتصل", "تثبيت", "خروج", "حظر", "سماح", "موافق",
        )
    }
}
