package com.voicecommand.app.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentRulesTest {

    private val policy = SafetyPolicy("com.voicecommand.app", setOf("org.private.diary"))
    private val manual = Verdict.Confirm(ConfirmLevel.MANUAL)
    private val strong = Verdict.Confirm(ConfirmLevel.BIOMETRIC)

    private fun button(label: String, viewId: String = "", id: Int = 1) =
        ScreenNode(id, Role.BUTTON, label, viewId, clickable = true)

    private fun screen(vararg nodes: ScreenNode, pkg: String = "org.telegram.messenger", app: String = "Telegram") =
        ScreenSnapshot(pkg, app, nodes.toList())

    private fun tap(node: ScreenNode, on: ScreenSnapshot = screen(node)) =
        policy.evaluate(AgentAction.Tap(node.id), node, on)

    @Test
    fun sensitiveAppsAreBlocked() {
        listOf(
            "ru.sberbankmobile" to "СберБанк", "uz.dida.payme" to "Payme", "com.example.mybank" to "X",
            "com.x8bit.bitwarden" to "Bitwarden", "a.b.c" to "Мой Банк", "a.b.d" to "بنك الراجحي",
            "org.private.diary" to "Diary", "com.google.android.permissioncontroller" to "Permissions",
            "com.eg.android.AlipayGphone" to "Alipay",
        ).forEach { (pkg, label) -> assertNotEquals(pkg, null, policy.appBlock(pkg, label)) }
        listOf(
            "org.telegram.messenger" to "Telegram", "com.instagram.android" to "Instagram",
            "com.android.chrome" to "Chrome", "com.android.settings" to "Settings",
            "com.google.android.youtube" to "YouTube",
        ).forEach { (pkg, label) -> assertNull(pkg, policy.appBlock(pkg, label)) }
    }

    @Test
    fun riskyButtonsNeedConfirmationInAllLanguages() {
        listOf("Send", "Отправить", "إرسال", "Call", "Опубликовать", "Share", "").forEach {
            assertEquals(it, manual, tap(button(it)))
        }
        listOf("Pay $20", "Купить", "Удалить чат", "حذف", "الدفع الآن", "Delete", "Place order").forEach {
            assertEquals(it, strong, tap(button(it)))
        }
        assertEquals(manual, tap(button("", "org.app:id/btn_send")))
        assertEquals(manual, tap(button("", "org.app:id/sendButton")))
        assertEquals(strong, tap(button("Log", "org.app:id/delete_all")))
        listOf("Search", "Настройки", "Chats", "الإعدادات").forEach {
            assertEquals(it, Verdict.Allow, tap(button(it)))
        }
    }

    @Test
    fun passwordsOwnScreenAndPaymentFormsAreBlocked() {
        val secret = ScreenNode(1, Role.INPUT, "Password", password = true)
        assertEquals(
            Verdict.Block(BlockReason.PASSWORD_FIELD),
            policy.evaluate(AgentAction.TypeText(1, "x"), secret, screen(secret)),
        )
        val allow = button("Allow")
        assertEquals(Verdict.Block(BlockReason.OWN_APP), tap(allow, screen(allow, pkg = "com.voicecommand.app")))
        val card = ScreenNode(2, Role.INPUT, "Card number")
        val next = button("Next")
        assertEquals(Verdict.Block(BlockReason.PAYMENT_FORM), tap(next, screen(next, card, pkg = "com.android.chrome", app = "Chrome")))
        val reset = ScreenNode(3, Role.TEXT, "Factory data reset")
        assertEquals(Verdict.Block(BlockReason.CRITICAL_SETTING), tap(next, screen(next, reset, pkg = "com.android.settings", app = "Settings")))
    }

    @Test
    fun enterAlwaysAsks() {
        val field = ScreenNode(1, Role.INPUT, "Message")
        assertEquals(manual, policy.evaluate(AgentAction.PressEnter(1), field, screen(field)))
    }

    @Test
    fun secretsAreMasked() {
        assertEquals("Card [hidden] ok", Redactor.redact("Card 8600 1234 5678 9012 ok"))
        assertEquals("Your code is [hidden]", Redactor.redact("Your code is 48213"))
        assertEquals("Ваш код: [hidden]", Redactor.redact("Ваш код: 4821"))
        assertEquals("[hidden]", Redactor.redact("123 456", sensitiveContext = true))
        assertEquals("Meet in 2026", Redactor.redact("Meet in 2026"))
    }

    @Test
    fun elementsAreRelocatedOnlyWhenUnambiguous() {
        val first = button("Delete", id = 1)
        val second = button("Delete", id = 2)
        val before = screen(first, second)
        assertEquals(7, screen(first.copy(id = 6), second.copy(id = 7)).locate(second, before)?.id)
        assertNull(screen(first).locate(second, before))
        val draft = ScreenNode(3, Role.INPUT, "Message", value = "hi")
        assertNotEquals(screen(draft).contextSignature(), screen(draft.copy(value = "bye")).contextSignature())
    }

    @Test
    fun offlineCommandsParseInThreeLanguages() {
        assertEquals(ScreenCommand.Open("Telegram"), OfflineCommandParser.parse("Open Telegram."))
        assertEquals(ScreenCommand.Open("телеграм"), OfflineCommandParser.parse("Пожалуйста открой телеграм"))
        assertEquals(ScreenCommand.Scroll(true), OfflineCommandParser.parse("مرر للأسفل"))
        assertEquals(ScreenCommand.Tap("Отправить"), OfflineCommandParser.parse("нажми на Отправить"))
        assertEquals(ScreenCommand.Type("Hello, Anna"), OfflineCommandParser.parse("type Hello, Anna"))
        assertEquals(ScreenCommand.ReadScreen, OfflineCommandParser.parse("اقرأ الشاشة"))
        assertEquals(ScreenCommand.Back, OfflineCommandParser.parse("go back please"))
        assertNull(OfflineCommandParser.parse("what is the weather"))
    }

    @Test
    fun spokenNamesResolve() {
        val apps = listOf(InstalledApp("Telegram", "org.telegram.messenger"), InstalledApp("Yandex Go", "ru.yandex.taxi"))
        assertEquals("org.telegram.messenger", AppMatcher.best("телеграм", apps)?.packageName)
        assertEquals("ru.yandex.taxi", AppMatcher.best("yandex", apps)?.packageName)
        assertNull(AppMatcher.best("gram", apps))
        assertEquals(2, screen(button("Resend code", id = 1), button("Send", id = 2)).findByName("send")?.id)
    }
}
