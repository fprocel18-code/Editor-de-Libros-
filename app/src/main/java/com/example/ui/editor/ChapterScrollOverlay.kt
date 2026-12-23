package com.example.ui.editor

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BookPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lightweight controller bridging the native [BookMarkdownEditText] scroll position with
 * the Compose fast-scroll thumb and quick top/bottom jump button.
 *
 * Uses [mutableFloatStateOf] read strictly inside draw/layer lambdas so scrolling large
 * books never recomposes the editor screen.
 */
@Stable
class BookEditorScrollController(
    private val scope: CoroutineScope
) {
    private var editTextRef: BookMarkdownEditText? = null
    private var autoHideJob: Job? = null

    val scrollFractionState = mutableFloatStateOf(0f)
    var canScroll by mutableStateOf(false)
        private set
    var isThumbVisible by mutableStateOf(false)
        private set
    var isDraggingThumb by mutableStateOf(false)
        private set

    fun attach(view: BookMarkdownEditText) {
        editTextRef = view
    }

    fun detach() {
        autoHideJob?.cancel()
        autoHideJob = null
        editTextRef = null
    }

    fun onMetricsChanged(fraction: Float, scrollable: Boolean, revealHandle: Boolean) {
        scrollFractionState.floatValue = fraction.coerceIn(0f, 1f)
        canScroll = scrollable
        if (!scrollable) {
            isDraggingThumb = false
            hideImmediately()
        } else if (revealHandle) {
            revealThumbAndScheduleHide()
        }
    }

    fun revealThumbAndScheduleHide(timeoutMs: Long = AUTO_HIDE_DELAY_MS) {
        if (!canScroll) return
        isThumbVisible = true
        autoHideJob?.cancel()
        if (!isDraggingThumb) {
            autoHideJob = scope.launch {
                delay(timeoutMs)
                if (!isDraggingThumb) {
                    isThumbVisible = false
                }
            }
        }
    }

    fun onThumbDragStart() {
        if (!canScroll) return
        autoHideJob?.cancel()
        isDraggingThumb = true
        isThumbVisible = true
        editTextRef?.setThumbDragging(true)
    }

    fun onThumbDragFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        scrollFractionState.floatValue = clamped
        editTextRef?.scrollToFraction(clamped)
    }

    fun onThumbDragEnd() {
        isDraggingThumb = false
        editTextRef?.setThumbDragging(false)
        revealThumbAndScheduleHide(AUTO_HIDE_DELAY_MS)
    }

    fun jumpToTopOrBottom() {
        val view = editTextRef ?: return
        val toEnd = scrollFractionState.floatValue < 0.5f
        view.jumpToTopOrBottom(toEnd = toEnd)
        revealThumbAndScheduleHide()
    }

    private fun hideImmediately() {
        autoHideJob?.cancel()
        autoHideJob = null
        isThumbVisible = false
    }

    companion object {
        const val AUTO_HIDE_DELAY_MS = 3800L
    }
}

@Composable
fun rememberBookEditorScrollController(): BookEditorScrollController {
    val scope = rememberCoroutineScope()
    val controller = remember(scope) { BookEditorScrollController(scope) }
    DisposableEffect(controller) {
        onDispose { controller.detach() }
    }
    return controller
}

/**
 * Anchors the finger's initial touchdown point to [startFrac] so touching off-center
 * inside the generous thumb sensor never jumps the page, while smoothly mapping
 * the top limit to 0.0 and bottom limit to 1.0.
 */
private fun computeAnchoredFraction(
    y: Float,
    startY: Float,
    startFrac: Float,
    minY: Float,
    maxY: Float
): Float {
    if (y <= minY) return 0f
    if (y >= maxY) return 1f
    return if (y <= startY) {
        val span = (startY - minY).coerceAtLeast(1f)
        val t = ((y - minY) / span).coerceIn(0f, 1f)
        (startFrac * t).coerceIn(0f, 1f)
    } else {
        val span = (maxY - startY).coerceAtLeast(1f)
        val t = ((y - startY) / span).coerceIn(0f, 1f)
        (startFrac + (1f - startFrac) * t).coerceIn(0f, 1f)
    }
}

/**
 * Overlays the chapter editor canvas with:
 * 1. A calibrated right-edge fast-scroll handle that glides smoothly into a slim edge
 *    peek tab when idle, expands immediately on touch/scroll, excludes the system back
 *    gesture over its hitbox, and uses a generous 68dp x 120dp magnetic sensor.
 * 2. A bottom-right quick jump button that flips between "Ir al final" and "Ir al inicio".
 */
@Composable
fun BoxScope.ChapterScrollOverlay(
    controller: BookEditorScrollController
) {
    val density = LocalDensity.current
    val hostView = LocalView.current

    // Only recomposes when crossing the 50% midpoint, never on individual scroll pixels
    val isAtBottomHalf by remember(controller) {
        derivedStateOf { controller.scrollFractionState.floatValue >= 0.5f }
    }

    val expandProgressState = animateFloatAsState(
        targetValue = if (controller.canScroll && (controller.isThumbVisible || controller.isDraggingThumb)) 1f else 0f,
        animationSpec = tween(durationMillis = if (controller.isDraggingThumb || controller.isThumbVisible) 160 else 280),
        label = "fastScrollExpand"
    )
    // Tucks cleanly so 12.dp stays peeking on the right edge when idle instead of vanishing completely
    val tuckedTranslationPx = with(density) { 26.dp.toPx() }
    val thumbHeightDp = 60.dp
    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
    val sensorHalfHeightPx = with(density) { 60.dp.toPx() } // 120.dp total vertical grab zone
    val exclusionHalfHeightPx = with(density) { 72.dp.toPx() } // 144.dp exclusion (safely <= Android 200dp limit)
    val edgeStripWidthPx = with(density) { 36.dp.toPx() }
    val edgeActivateSlopPx = with(density) { 5.dp.toPx() }

    if (controller.canScroll) {
        // Wide right-edge sensor rail & auto-tucking draggable handle.
        // Ends 78.dp above bottom so it never overlaps the bottom-right jump button.
        BoxWithConstraints(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .padding(top = 8.dp, bottom = 78.dp)
                .width(68.dp)
        ) {
            val trackHeightPx = with(density) { maxHeight.toPx() }
            val usableRangePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)

            // Gesture catcher with system gesture exclusion centered around the handle
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .systemGestureExclusion { coords ->
                        val w = coords.size.width.toFloat()
                        val h = coords.size.height.toFloat()
                        val centerY = (controller.scrollFractionState.floatValue * usableRangePx) +
                            (thumbHeightPx * 0.5f)
                        Rect(
                            left = 0f,
                            top = (centerY - exclusionHalfHeightPx).coerceAtLeast(0f),
                            right = w,
                            bottom = (centerY + exclusionHalfHeightPx).coerceAtMost(h)
                        )
                    }
                    .pointerInput(controller, usableRangePx, thumbHeightPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startFrac = controller.scrollFractionState.floatValue
                            val thumbCenterY = (startFrac * usableRangePx) + (thumbHeightPx * 0.5f)
                            val hitThumbSensor = down.position.y in
                                (thumbCenterY - sensorHalfHeightPx)..(thumbCenterY + sensorHalfHeightPx)
                            val hitEdgeStrip = down.position.x >= (size.width - edgeStripWidthPx)

                            if (!hitThumbSensor && !hitEdgeStrip) {
                                return@awaitEachGesture
                            }

                            var lastBoundary = -1
                            if (hitThumbSensor) {
                                // Instant magnetic capture anywhere inside the 68dp x 120dp sensor zone
                                down.consume()
                                controller.onThumbDragStart()
                                hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)

                                val minAnchorY = thumbHeightPx * 0.5f
                                val maxAnchorY = minAnchorY + usableRangePx
                                val startY = down.position.y.coerceIn(minAnchorY, maxAnchorY)

                                drag(down.id) { change ->
                                    change.consume()
                                    val frac = computeAnchoredFraction(
                                        y = change.position.y,
                                        startY = startY,
                                        startFrac = startFrac,
                                        minY = minAnchorY,
                                        maxY = maxAnchorY
                                    )
                                    val newBoundary = when {
                                        frac <= 0.001f -> 0
                                        frac >= 0.999f -> 1
                                        else -> -1
                                    }
                                    if (newBoundary != -1 && newBoundary != lastBoundary) {
                                        hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    }
                                    lastBoundary = newBoundary
                                    controller.onThumbDragFraction(frac)
                                }
                                controller.onThumbDragEnd()
                            } else {
                                // Edge strip outside the thumb sensor: capture once user slides vertically
                                var startedEdgeDrag = false
                                val touchDownY = down.position.y

                                drag(down.id) { change ->
                                    if (!startedEdgeDrag) {
                                        if (abs(change.position.y - touchDownY) < edgeActivateSlopPx) {
                                            return@drag
                                        }
                                        startedEdgeDrag = true
                                        controller.onThumbDragStart()
                                        hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    }
                                    change.consume()
                                    val frac = ((change.position.y - thumbHeightPx * 0.5f) / usableRangePx)
                                        .coerceIn(0f, 1f)
                                    val newBoundary = when {
                                        frac <= 0.001f -> 0
                                        frac >= 0.999f -> 1
                                        else -> -1
                                    }
                                    if (newBoundary != -1 && newBoundary != lastBoundary) {
                                        hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    }
                                    lastBoundary = newBoundary
                                    controller.onThumbDragFraction(frac)
                                }

                                if (startedEdgeDrag) {
                                    controller.onThumbDragEnd()
                                }
                            }
                        }
                    }
            )

            // Visual draggable pill handle (positioned in graphicsLayer to skip relayout/recomposition)
            val handleDescription = stringResource(R.string.cd_fast_scroll_handle)
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 6.dp)
                    .width(if (controller.isDraggingThumb) 44.dp else 38.dp)
                    .height(if (controller.isDraggingThumb) 64.dp else thumbHeightDp)
                    .graphicsLayer {
                        val expand = expandProgressState.value
                        alpha = 0.58f + (0.42f * expand)
                        translationX = (1f - expand) * tuckedTranslationPx
                        translationY = controller.scrollFractionState.floatValue * usableRangePx
                    }
                    .semantics { contentDescription = handleDescription }
                    .testTag("editor_fast_scroll_thumb"),
                shape = RoundedCornerShape(18.dp),
                color = if (controller.isDraggingThumb) {
                    BookPalette.AccentIndigo
                } else {
                    BookPalette.CardSurface.copy(alpha = 0.96f)
                },
                shadowElevation = if (controller.isDraggingThumb) 6.dp else 3.dp,
                border = if (controller.isDraggingThumb) {
                    null
                } else {
                    BorderStroke(1.2.dp, BookPalette.HeaderNavy.copy(alpha = 0.35f))
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.UnfoldMore,
                        contentDescription = null,
                        tint = if (controller.isDraggingThumb) Color.White else BookPalette.HeaderNavy,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Compact percentage indicator pill shown only while dragging
            if (controller.isDraggingThumb) {
                val pct by remember(controller) {
                    derivedStateOf { (controller.scrollFractionState.floatValue * 100f).roundToInt() }
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .graphicsLayer {
                            translationX = -with(density) { 58.dp.toPx() }
                            translationY = (controller.scrollFractionState.floatValue * usableRangePx) +
                                (thumbHeightPx * 0.16f)
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = BookPalette.InkPrimary.copy(alpha = 0.92f),
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = "$pct%",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }

    // Bottom-right quick jump button (Inicio <-> Final del capítulo)
    AnimatedVisibility(
        visible = controller.canScroll,
        enter = fadeIn(tween(180)) + scaleIn(spring(), initialScale = 0.85f),
        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = 14.dp)
    ) {
        val label = stringResource(
            if (isAtBottomHalf) R.string.cd_jump_to_start else R.string.cd_jump_to_end
        )
        Surface(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = {
                        hostView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        controller.jumpToTopOrBottom()
                    }
                )
                .testTag("editor_jump_top_bottom_button"),
            shape = CircleShape,
            color = BookPalette.HeaderNavy,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isAtBottomHalf) {
                        Icons.Filled.VerticalAlignTop
                    } else {
                        Icons.Filled.VerticalAlignBottom
                    },
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
