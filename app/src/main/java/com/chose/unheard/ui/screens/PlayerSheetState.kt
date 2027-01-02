package com.chose.unheard.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.ui.theme.UnheardMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

internal val MiniPlayerHeight: Dp = 64.dp
internal val MiniThumbSize: Dp = 44.dp
internal val MiniThumbInset: Dp = 10.dp

/** Simple docks the mini player edge to edge; the other themes float it as a card. */
internal fun miniPlayerMargin(style: AppThemeStyle): Dp =
    when (style) {
        AppThemeStyle.EXPRESIVO -> 8.dp
        AppThemeStyle.LIQUID_GLASS -> 12.dp
        AppThemeStyle.SIMPLE -> 0.dp
    }

/**
 * The single progress (`0f` docked, `1f` full screen) behind the whole mini/full player transition.
 * [progress] must only be read in layout, draw or graphicsLayer blocks.
 */
@Stable
internal class PlayerSheetState(
    private val scope: CoroutineScope,
    private val flingThresholdPx: Float,
    private val setSavedExpanded: (Boolean) -> Unit,
    startExpanded: Boolean,
) {
    private val anim = Animatable(if (startExpanded) 1f else 0f)

    var style: AppThemeStyle = AppThemeStyle.SIMPLE
    var isExpanded by mutableStateOf(startExpanded)
        private set
    var isDragging by mutableStateOf(false)
        private set

    /** Distance in px between the docked and the full-screen top edge, so a drag maps 1:1 to the finger. */
    var travelPx by mutableFloatStateOf(1f)

    /** Resting bounds of the big cover inside the sheet, and whether the cover pane is on screen. */
    var coverSlot by mutableStateOf(Rect.Zero)
    var coverPaneActive by mutableStateOf(true)

    /** Can pass `1f` while the Expresivo spring overshoots. */
    val rawProgress: () -> Float = { anim.value }
    val progress: () -> Float = { anim.value.coerceIn(0f, 1f) }

    val isVisible by derivedStateOf { anim.value > 0.001f }

    /** Under the finger or still settling. Anything that runs on its own waits until this is over. */
    val isMoving: Boolean get() = isDragging || anim.isRunning

    val isFullyOpen by derivedStateOf { anim.value >= 0.999f && !isDragging }

    /** True while the big cover is standing in for the mini player's thumbnail. */
    fun coverIsShared(): Boolean = isVisible && coverPaneActive && !coverSlot.isEmpty

    fun expand() = settle(true, 0f)
    fun collapse() = settle(false, 0f)

    fun hideImmediately() {
        updateExpanded(false)
        isDragging = false
        scope.launch { anim.snapTo(0f) }
    }

    fun dragBy(deltaPx: Float) {
        isDragging = true
        scope.launch { anim.snapTo((anim.value - deltaPx / travelPx).coerceIn(0f, 1f)) }
    }

    fun release(velocityPxPerSec: Float) {
        // Queued behind the pending drag deltas so it starts from the last finger position.
        scope.launch {
            val upward = -velocityPxPerSec
            val open = when {
                abs(upward) >= flingThresholdPx -> upward > 0f
                isExpanded -> anim.value > 0.74f
                else -> anim.value > 0.22f
            }
            settle(open, (upward / travelPx).coerceIn(-8f, 8f))
        }
    }

    private fun settle(open: Boolean, velocity: Float) {
        updateExpanded(open)
        isDragging = false
        scope.launch {
            // A critically damped spring only crosses its target when it starts faster than this.
            val fastest = sqrt(UnheardMotion.sheetCloseStiffness) * anim.value
            val start = if (open) velocity else velocity.coerceAtLeast(-fastest)
            anim.animateTo(if (open) 1f else 0f, UnheardMotion.sheet(style, open), start)
        }
    }

    private fun updateExpanded(value: Boolean) {
        isExpanded = value
        setSavedExpanded(value)
    }
}

@Composable
internal fun rememberPlayerSheetState(style: AppThemeStyle): PlayerSheetState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var saved by rememberSaveable { mutableStateOf(false) }
    return remember(scope, density) {
        PlayerSheetState(
            scope = scope,
            flingThresholdPx = with(density) { 420.dp.toPx() },
            setSavedExpanded = { saved = it },
            startExpanded = saved
        )
    }.also { it.style = style }
}

internal fun Modifier.playerSheetDrag(sheet: PlayerSheetState): Modifier = pointerInput(sheet) {
    var tracker = VelocityTracker()
    detectVerticalDragGestures(
        onDragStart = { tracker = VelocityTracker() },
        onDragEnd = { sheet.release(tracker.calculateVelocity().y) },
        onDragCancel = { sheet.release(0f) },
        onVerticalDrag = { change, delta ->
            tracker.addPointerInputChange(change)
            change.consume()
            sheet.dragBy(delta)
        }
    )
}

/**
 * Resolves the cover's resting bounds without counting the sheet's own offset or the slide of the
 * pane that holds it: both are layers that move while the bounds must stay put.
 */
internal class CoverAnchor {
    var sheetContent: LayoutCoordinates? = null
    var paneRegion: LayoutCoordinates? = null
    var pane: LayoutCoordinates? = null

    fun resolve(slot: LayoutCoordinates): Rect? {
        val root = sheetContent?.takeIf { it.isAttached } ?: return null
        val region = paneRegion?.takeIf { it.isAttached } ?: return null
        val inner = pane?.takeIf { it.isAttached } ?: return null
        val topLeft = root.localPositionOf(region, Offset.Zero) + inner.localPositionOf(slot, Offset.Zero)
        return Rect(topLeft, slot.size.toSize())
    }
}
