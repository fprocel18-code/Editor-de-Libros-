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
        const val AUTO_HIDE_DELAY_MS = 2200L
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
 * Overlays the chapter editor canvas with:
 * 1. An auto-hiding draggable fast-scroll thumb along the right edge (+ slim wake strip).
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

    val handleAlphaState = animateFloatAsState(
        targetValue = if (controller.canScroll && (controller.isThumbVisible || controller.isDraggingThumb)) 1f else 0f,
        animationSpec = tween(durationMillis = if (controller.isDraggingThumb || controller.isThumbVisible) 160 else 280),
        label = "fastScrollAlpha"
    )
    val hiddenOffsetPx = with(density) { 40.dp.toPx() }
    val thumbHeightDp = 48.dp
    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }

    if (controller.canScroll) {
        // Right-edge fast-scroll track & auto-hiding draggable handle.
        // Ends 78.dp above bottom so it never overlaps the bottom-right jump button.
        BoxWithConstraints(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .padding(top = 8.dp, bottom = 78.dp)
                .width(48.dp)
        ) {
            val trackHeightPx = with(density) { maxHeight.toPx() }
            val usableRangePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
            val edgeWakeWidthPx = with(density) { 22.dp.toPx() }

            // Slim right-edge gesture zone: wakes/drags thumb immediately even while hidden,
            // staying inside the EditText's 20.dp right margin so text taps aren't intercepted.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(controller, usableRangePx, thumbHeightPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val thumbTop = controller.scrollFractionState.floatValue * usableRangePx
                            val thumbBottom = thumbTop + thumbHeightPx
                            val hitVisibleThumb = controller.isThumbVisible &&
                                down.position.y in (thumbTop - thumbHeightPx * 0.35f)..(thumbBottom + thumbHeightPx * 0.35f)
                            val hitEdgeStrip = down.position.x >= (size.width - edgeWakeWidthPx)

                            if (!hitVisibleThumb && !hitEdgeStrip) {
                                return@awaitEachGesture
                            }

                            var lastBoundary = -1
                            if (hitVisibleThumb) {
                                down.consume()
                                controller.onThumbDragStart()
                                val startFrac = ((down.position.y - thumbHeightPx * 0.5f) / usableRangePx).coerceIn(0f, 1f)
                                controller.onThumbDragFraction(startFrac)
                            } else {
                                controller.revealThumbAndScheduleHide()
                            }

                            var startedEdgeDrag = hitVisibleThumb
                            drag(down.id) { change ->
                                if (!startedEdgeDrag) {
                                    startedEdgeDrag = true
                                    controller.onThumbDragStart()
                                }
                                change.consume()
                                val frac = ((change.position.y - thumbHeightPx * 0.5f) / usableRangePx).coerceIn(0f, 1f)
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
            )

            // Visual draggable pill handle (positioned in graphicsLayer to skip relayout/recomposition)
            val handleDescription = stringResource(R.string.cd_fast_scroll_handle)
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 4.dp)
                    .width(if (controller.isDraggingThumb) 34.dp else 28.dp)
                    .height(thumbHeightDp)
                    .graphicsLayer {
                        val a = handleAlphaState.value
                        alpha = a
                        translationX = (1f - a) * hiddenOffsetPx
                        translationY = controller.scrollFractionState.floatValue * usableRangePx
                    }
                    .semantics { contentDescription = handleDescription }
                    .testTag("editor_fast_scroll_thumb"),
                shape = RoundedCornerShape(16.dp),
                color = if (controller.isDraggingThumb) {
                    BookPalette.AccentIndigo
                } else {
                    BookPalette.CardSurface.copy(alpha = 0.96f)
                },
                shadowElevation = if (controller.isDraggingThumb) 6.dp else 3.dp,
                border = if (controller.isDraggingThumb) {
                    null
                } else {
                    BorderStroke(1.dp, BookPalette.SubtleBorder)
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.UnfoldMore,
                        contentDescription = null,
                        tint = if (controller.isDraggingThumb) Color.White else BookPalette.HeaderNavy,
                        modifier = Modifier.size(18.dp)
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
                            translationX = -with(density) { 46.dp.toPx() }
                            translationY = (controller.scrollFractionState.floatValue * usableRangePx) +
                                (thumbHeightPx * 0.14f)
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = BookPalette.InkPrimary.copy(alpha = 0.90f),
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
