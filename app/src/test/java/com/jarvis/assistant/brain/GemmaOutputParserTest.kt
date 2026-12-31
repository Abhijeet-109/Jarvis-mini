package com.jarvis.assistant.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GemmaOutputParserTest {

    @Test
    fun normalizesRecordScreenStartAndStop() {
        val start = GemmaOutputParser.parse("record_screen(start) | Screen recording started, sir.")
        assertEquals("record_screen", start.actions.first().tool)
        assertEquals("on", start.actions.first().args["state"])

        val stop = GemmaOutputParser.parse("record_screen(stop) | Recording stopped, sir.")
        assertEquals("off", stop.actions.first().args["state"])
    }

    @Test
    fun normalizesJarvisProtocolAlias() {
        val lock = GemmaOutputParser.parse("jarvis_protocol(lock)")
        assertEquals("run_protocol", lock.actions.first().tool)
        assertEquals("lockdown", lock.actions.first().args["protocol"])

        val study = GemmaOutputParser.parse("jarvis_protocol(study) | Study mode active, sir.")
        assertEquals("run_protocol", study.actions.first().tool)
        assertEquals("study", study.actions.first().args["protocol"])
    }

    @Test
    fun syncsSpeakerAndWhatsappOnCallContact() {
        val sp = GemmaOutputParser.parse(
            rawModelText = "call_contact(Mom,false) | Confirm calling Mom on speaker, sir.",
            userCommand = "Call Mom on speaker",
        )
        assertEquals(true, sp.actions.first().args["speaker"])

        val wa = GemmaOutputParser.parse(
            rawModelText = "call_contact(Rahul,false) | Confirm calling Rahul on WhatsApp, sir.",
            userCommand = "Call Rahul on WhatsApp",
        )
        assertEquals("whatsapp", wa.actions.first().args["channel"])
    }

    @Test
    fun converts12HourAlarmTo24Hour() {
        val pm = GemmaOutputParser.parse("alarm_action(set,3:15 PM) | Alarm set, sir.")
        assertEquals("15:15", pm.actions.first().args["value"])

        val am = GemmaOutputParser.parse("alarm_action(set,6:30 AM) | Alarm set, sir.")
        assertEquals("06:30", am.actions.first().args["value"])

        val mid = GemmaOutputParser.parse("alarm_action(set,12:05 AM) | Alarm set, sir.")
        assertEquals("00:05", mid.actions.first().args["value"])
    }

    @Test
    fun handlesDashSeparatorAndBareLines() {
        val dash = GemmaOutputParser.parse("nav_action(home) - Going to home screen, sir.")
        assertEquals("nav_action", dash.actions.first().tool)
        assertEquals("Going to home screen, sir.", dash.reply)

        val bare = GemmaOutputParser.parse("find_phone")
        assertEquals("find_phone", bare.actions.first().tool)
        assertEquals("", bare.reply)

        val ign = GemmaOutputParser.parse("ignore | should be blank")
        assertTrue(ign.isIgnore)
        assertEquals("", ign.reply)
    }

    @Test
    fun policyGateStillBlocksUpiAppFromParsedOutput() {
        val parsed = GemmaOutputParser.parse("open_app(Google Pay) | Opening Google Pay, sir.")
        val decision = PolicyGate().evaluate(parsed.actions.first(), isDeviceLocked = false)
        assertTrue(decision is PolicyDecision.Deny)
    }
}
