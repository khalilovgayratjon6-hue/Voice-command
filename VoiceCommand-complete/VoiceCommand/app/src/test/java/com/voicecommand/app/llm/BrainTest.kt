package com.voicecommand.app.llm

import com.voicecommand.app.agent.ActionResult
import com.voicecommand.app.agent.AgentAction
import com.voicecommand.app.agent.AppFinder
import com.voicecommand.app.agent.AppMatcher
import com.voicecommand.app.agent.ScreenCommandHandler
import com.voicecommand.app.core.AppLanguage
import com.voicecommand.app.core.LlmProvider
import com.voicecommand.app.core.VoiceSettings
import com.voicecommand.app.agent.BlockReason
import com.voicecommand.app.agent.InstalledApp
import com.voicecommand.app.agent.Observation
import com.voicecommand.app.agent.Role
import com.voicecommand.app.agent.ScreenNode
import com.voicecommand.app.agent.ScreenPort
import com.voicecommand.app.agent.ScreenSnapshot
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainTest {

    private class FakeHttp(vararg replies: HttpReply) : HttpPost {
        private val queue = ArrayDeque(replies.toList())
        val bodies = mutableListOf<String>()
        override suspend fun post(url: String, headers: Map<String, String>, body: String): HttpReply {
            bodies += body
            return queue.removeFirst()
        }
    }

    private class FakeScreen(private val result: ActionResult = ActionResult.Done) : ScreenPort {
        val actions = mutableListOf<AgentAction>()
        override suspend fun observe(): Observation = Observation.Screen(
            ScreenSnapshot("org.chat", "Chat", listOf(ScreenNode(1, Role.BUTTON, "Send", clickable = true))),
        )
        override suspend fun perform(action: AgentAction): ActionResult {
            actions += action
            return result
        }
    }

    private class Script(private vararg val turns: LlmTurn) : LlmChat {
        var next = 0
        val outputs = mutableListOf<List<ToolOutput>>()
        override suspend fun start(userMessage: String) = turns[next++]
        override suspend fun respond(outputs: List<ToolOutput>): LlmTurn {
            this.outputs += outputs
            return turns[minOf(next++, turns.lastIndex)]
        }
    }

    private val noApps = AppFinder { null as InstalledApp? }
    private fun call(name: String, vararg args: Pair<String, Any>) = ToolCall(
        "c", name,
        JsonObject(args.associate { (k, v) -> k to if (v is Int) JsonPrimitive(v) else JsonPrimitive(v.toString()) }),
    )
    private fun turn(vararg calls: ToolCall) = LlmTurn(null, calls.toList())
    private val finished = LlmTurn("All done", emptyList())

    private fun run(screen: ScreenPort, chat: LlmChat) =
        runBlocking { TaskRunner(screen, noApps, 4_000, 0).run("do it", chat) }

    @Test
    fun taskReadsActsAndAnswers() {
        val screen = FakeScreen()
        val chat = Script(turn(call("read_screen")), turn(call("tap", "id" to 1)), finished)
        assertEquals(TaskOutcome.Answer("All done"), run(screen, chat))
        assertEquals(listOf<AgentAction>(AgentAction.Tap(1)), screen.actions)
        assertTrue(chat.outputs[0][0].content.contains("<screen_content>"))
    }

    @Test
    fun refusalOrBlockEndsTheTask() {
        listOf(ActionResult.Declined, ActionResult.Blocked(BlockReason.SENSITIVE_APP)).forEach { result ->
            val screen = FakeScreen(result)
            val chat = Script(turn(call("read_screen")), turn(call("tap", "id" to 1)), turn(call("tap", "id" to 1)))
            assertEquals(TaskOutcome.Refused(result), run(screen, chat))
            assertEquals(1, screen.actions.size)
        }
    }

    @Test
    fun inventedIdsAndExtraCallsDoNothing() {
        val screen = FakeScreen()
        val chat = Script(
            turn(call("tap", "id" to 1)),
            turn(call("read_screen"), call("tap", "id" to 1)),
            turn(call("tap", "id" to 99)),
            finished,
        )
        run(screen, chat)
        assertTrue(screen.actions.isEmpty())
        assertEquals(2, chat.outputs[1].size)
    }

    @Test
    fun loopsAreCut() {
        val screen = FakeScreen()
        val chat = Script(turn(call("go_back")))
        assertEquals(TaskOutcome.GaveUp, run(screen, chat))
        assertEquals(2, screen.actions.size)
    }

    @Test
    fun geminiReplaysSignaturesAndDropsOldScreens() = runBlocking {
        val reply = HttpReply(
            200,
            """{"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"id":"f1","name":"read_screen","args":{}},"thoughtSignature":"SIG"}]}}]}""",
        )
        val http = FakeHttp(reply, reply, reply)
        val chat = GeminiChat(http, "https://x/", "k", "models/gemini-3.8-flash", "sys", Tools.all)
        val first = chat.start("hi").calls.single()
        chat.respond(listOf(ToolOutput(first, "FIRST-SCREEN", true)))
        chat.respond(listOf(ToolOutput(first, "SECOND-SCREEN", true)))
        val last = http.bodies.last()
        assertTrue("\"thoughtSignature\":\"SIG\"" in last)
        assertTrue("\"id\":\"f1\"" in last)
        assertTrue("SECOND-SCREEN" in last)
        assertFalse("FIRST-SCREEN" in last)
        assertFalse("temperature" in last)
    }

    @Test
    fun groqUsesToolCallIds() = runBlocking {
        val http = FakeHttp(
            HttpReply(200, """{"choices":[{"message":{"content":null,"reasoning":"r","tool_calls":[{"id":"t1","type":"function","function":{"name":"tap","arguments":"{\"id\":3}"}}]}}]}"""),
            HttpReply(200, """{"choices":[{"message":{"content":"ok"}}]}"""),
        )
        val chat = GroqChat(http, "https://x/", "k", "m", "sys", Tools.all)
        val call = chat.start("hi").calls.single()
        assertEquals("3", call.args["id"].toString())
        assertEquals("ok", chat.respond(listOf(ToolOutput(call, "done"))).text)
        assertTrue("\"tool_call_id\":\"t1\"" in http.bodies.last())
        assertFalse("reasoning" in http.bodies.last())
    }

    @Test
    fun routingKeepsSimpleCommandsLocalAndCloudOptIn() = runBlocking {
        val screen = FakeScreen()
        val http = FakeHttp(HttpReply(200, """{"choices":[{"message":{"content":"Summary"}}]}"""))
        var settings = VoiceSettings(provider = LlmProvider.GROQ)
        var key: String? = "k"
        val telegram = InstalledApp("Telegram", "org.telegram.messenger")
        val apps = AppFinder { AppMatcher.best(it, listOf(telegram)) }
        val brain = BrainCommandHandler(
            ScreenCommandHandler(screen, apps), screen, apps, http, { settings }, { key }, { true },
        )
        suspend fun say(text: String) = brain.handle(text, AppLanguage.ENGLISH).text

        say("summarize this page")
        assertTrue(http.bodies.isEmpty())
        settings = settings.copy(cloudEnabled = true)
        say("go back")
        say("open telegram")
        assertTrue(http.bodies.isEmpty())
        key = null
        say("go home")
        say("summarize this page")
        assertTrue(http.bodies.isEmpty())
        key = "k"
        assertEquals("Summary", say("open telegram and send hi to Ali"))
        assertEquals(1, http.bodies.size)
    }

    @Test
    fun httpFailuresMapToClearErrors() = runBlocking {
        listOf(401 to LlmError.BAD_KEY, 404 to LlmError.MODEL_MISSING, 429 to LlmError.RATE_LIMIT).forEach { (code, expected) ->
            val chat = GroqChat(FakeHttp(HttpReply(code, "{}")), "https://x/", "k", "m", "s", Tools.all)
            val error = try { chat.start("hi"); null } catch (e: LlmException) { e.error }
            assertEquals(expected, error)
        }
    }
}
