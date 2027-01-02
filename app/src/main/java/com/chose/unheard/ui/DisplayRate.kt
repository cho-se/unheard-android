package com.chose.unheard.ui

import android.app.Activity
import android.os.Build
import android.view.Display

/** Fastest mode of the screen at the resolution it is using now. */
private fun Activity.fastestMode(): Display.Mode? {
    @Suppress("DEPRECATION")
    val screen = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay) ?: return null
    val now = screen.mode
    return screen.supportedModes
        .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
        .maxByOrNull { it.refreshRate }
}

fun Activity.maxRefreshRate(): Int = Math.round(fastestMode()?.refreshRate ?: 60f)

/**
 * Many phones keep apps at 60 Hz to save battery. Asking for the fastest mode gives every animation all the
 * frames the screen can show. The system still lowers it in battery saver.
 */
fun Activity.setHighRefresh(on: Boolean) {
    val mode = if (on) fastestMode()?.modeId ?: 0 else 0
    if (window.attributes.preferredDisplayModeId == mode) return
    window.attributes = window.attributes.apply { preferredDisplayModeId = mode }
}
