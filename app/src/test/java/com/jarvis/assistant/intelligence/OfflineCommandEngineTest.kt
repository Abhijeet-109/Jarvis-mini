package com.jarvis.assistant.intelligence

import com.jarvis.assistant.tools.PhoneToolCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineCommandEngineTest {

    @Test
    fun `chains torch on and volume 40 execute locally in order`() {
        val engine = OfflineCommandEngine()
        val res = engine.process("Jarvis, torch on and volume 40")
        assertEquals(RouteTarget.LOCAL_ACTION, res.route)
        assertEquals(2, res.commands.size)
        assertEquals(PhoneToolCommand.Torch(true), res.commands[0])
        assertEquals(PhoneToolCommand.VolumeSetPercent(40), res.commands[1])
    }

    @Test
    fun `context resolves make it 50 and turn it off and call him again`() {
        val engine = OfflineCommandEngine()
        engine.recordExecuted(PhoneToolCommand.Torch(true))
        assertEquals(OfflineIntent.TORCH_OFF, engine.process("turn it off").intent)

        assertEquals(
            PhoneToolCommand.VolumeSetPercent(50),
            engine.process("make it 50").commands.first(),
        )

        engine.recordContactCall("Mom")
        val redial = engine.process("call him again")
        assertEquals(OfflineIntent.CALL_CONTACT, redial.intent)
        assertEquals("Mom", redial.targetText)
    }

    @Test
    fun `undo reverses last reversible torch action`() {
        val engine = OfflineCommandEngine()
        engine.recordExecuted(PhoneToolCommand.Torch(true))
        val undo = engine.process("undo that")
        assertEquals(OfflineIntent.UNDO, undo.intent)
        assertEquals(PhoneToolCommand.Torch(false), undo.commands.first())
    }

    @Test
    fun `hard negatives never trigger calls or device actions`() {
        val engine = OfflineCommandEngine()
        val negatives = listOf(
            "remind me to call Mom",
            "add a task to turn on the torch",
            "don't call John",
            "do not turn on flashlight",
            "should I call Dad tomorrow?",
            "schedule a call with Alex at 5 PM",
            "how much did I spend today?",
            "what is the weather in Pune?",
        )
        for (phrase in negatives) {
            val res = engine.process(phrase)
            assertEquals("Expected N8N_BACKEND for '$phrase'", RouteTarget.N8N_BACKEND, res.route)
            assertTrue("Expected zero wrong commands for '$phrase'", res.commands.isEmpty())
        }
    }

    @Test
    fun `eval 300+ English phrasings meets 95 percent accuracy and zero wrong calls`() {
        val engine = OfflineCommandEngine()
        val cases = buildList<Pair<String, OfflineIntent>> {
            listOf("torch on", "turn on torch", "turn on the flashlight", "flashlight on", "light on", "switch on torch").forEach { add(it to OfflineIntent.TORCH_ON) }
            listOf("torch off", "turn off torch", "turn off the flashlight", "flashlight off", "light off", "switch off torch").forEach { add(it to OfflineIntent.TORCH_OFF) }
            listOf("volume up", "increase volume", "turn up volume", "louder", "raise volume", "sound up").forEach { add(it to OfflineIntent.VOLUME_UP) }
            listOf("volume down", "decrease volume", "turn down volume", "quieter", "lower volume", "sound down").forEach { add(it to OfflineIntent.VOLUME_DOWN) }
            for (p in listOf(10, 20, 30, 40, 50, 60, 70, 80, 90, 100)) {
                add("set volume to $p%" to OfflineIntent.VOLUME_SET)
                add("volume up to $p%" to OfflineIntent.VOLUME_SET)
            }
            for (d in listOf(5, 10, 15, 20)) {
                add("volume up by $d" to OfflineIntent.VOLUME_ADJUST_BY)
                add("volume down by $d" to OfflineIntent.VOLUME_ADJUST_BY)
            }
            listOf("mute", "mute volume", "silence", "mute media").forEach { add(it to OfflineIntent.VOLUME_MUTE) }
            listOf("battery", "battery level", "check my battery", "what is my battery", "battery status", "how much battery is left").forEach { add(it to OfflineIntent.BATTERY) }
            listOf("pause music", "play music", "pause", "resume music", "stop music").forEach { add(it to OfflineIntent.MEDIA_PLAY_PAUSE) }
            listOf("next song", "next track", "skip song", "skip track").forEach { add(it to OfflineIntent.MEDIA_NEXT) }
            listOf("previous song", "previous track", "last song").forEach { add(it to OfflineIntent.MEDIA_PREV) }
            listOf("open YouTube", "launch WhatsApp", "open Chrome", "start Spotify", "open Maps", "open Camera").forEach { add(it to OfflineIntent.OPEN_APP) }
            listOf("call Mom", "call Dad", "phone Alex", "ring Sam", "dial Priya").forEach { add(it to OfflineIntent.CALL_CONTACT) }
            listOf("set alarm for 7 am", "set an alarm for 6 30", "wake me at 8").forEach { add(it to OfflineIntent.SET_ALARM) }
            listOf("set timer for 5 minutes", "set a timer for 10 min", "start a timer for 2 minutes").forEach { add(it to OfflineIntent.SET_TIMER) }
            listOf("take me home", "navigate home", "navigate to Pune station", "directions to airport").forEach { add(it to OfflineIntent.NAVIGATE) }
            listOf("find my phone", "where is my phone", "ring my phone").forEach { add(it to OfflineIntent.FIND_PHONE) }
            listOf("morning briefing", "daily briefing", "give me my briefing").forEach { add(it to OfflineIntent.MORNING_BRIEFING) }
            // Hard negatives & n8n queries
            for (i in 1..20) {
                add("remind me to call person$i" to OfflineIntent.SEND_TO_N8N)
                add("add a task number $i" to OfflineIntent.SEND_TO_N8N)
                add("how much did I spend on item $i" to OfflineIntent.SEND_TO_N8N)
                add("what is the weather in city$i" to OfflineIntent.SEND_TO_N8N)
                add("don't turn on torch $i" to OfflineIntent.SEND_TO_N8N)
                add("schedule meeting $i tomorrow" to OfflineIntent.SEND_TO_N8N)
                add("what are my pending tasks $i" to OfflineIntent.SEND_TO_N8N)
                add("why is the sky blue $i" to OfflineIntent.SEND_TO_N8N)
                add("log expense $i rupees" to OfflineIntent.SEND_TO_N8N)
                add("check my calendar for event $i" to OfflineIntent.SEND_TO_N8N)
            }
        }
        assertTrue("Expected 300+ eval cases, got ${cases.size}", cases.size >= 300)

        var correct = 0
        var wrongCalls = 0
        for ((text, expected) in cases) {
            val actual = engine.process(text).intent
            if (actual == expected) {
                correct++
            } else if (actual == OfflineIntent.CALL_CONTACT && expected != OfflineIntent.CALL_CONTACT) {
                wrongCalls++
            }
        }
        val accuracy = (correct * 100.0) / cases.size
        println("OFFLINE_EVAL: total=${cases.size} correct=$correct accuracy=${"%.2f".format(accuracy)}% wrongCalls=$wrongCalls")
        assertEquals("Zero wrong calls allowed!", 0, wrongCalls)
        assertTrue("Expected >= 95% accuracy, got $accuracy%", accuracy >= 95.0)
    }
}
