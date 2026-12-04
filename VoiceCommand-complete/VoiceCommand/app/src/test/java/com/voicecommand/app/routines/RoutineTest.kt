package com.voicecommand.app.routines

import com.voicecommand.app.agent.ActionResult
import com.voicecommand.app.agent.AgentAction
import com.voicecommand.app.agent.AppFinder
import com.voicecommand.app.agent.InstalledApp
import com.voicecommand.app.agent.Observation
import com.voicecommand.app.agent.Role
import com.voicecommand.app.agent.ScreenNode
import com.voicecommand.app.agent.ScreenPort
import com.voicecommand.app.agent.ScreenSnapshot
import com.voicecommand.app.core.AppLanguage
import com.voicecommand.app.voice.CommandHandler
import com.voicecommand.app.voice.CommandReply
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineTest {

    private class Phone : RoutineDevice, ScreenPort {
        val log = mutableListOf<String>()
        var wifi = true
        var locked = false
        var sms = SmsResult.SENT
        override fun serviceReady() = true
        override fun isLocked() = locked
        override suspend fun openLink(uri: String): ActionResult {
            log += "link"
            return ActionResult.Done
        }
        override fun wifiOn() = wifi
        override fun openWifiPanel(): Boolean {
            log += "panel"
            return true
        }
        override suspend fun sendSms(number: String, text: String): SmsResult {
            log += "sms $number $text"
            return sms
        }
        override suspend fun observe(): Observation = Observation.Screen(
            ScreenSnapshot("com.android.settings", "Settings", listOf(ScreenNode(4, Role.TOGGLE, "Wi-Fi", checked = wifi))),
        )
        override suspend fun perform(action: AgentAction): ActionResult {
            log += action.javaClass.simpleName
            if (action == AgentAction.Tap(4)) wifi = !wifi
            return ActionResult.Done
        }
    }

    private val apps = AppFinder { InstalledApp(it, "org.example") }

    private fun run(phone: Phone, script: String, commandOk: Boolean = true): CommandReply = runBlocking {
        val commands = CommandHandler { text, language ->
            phone.log += "do $text"
            CommandReply("result", language, commandOk)
        }
        RoutineRunner(phone, phone, apps, commands) {}
            .run(Routine(name = "Home", phrases = "", script = script), AppLanguage.ENGLISH)
    }

    @Test
    fun parsesStepsAndReportsBadLines() {
        val ok = RoutineScript.parse("# note\nwifi OFF\n\nsms +998 90 123-45-67: Hi: there\nwait 3") as Parsed.Ok
        assertEquals(Step.Sms("+998 90 123-45-67", "Hi: there"), ok.steps[1])
        assertEquals(Parsed.Error(2), RoutineScript.parse("say hi\nwait 99"))
        assertEquals(Parsed.Error(1), RoutineScript.parse("link intent://x"))
        assertEquals(Parsed.Error(1), RoutineScript.parse("link file:///sdcard/a"))
        assertEquals(Parsed.Error(1), RoutineScript.parse("sms Mom: hi"))
        assertEquals(Parsed.Error(0), RoutineScript.parse(" \n"))
        assertTrue(RoutineScript.parse("link https://example.com") is Parsed.Ok)
    }

    @Test
    fun matchesPhraseNameAndPrefixOnly() {
        val list = listOf(Routine(1, "Evening", "I'm heading home\nЕду домой", "say x"))
        assertEquals(1L, RoutineMatcher.find("i'm heading home.", list)?.id)
        assertEquals(1L, RoutineMatcher.find("run evening", list)?.id)
        assertEquals(1L, RoutineMatcher.find("еду домой", list)?.id)
        assertNull(RoutineMatcher.find("evening news", list))
        assertNull(RoutineMatcher.find("evening", list.map { it.copy(enabled = false) }))
    }

    @Test
    fun runsStepsInOrderIncludingWifiSwitch() {
        val phone = Phone()
        val reply = run(phone, "wifi off\nopen Maps\ndo scroll down\nsms +123456: hi")
        assertTrue(reply.ok)
        assertFalse(phone.wifi)
        assertEquals(listOf("panel", "Tap", "Back", "OpenApp", "do scroll down", "sms +123456 hi"), phone.log)
    }

    @Test
    fun stopsAtRefusalFailureOrLock() {
        val declined = Phone().apply { sms = SmsResult.DECLINED }
        assertFalse(run(declined, "sms +123456: hi\nopen Maps").ok)
        assertEquals(1, declined.log.size)

        val failing = Phone()
        assertTrue(run(failing, "do x\nopen Maps", commandOk = false).text.startsWith("Stopped at step 1"))
        assertEquals(listOf("do x"), failing.log)

        val locked = Phone().apply { locked = true }
        assertFalse(run(locked, "open Maps").ok)
        assertTrue(locked.log.isEmpty())
    }
}
