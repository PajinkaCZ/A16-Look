package cz.pajinka.a16look

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandsTest {
    @Test fun paletteContainsColorAndStyle() {
        val c = Commands.palette("6750A4", "EXPRESSIVE")
        assertTrue(c.contains("system_palette\":\"6750A4\""))
        assertTrue(c.contains("theme_style\":\"EXPRESSIVE\""))
    }

    @Test fun parseStateReadsTiles() {
        val s = Commands.parseState("wifi=1\nbt=0\ndnd=2\nair=null\nnight=Night mode: yes\njunk")
        assertEquals(mapOf("wifi" to true, "bt" to false, "dnd" to true, "air" to false, "night" to true), s)
    }

    @Test(expected = IllegalArgumentException::class)
    fun grantRejectsInjection() { Commands.grantOverlay("a; rm -rf /") }

    @Test(expected = IllegalArgumentException::class)
    fun paletteRejectsInjection() { Commands.palette("'; rm -rf /", "EXPRESSIVE") }

    @Test fun iconShapeEnablesExactlyOne() {
        val c = Commands.iconShape("squircle")
        assertEquals(1, Regex("cmd overlay enable").findAll(c).count())
        assertEquals(Commands.iconShapes.size - 1, Regex("cmd overlay disable").findAll(c).count())
    }
}
