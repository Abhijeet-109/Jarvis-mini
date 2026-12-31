package com.jarvis.assistant.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class TemplatePlaceholderFillerTest {
    @Test
    fun replacesAllKnownPlaceholders() {
        val out = TemplatePlaceholderFiller.fill(
            template = "It's {time} on {date}. Battery {battery}, RAM {ram}, Storage {storage}.",
            time = "12:45 AM",
            date = "Thursday, 31 December",
            battery = "82 percent",
            ram = "1.4 GB free",
            storage = "12.8 GB free",
        )
        assertEquals(
            "It's 12:45 AM on Thursday, 31 December. Battery 82 percent, RAM 1.4 GB free, Storage 12.8 GB free.",
            out,
        )
    }

    @Test
    fun leavesNormalTextUntouched() {
        val plain = "Torch turned on, sir."
        assertEquals(plain, TemplatePlaceholderFiller.fill(plain, "1:00 PM", "Monday"))
    }
}
