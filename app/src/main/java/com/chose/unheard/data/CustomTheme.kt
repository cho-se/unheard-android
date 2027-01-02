package com.chose.unheard.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow

/** Colour arithmetic over `0xAARRGGBB` ints, without Android types so it can run anywhere. */
internal object ThemeColors {
    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    private fun channel(color: Int, shift: Int): Int = (color ushr shift) and 0xFF

    fun parse(raw: String?): Int? {
        val hex = raw?.trim()?.removePrefix("#") ?: return null
        val full = when (hex.length) {
            3 -> hex.map { "$it$it" }.joinToString("")
            6 -> hex
            8 -> hex.takeLast(6)
            else -> return null
        }
        return full.toIntOrNull(16)?.or(BLACK)
    }

    fun hex(color: Int): String = "#%06X".format(color and 0xFFFFFF)

    fun mix(from: Int, to: Int, amount: Float): Int {
        fun part(shift: Int): Int {
            val a = channel(from, shift)
            return (a + (channel(to, shift) - a) * amount).toInt().coerceIn(0, 255) shl shift
        }
        return BLACK or part(16) or part(8) or part(0)
    }

    fun luminance(color: Int): Double {
        fun part(shift: Int): Double {
            val v = channel(color, shift) / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
    }

    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Darkens a colour until it is at most [limit] bright. */
    fun darkenTo(color: Int, limit: Double): Int {
        var c = color
        while (luminance(c) > limit) c = mix(c, BLACK, 0.12f)
        return c
    }

    /** Lightens a colour until it can be read over [behind]. */
    fun lightenOver(color: Int, behind: Int, ratio: Double): Int {
        var c = color
        repeat(40) {
            if (contrast(c, behind) >= ratio) return c
            c = mix(c, WHITE, 0.12f)
        }
        return WHITE
    }

    fun readableOn(fill: Int, wanted: Int): Int = when {
        contrast(wanted, fill) >= 4.5 -> wanted
        contrast(BLACK, fill) >= contrast(WHITE, fill) -> BLACK
        else -> WHITE
    }
}

/**
 * A theme made by a person or an AI, shared as a small JSON text. It dresses one of the three built-in
 * styles, so it can change how the app looks but never how it is laid out.
 */
@Immutable
data class CustomTheme(
    val name: String,
    val base: AppThemeStyle,
    val background: Int,
    val surface: Int,
    val surfaceHigh: Int,
    val accent: Int,
    val onAccent: Int,
    val text: Int,
    val textSecondary: Int,
    val border: Int,
    val corners: Float,
    val font: FontChoice,
    val accentFromSong: Boolean,
    val cover: CoverShape,
    val slider: SliderStyle,
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("unheard_theme", 1)
        put("name", name)
        put("base", base.storageKey)
        put("colors", JSONObject().apply {
            put("background", ThemeColors.hex(background))
            put("surface", ThemeColors.hex(surface))
            put("surface_high", ThemeColors.hex(surfaceHigh))
            put("accent", ThemeColors.hex(accent))
            put("on_accent", ThemeColors.hex(onAccent))
            put("text", ThemeColors.hex(text))
            put("text_secondary", ThemeColors.hex(textSecondary))
            put("border", ThemeColors.hex(border))
        })
        put("corners", Math.round(corners * 100f) / 100.0)
        put("font", font.name.lowercase())
        put("accent_from_song", accentFromSong)
        put("player", JSONObject().apply {
            put("cover", cover.name.lowercase())
            put("slider", slider.name.lowercase())
        })
    }

    fun toJson(): String = toJsonObject().toString(2)

    companion object {
        private const val MAX_INPUT = 20_000

        /**
         * Reads a theme out of any text that contains one, such as a whole chat answer with its code block.
         * Returns `null` when there is no theme in it. Colours that would make the app unreadable are corrected.
         */
        fun parse(raw: String): CustomTheme? {
            val input = raw.take(MAX_INPUT)
            val from = input.indexOf('{')
            val until = input.lastIndexOf('}')
            if (from < 0 || until <= from) return null
            val json = runCatching { JSONObject(input.substring(from, until + 1)) }.getOrNull() ?: return null
            return fromJson(json)
        }

        fun fromJson(json: JSONObject): CustomTheme? {
            val colors = json.optJSONObject("colors") ?: return null
            fun color(key: String): Int? = ThemeColors.parse(colors.optString(key))
            val background = ThemeColors.darkenTo(color("background") ?: return null, 0.06)
            val wantedAccent = color("accent") ?: return null

            // The app is dark everywhere: white system icons, lyrics over the cover. Light surfaces become dark ones.
            val white = 0xFFFFFFFF.toInt()
            val surface = ThemeColors.darkenTo(color("surface") ?: ThemeColors.mix(background, white, 0.06f), 0.10)
            val surfaceHigh = ThemeColors.darkenTo(color("surface_high") ?: ThemeColors.mix(surface, white, 0.10f), 0.15)
            val accent = ThemeColors.lightenOver(wantedAccent, background, 3.0)
            val text = ThemeColors.lightenOver(color("text") ?: white, surfaceHigh, 4.5)
            val player = json.optJSONObject("player")
            val corners = json.optDouble("corners", 1.0).takeUnless { it.isNaN() } ?: 1.0

            return CustomTheme(
                name = cleanName(json.optString("name")),
                base = AppThemeStyle.fromKey(json.optString("base")),
                background = background,
                surface = surface,
                surfaceHigh = surfaceHigh,
                accent = accent,
                onAccent = ThemeColors.readableOn(accent, color("on_accent") ?: background),
                text = text,
                textSecondary = ThemeColors.lightenOver(
                    color("text_secondary") ?: ThemeColors.mix(text, surface, 0.3f), surface, 4.5
                ),
                border = color("border") ?: ThemeColors.mix(surfaceHigh, white, 0.10f),
                corners = corners.toFloat().coerceIn(0f, 1.4f),
                font = pick(json.optString("font"), FontChoice.SANS),
                accentFromSong = json.optBoolean("accent_from_song", false),
                cover = pick(player?.optString("cover"), CoverShape.AUTO),
                slider = pick(player?.optString("slider"), SliderStyle.AUTO),
            )
        }

        fun cleanName(raw: String): String =
            raw.map { if (it.isISOControl() || it.isWhitespace()) ' ' else it }.joinToString("")
                .split(' ').filter { it.isNotEmpty() }.joinToString(" ")
                .take(32).trim().takeIf { it.length >= 2 } ?: "Unheard"

        fun listFromJson(raw: String?): List<CustomTheme> {
            val array = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
            return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::fromJson) }
        }

        fun listToJson(themes: List<CustomTheme>): String =
            JSONArray().apply { themes.forEach { put(it.toJsonObject()) } }.toString()

        private inline fun <reified T : Enum<T>> pick(raw: String?, default: T): T =
            enumValues<T>().firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: default

        /** Everything an AI needs to know to write a valid theme. Used by the app and by "copy the prompt". */
        val FORMAT_GUIDE: String = """
            You design themes for Unheard, a dark music player for Android. A theme is one JSON object with exactly this shape:

            {
              "unheard_theme": 1,
              "name": "Neon Rain",
              "base": "expresivo",
              "colors": {
                "background": "#0B0A12",
                "surface": "#16141F",
                "surface_high": "#25212F",
                "accent": "#FF7AB8",
                "on_accent": "#2A0718",
                "text": "#FBF4FA",
                "text_secondary": "#C3B5C4",
                "border": "#3A3346"
              },
              "corners": 1.0,
              "font": "sans",
              "accent_from_song": false,
              "player": { "cover": "auto", "slider": "auto" }
            }

            What each field does:
            - name: 2 to 32 characters.
            - base: the style the theme dresses. "simple" is flat with thin lines, the cover bleeds into the page and controls are quiet. "expresivo" uses large rounded blocks and bouncy buttons. "liquid_glass" uses translucent floating panels.
            - colors.background: the whole screen. Must be very dark, because the app is always dark.
            - colors.surface: cards and lists. A little lighter than background.
            - colors.surface_high: selected cards, chips and the mini player. A little lighter than surface.
            - colors.accent: play button, progress bar, active items. The colour people will remember. Bright enough to stand out on background.
            - colors.on_accent: icons and text on top of accent.
            - colors.text and colors.text_secondary: main and secondary text. At least 4.5:1 contrast on surface_high and surface.
            - colors.border: thin dividers.
            - corners: roundness, from 0 (square) to 1.4 (very round).
            - font: "sans", "system", "serif" or "mono".
            - accent_from_song: true lets the colour of each cover replace accent while it plays.
            - player.cover: "auto", "rounded", "square" or "vinyl" (a spinning record).
            - player.slider: "auto", "wave", "line" or "bar".

            Rules: every colour is #RRGGBB. Give the surfaces a tint that belongs to the idea instead of plain grey. Choose base, corners, font, cover and slider so they fit the idea too. Answer with the JSON only, no explanations.
        """.trimIndent()
    }
}
