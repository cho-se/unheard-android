package com.chose.unheard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomThemeTest {

    @Test
    fun readsTheExampleOfTheGuideOutOfAChatAnswer() {
        val theme = CustomTheme.parse("Claro, aquí tienes:\n```json\n" + example() + "\n```\n¡Disfrútalo!")!!
        assertEquals("Neon Rain", theme.name)
        assertEquals(AppThemeStyle.EXPRESIVO, theme.base)
        assertEquals("#FF7AB8", ThemeColors.hex(theme.accent))
        // The example follows its own rules, so nothing in it needs a correction.
        assertEquals("#0B0A12", ThemeColors.hex(theme.background))
        assertEquals("#25212F", ThemeColors.hex(theme.surfaceHigh))
        assertEquals("#C3B5C4", ThemeColors.hex(theme.textSecondary))
        assertEquals("#2A0718", ThemeColors.hex(theme.onAccent))
    }

    @Test
    fun survivesBeingSharedAndImported() {
        val theme = CustomTheme.parse(example())!!
        assertEquals(theme, CustomTheme.parse(theme.toJson()))
        assertEquals(listOf(theme), CustomTheme.listFromJson(CustomTheme.listToJson(listOf(theme))))
    }

    @Test
    fun repairsColoursThatCannotBeRead() {
        val theme = CustomTheme.parse(
            """{"name":"x","corners":99,"font":"comic","colors":{"background":"#FFFFFF","surface":"#EEEEEE",
               "surface_high":"#DDDDDD","accent":"#000000","on_accent":"#000000","text":"#111111","text_secondary":"#222222"}}"""
        )!!
        assertTrue(ThemeColors.luminance(theme.background) <= 0.06)
        assertTrue(ThemeColors.contrast(theme.text, theme.surfaceHigh) >= 4.5)
        assertTrue(ThemeColors.contrast(theme.textSecondary, theme.surface) >= 4.5)
        assertTrue(ThemeColors.contrast(theme.accent, theme.background) >= 3.0)
        assertTrue(ThemeColors.contrast(theme.onAccent, theme.accent) >= 4.5)
        assertEquals(1.4f, theme.corners)
        assertEquals(FontChoice.SANS, theme.font)
        assertEquals("Unheard", theme.name)
        assertEquals(theme, CustomTheme.parse(theme.toJson()))
    }

    @Test
    fun refusesWhatIsNotATheme() {
        listOf("", "hola", "{}", "{\"colors\":{}}", "{\"colors\":{\"background\":\"rojo\",\"accent\":\"#FFF\"}}", "}{").forEach {
            assertNull(it, CustomTheme.parse(it))
        }
    }

    private fun example(): String {
        val guide = CustomTheme.FORMAT_GUIDE
        return guide.substring(guide.indexOf('{'), guide.indexOf("What each field does"))
    }
}
