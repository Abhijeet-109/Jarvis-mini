package com.jarvis.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalCommandRouterTest {

    @Test
    fun routesDirectPhoneActionsLocally() {
        assertEquals(PhoneToolCommand.Torch(true), LocalCommandRouter.route("Turn on the torch"))
        assertEquals(PhoneToolCommand.Torch(false), LocalCommandRouter.route("Jarvis, flashlight off please"))
        assertEquals(PhoneToolCommand.VolumeUp, LocalCommandRouter.route("volume up"))
        assertEquals(PhoneToolCommand.VolumeDown, LocalCommandRouter.route("turn down the volume"))
        assertEquals(PhoneToolCommand.VolumeSetPercent(60), LocalCommandRouter.route("set volume to 60%"))
        assertEquals(PhoneToolCommand.VolumeSetPercent(70), LocalCommandRouter.route("volume up to 70%"))
        assertEquals(PhoneToolCommand.VolumeSetPercent(30), LocalCommandRouter.route("volume down to 30"))
        assertEquals(PhoneToolCommand.VolumeAdjustBy(10), LocalCommandRouter.route("volume up by 10"))
        assertEquals(PhoneToolCommand.VolumeAdjustBy(-15), LocalCommandRouter.route("volume down by 15%"))
        assertEquals(PhoneToolCommand.VolumeMute, LocalCommandRouter.route("mute"))
        assertEquals(PhoneToolCommand.BatteryLevel, LocalCommandRouter.route("what is my battery"))
        assertEquals(PhoneToolCommand.MediaPlayPause, LocalCommandRouter.route("pause music"))
        assertEquals(PhoneToolCommand.MediaNext, LocalCommandRouter.route("next song"))
        assertEquals(PhoneToolCommand.MediaPrevious, LocalCommandRouter.route("previous track"))
        assertEquals(PhoneToolCommand.OpenApp("youtube"), LocalCommandRouter.route("open YouTube"))
    }

    @Test
    fun neverInterceptsTasksRemindersQuestionsOrN8nQueries() {
        assertNull(LocalCommandRouter.route("Remind me to turn on the torch"))
        assertNull(LocalCommandRouter.route("Add a task to open YouTube tomorrow"))
        assertNull(LocalCommandRouter.route("Open my tasks"))
        assertNull(LocalCommandRouter.route("Open calendar"))
        assertNull(LocalCommandRouter.route("How much did I spend today?"))
        assertNull(LocalCommandRouter.route("What is the weather in Pune?"))
        assertNull(LocalCommandRouter.route("Schedule a meeting at 5 PM"))
    }
}
