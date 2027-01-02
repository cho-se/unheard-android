package com.chose.unheard.data

import androidx.compose.runtime.Immutable
import org.json.JSONObject

/** AUTO keeps each theme's own rule: Simple stays white, the other two follow the song. */
enum class AccentMode { AUTO, SONG, FIXED }
enum class FontChoice { SANS, SYSTEM, SERIF, MONO }
enum class MotionLevel { FULL, FAST, MINIMAL }
enum class GlassQuality { FULL, LIGHT }
enum class RecentsStyle { COVERS, LIST }
enum class HomeDensity { COMPACT, NORMAL, AIRY }
enum class StartTab { HOME, SEARCH, LIBRARY }
enum class SliderStyle { AUTO, WAVE, LINE, BAR }
enum class CoverShape { AUTO, ROUNDED, SQUARE, VINYL }
enum class LyricsMode { FLOW, FOCUS }
enum class LyricsAlign { START, CENTER, END }
enum class LyricsWeight { NORMAL, SEMIBOLD, BOLD }

/** Every cosmetic preference. Stored as one JSON value, so adding a field needs no migration. */
@Immutable
data class UiSettings(
    val accentMode: AccentMode = AccentMode.AUTO,
    val accentColor: Int = 0xFFFFB59E.toInt(),
    val textScale: Float = 1f,
    val cornerScale: Float = 1f,
    val amoledBlack: Boolean = false,
    val font: FontChoice = FontChoice.SANS,
    val glassQuality: GlassQuality = GlassQuality.FULL,

    val startTab: StartTab = StartTab.HOME,
    val navLabels: Boolean = true,
    val showRecents: Boolean = true,
    val recentsStyle: RecentsStyle = RecentsStyle.COVERS,
    val rowsPerColumn: Int = 4,
    val density: HomeDensity = HomeDensity.NORMAL,
    val cardScale: Float = 1f,
    val endlessHome: Boolean = true,

    val sliderStyle: SliderStyle = SliderStyle.AUTO,
    val coverShape: CoverShape = CoverShape.AUTO,
    val shaderStrength: Float = 1f,
    val doubleTapLike: Boolean = true,
    val swipeToSkip: Boolean = true,
    val remainingTime: Boolean = false,
    val keepScreenOn: Boolean = false,
    val miniLike: Boolean = true,

    val lyricsMode: LyricsMode = LyricsMode.FLOW,
    val lyricsSize: Float = 30f,
    val lyricsAlign: LyricsAlign = LyricsAlign.START,
    val lyricsWeight: LyricsWeight = LyricsWeight.BOLD,
    val lyricsSpacing: Float = 1f,
    val lyricsDim: Float = 0.34f,
    val lyricsFocus: Float = 0.30f,
    val lyricsBackdrop: Float = 0.15f,
    val lyricsOffsetMs: Int = 0,
    val lyricsAccent: Boolean = false,
    val lyricsGlow: Boolean = false,
    val lyricsBlur: Boolean = false,
    val lyricsWave: Boolean = true,
    val lyricsTapSeek: Boolean = true,
    val lyricsInfoBar: Boolean = true,
    val lyricsTranslate: Boolean = false,
    /** Name of the language as the user wrote it. Empty means the language of the app. */
    val lyricsTranslateTo: String = "",

    val motion: MotionLevel = MotionLevel.FULL,
    /** Asks the screen for its fastest mode. */
    val highRefresh: Boolean = false,
    val blur: Boolean = true,
    val haptics: Boolean = true,
) {
    fun toJson(): String = JSONObject().apply {
        put("accentMode", accentMode.name)
        put("accentColor", accentColor)
        put("textScale", textScale.toDouble())
        put("cornerScale", cornerScale.toDouble())
        put("amoledBlack", amoledBlack)
        put("font", font.name)
        put("glassQuality", glassQuality.name)
        put("startTab", startTab.name)
        put("navLabels", navLabels)
        put("showRecents", showRecents)
        put("recentsStyle", recentsStyle.name)
        put("rowsPerColumn", rowsPerColumn)
        put("density", density.name)
        put("cardScale", cardScale.toDouble())
        put("endlessHome", endlessHome)
        put("sliderStyle", sliderStyle.name)
        put("coverShape", coverShape.name)
        put("shaderStrength", shaderStrength.toDouble())
        put("doubleTapLike", doubleTapLike)
        put("swipeToSkip", swipeToSkip)
        put("remainingTime", remainingTime)
        put("keepScreenOn", keepScreenOn)
        put("miniLike", miniLike)
        put("lyricsMode", lyricsMode.name)
        put("lyricsSize", lyricsSize.toDouble())
        put("lyricsAlign", lyricsAlign.name)
        put("lyricsWeight", lyricsWeight.name)
        put("lyricsSpacing", lyricsSpacing.toDouble())
        put("lyricsDim", lyricsDim.toDouble())
        put("lyricsFocus", lyricsFocus.toDouble())
        put("lyricsBackdrop", lyricsBackdrop.toDouble())
        put("lyricsOffsetMs", lyricsOffsetMs)
        put("lyricsAccent", lyricsAccent)
        put("lyricsGlow", lyricsGlow)
        put("lyricsBlur", lyricsBlur)
        put("lyricsWave", lyricsWave)
        put("lyricsTapSeek", lyricsTapSeek)
        put("lyricsInfoBar", lyricsInfoBar)
        put("lyricsTranslate", lyricsTranslate)
        put("lyricsTranslateTo", lyricsTranslateTo)
        put("motion", motion.name)
        put("highRefresh", highRefresh)
        put("blur", blur)
        put("haptics", haptics)
    }.toString()

    companion object {
        val AccentColors: List<Int> = listOf(
            0xFFFFB59E, 0xFFFFC857, 0xFFC9E265, 0xFF7FE0A7, 0xFF6FD9E8, 0xFF9CC2FF, 0xFFC3B1FF, 0xFFFFA8D2, 0xFFFF9AA0,
        ).map { it.toInt() }

        /** Missing, unknown or out of range values fall back to the default of their own field. */
        fun fromJson(raw: String?): UiSettings {
            val d = UiSettings()
            val j = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return d
            fun float(key: String, default: Float, range: ClosedFloatingPointRange<Float>): Float {
                val v = j.optDouble(key, default.toDouble()).toFloat()
                return if (v.isNaN()) default else v.coerceIn(range)
            }
            return UiSettings(
                accentMode = j.enum("accentMode", d.accentMode),
                accentColor = j.optInt("accentColor", d.accentColor),
                textScale = float("textScale", d.textScale, 0.85f..1.25f),
                cornerScale = float("cornerScale", d.cornerScale, 0f..1.4f),
                amoledBlack = j.optBoolean("amoledBlack", d.amoledBlack),
                font = j.enum("font", d.font),
                glassQuality = j.enum("glassQuality", d.glassQuality),
                startTab = j.enum("startTab", d.startTab),
                navLabels = j.optBoolean("navLabels", d.navLabels),
                showRecents = j.optBoolean("showRecents", d.showRecents),
                recentsStyle = j.enum("recentsStyle", d.recentsStyle),
                rowsPerColumn = j.optInt("rowsPerColumn", d.rowsPerColumn).coerceIn(2, 5),
                density = j.enum("density", d.density),
                cardScale = float("cardScale", d.cardScale, 0.8f..1.4f),
                endlessHome = j.optBoolean("endlessHome", d.endlessHome),
                sliderStyle = j.enum("sliderStyle", d.sliderStyle),
                coverShape = j.enum("coverShape", d.coverShape),
                shaderStrength = float("shaderStrength", d.shaderStrength, 0.2f..1f),
                doubleTapLike = j.optBoolean("doubleTapLike", d.doubleTapLike),
                swipeToSkip = j.optBoolean("swipeToSkip", d.swipeToSkip),
                remainingTime = j.optBoolean("remainingTime", d.remainingTime),
                keepScreenOn = j.optBoolean("keepScreenOn", d.keepScreenOn),
                miniLike = j.optBoolean("miniLike", d.miniLike),
                lyricsMode = j.enum("lyricsMode", d.lyricsMode),
                lyricsSize = float("lyricsSize", d.lyricsSize, 18f..46f),
                lyricsAlign = j.enum("lyricsAlign", d.lyricsAlign),
                lyricsWeight = j.enum("lyricsWeight", d.lyricsWeight),
                lyricsSpacing = float("lyricsSpacing", d.lyricsSpacing, 0.5f..2f),
                lyricsDim = float("lyricsDim", d.lyricsDim, 0.1f..0.7f),
                lyricsFocus = float("lyricsFocus", d.lyricsFocus, 0.15f..0.55f),
                lyricsBackdrop = float("lyricsBackdrop", d.lyricsBackdrop, 0f..0.9f),
                lyricsOffsetMs = j.optInt("lyricsOffsetMs", d.lyricsOffsetMs).coerceIn(-3_000, 3_000),
                lyricsAccent = j.optBoolean("lyricsAccent", d.lyricsAccent),
                lyricsGlow = j.optBoolean("lyricsGlow", d.lyricsGlow),
                lyricsBlur = j.optBoolean("lyricsBlur", d.lyricsBlur),
                lyricsWave = j.optBoolean("lyricsWave", d.lyricsWave),
                lyricsTapSeek = j.optBoolean("lyricsTapSeek", d.lyricsTapSeek),
                lyricsInfoBar = j.optBoolean("lyricsInfoBar", d.lyricsInfoBar),
                lyricsTranslate = j.optBoolean("lyricsTranslate", d.lyricsTranslate),
                lyricsTranslateTo = j.optString("lyricsTranslateTo", d.lyricsTranslateTo).take(40),
                motion = j.enum("motion", d.motion),
                highRefresh = j.optBoolean("highRefresh", d.highRefresh),
                blur = j.optBoolean("blur", d.blur),
                haptics = j.optBoolean("haptics", d.haptics),
            )
        }

        private inline fun <reified T : Enum<T>> JSONObject.enum(key: String, default: T): T =
            enumValues<T>().firstOrNull { it.name == optString(key) } ?: default
    }
}
