package com.example.ui.editor

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.domain.BookTextProcessor
import com.example.domain.BookTextProcessor.EditorLineClassification
import com.example.domain.BookTextProcessor.EditorLineRole
import com.example.ui.theme.BookPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private interface EditorMarkdownSpan

private class MdSizeSpan(proportion: Float) : RelativeSizeSpan(proportion), EditorMarkdownSpan
private class MdStyleSpan(style: Int) : StyleSpan(style), EditorMarkdownSpan
private class MdColorSpan(color: Int) : ForegroundColorSpan(color), EditorMarkdownSpan
private class MdBgSpan(color: Int) : BackgroundColorSpan(color), EditorMarkdownSpan
private class MdMonoSpan(private val monoTypeface: Typeface) : TypefaceSpan("monospace"), EditorMarkdownSpan {
    override fun updateDrawState(ds: android.text.TextPaint) {
        applyMono(ds)
    }

    override fun updateMeasureState(paint: android.text.TextPaint) {
        applyMono(paint)
    }

    private fun applyMono(paint: android.text.TextPaint) {
        val oldStyle = paint.typeface?.style ?: 0
        paint.typeface = Typeface.create(monoTypeface, oldStyle)
    }
}

internal data class PendingSpanOp(
    val start: Int,
    val end: Int,
    val kind: Int,
    val intArg: Int = 0,
    val floatArg: Float = 1f
) {
    companion object {
        const val KIND_SIZE = 1
        const val KIND_STYLE = 2
        const val KIND_COLOR = 3
        const val KIND_BG = 4
        const val KIND_MONO = 5
    }
}

/**
 * Hardware-accelerated native [EditText] backed by [android.text.DynamicLayout] for
 * 60fps scrolling and zero-jank incremental typing on large (100–1000 page) books
 * on low-end devices (e.g. MediaTek Helio P35).
 *
 * Markdown styling is computed off the UI thread and applied strictly within the visible
 * viewport + buffer window so typing and flinging remain O(viewport) regardless of book size.
 */
class BookMarkdownEditText(context: Context) : EditText(context) {

    var suppressCallbacks: Boolean = false
    var onTextAndSelectionChanged: ((TextFieldValue) -> Unit)? = null
    var onSelectionOnlyChanged: ((TextRange) -> Unit)? = null
    var onViewportScrollMoved: (() -> Unit)? = null
    var onScrollMetricsChanged: ((scrollFraction: Float, canScroll: Boolean, userInitiated: Boolean) -> Unit)? = null
    var onThumbDragEnded: (() -> Unit)? = null

    private var lastSyncedText: String = ""
    private var textRevision: Long = 0L
    private var inTextChange = false
    private var scrollAnimator: ValueAnimator? = null
    private var lastReportedFraction: Float = -1f
    private var lastReportedCanScroll: Boolean = false
    private var lastAppliedFontSp: Int = -1
    private var isProgrammaticJump = false
    private var freeScrollLocked = false
    private var applyingMarkdownSpans = false
    private var scrollMoveToken: Long = 0L
    var isThumbDragging: Boolean = false
        private set

    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchMovedBeyondSlop = false

    fun currentSyncedText(): String = lastSyncedText

    fun currentTextRevision(): Long = textRevision

    fun applyFontSizeIfChanged(fontSp: Int) {
        if (lastAppliedFontSp != fontSp) {
            lastAppliedFontSp = fontSp
            setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSp.toFloat())
        }
    }

    private fun unlockCursorFollow() {
        freeScrollLocked = false
        if (!isCursorVisible) {
            isCursorVisible = true
        }
    }

    private fun lockFreeScroll() {
        freeScrollLocked = true
        if (isCursorVisible) {
            isCursorVisible = false
        }
    }

    fun setThumbDragging(dragging: Boolean) {
        if (isThumbDragging == dragging) return
        isThumbDragging = dragging
        if (dragging) {
            cancelScrollAnimation()
            lockFreeScroll()
        } else {
            // Keep freeScrollLocked true so the cursor never snaps the viewport back after releasing
            onThumbDragEnded?.invoke()
            post { reportScrollMetrics(force = true, userInitiated = false) }
        }
    }

    private val watcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            if (!suppressCallbacks) {
                unlockCursorFollow()
            }
        }

        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

        override fun afterTextChanged(s: Editable?) {
            if (suppressCallbacks || s == null) return
            inTextChange = true
            try {
                val newText = s.toString()
                lastSyncedText = newText
                textRevision++
                val selStart = selectionStart.coerceIn(0, newText.length)
                val selEnd = selectionEnd.coerceIn(0, newText.length)
                onTextAndSelectionChanged?.invoke(
                    TextFieldValue(
                        text = newText,
                        selection = TextRange(selStart, selEnd)
                    )
                )
            } finally {
                inTextChange = false
            }
        }
    }

    init {
        background = null
        gravity = Gravity.TOP or Gravity.START
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setHorizontallyScrolling(false)
        maxLines = Int.MAX_VALUE
        // Replaced by the custom auto-hiding fast-scroll thumb to avoid overlapping double bars
        isVerticalScrollBarEnabled = false
        scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        setLineSpacing(0f, 1.48f)
        includeFontPadding = false
        setTextColor(BookPalette.InkPrimary.toArgb())
        setHintTextColor(BookPalette.SubtleInk.toArgb())
        setHighlightColor(Color.argb(60, 30, 58, 138))

        val bodyTypeface = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) ?: Typeface.SANS_SERIF
        typeface = bodyTypeface

        val density = resources.displayMetrics.density
        val padStart = (20f * density).toInt()
        val padEnd = (28f * density).toInt()
        val padTop = (16f * density).toInt()
        // Extra bottom space so final lines always scroll clear of the quick-jump button
        val padBottom = (78f * density).toInt()
        setPadding(padStart, padTop, padEnd, padBottom)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setSelectAllOnFocus(false)
        }

        addTextChangedListener(watcher)
    }

    fun applyIncomingState(value: TextFieldValue, hintText: String) {
        if (hint?.toString() != hintText) {
            hint = hintText
        }
        val editable = text
        val incomingText = value.text
        val sameText = incomingText === lastSyncedText ||
            (editable != null && editable.length == incomingText.length && incomingText == lastSyncedText)

        if (!sameText || (editable == null && incomingText.isNotEmpty())) {
            suppressCallbacks = true
            try {
                lastSyncedText = incomingText
                textRevision++
                if (editable != null) {
                    editable.replace(0, editable.length, incomingText)
                } else {
                    setText(incomingText)
                }
                val start = value.selection.start.coerceIn(0, incomingText.length)
                val end = value.selection.end.coerceIn(0, incomingText.length)
                setSelection(start, end)
            } finally {
                suppressCallbacks = false
            }
        } else {
            val len = editable?.length ?: lastSyncedText.length
            val targetStart = value.selection.start.coerceIn(0, len)
            val targetEnd = value.selection.end.coerceIn(0, len)
            if (selectionStart != targetStart || selectionEnd != targetEnd) {
                suppressCallbacks = true
                try {
                    setSelection(targetStart, targetEnd)
                } finally {
                    suppressCallbacks = false
                }
            }
        }
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (suppressCallbacks || inTextChange) return
        val len = text?.length ?: 0
        val safeStart = selStart.coerceIn(0, len)
        val safeEnd = selEnd.coerceIn(0, len)
        onSelectionOnlyChanged?.invoke(TextRange(safeStart, safeEnd))
    }

    override fun bringPointIntoView(offset: Int): Boolean {
        if (freeScrollLocked || applyingMarkdownSpans || isProgrammaticJump || isThumbDragging) {
            return false
        }
        return super.bringPointIntoView(offset)
    }

    override fun requestRectangleOnScreen(rectangle: Rect?, immediate: Boolean): Boolean {
        if (freeScrollLocked || applyingMarkdownSpans || isProgrammaticJump || isThumbDragging) {
            return false
        }
        return super.requestRectangleOnScreen(rectangle, immediate)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MOVE_HOME,
            KeyEvent.KEYCODE_MOVE_END,
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_PAGE_DOWN -> unlockCursorFollow()
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (event != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelScrollAnimation()
                    touchDownX = event.x
                    touchDownY = event.y
                    touchMovedBeyondSlop = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!touchMovedBeyondSlop &&
                        hypot(event.x - touchDownX, event.y - touchDownY) > touchSlop
                    ) {
                        touchMovedBeyondSlop = true
                        // User is scrolling with a finger: prevent cursor from pulling scroll back
                        lockFreeScroll()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!touchMovedBeyondSlop) {
                        // Clean tap inside the editor restores cursor for typing/editing
                        unlockCursorFollow()
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h != oldh || w != oldw) {
            post { reportScrollMetrics(force = true, userInitiated = false) }
        }
    }

    override fun onDetachedFromWindow() {
        cancelScrollAnimation()
        super.onDetachedFromWindow()
    }

    override fun onScrollChanged(horiz: Int, vert: Int, oldHoriz: Int, oldVert: Int) {
        super.onScrollChanged(horiz, vert, oldHoriz, oldVert)
        if (vert != oldVert) {
            if (!applyingMarkdownSpans) {
                scrollMoveToken++
            }
            onViewportScrollMoved?.invoke()
            reportScrollMetrics(force = false, userInitiated = !isProgrammaticJump)
        }
    }

    fun computeMaxScrollY(): Int {
        if (layout == null || height <= 0) return 0
        return (computeVerticalScrollRange() - computeVerticalScrollExtent()).coerceAtLeast(0)
    }

    fun reportScrollMetrics(force: Boolean = false, userInitiated: Boolean = false) {
        val maxScroll = computeMaxScrollY()
        val minScrollablePx = (28f * resources.displayMetrics.density).toInt()
        val canScroll = maxScroll > minScrollablePx
        val fraction = if (canScroll && maxScroll > 0) {
            (scrollY.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val boundaryChanged = (fraction == 0f && lastReportedFraction != 0f) ||
            (fraction == 1f && lastReportedFraction != 1f)
        if (force ||
            canScroll != lastReportedCanScroll ||
            boundaryChanged ||
            abs(fraction - lastReportedFraction) >= 0.003f
        ) {
            lastReportedCanScroll = canScroll
            lastReportedFraction = fraction
            onScrollMetricsChanged?.invoke(fraction, canScroll, userInitiated)
        }
    }

    fun cancelScrollAnimation() {
        scrollAnimator?.cancel()
        scrollAnimator = null
        isProgrammaticJump = false
    }

    fun scrollToFraction(fraction: Float) {
        cancelScrollAnimation()
        lockFreeScroll()
        val maxScroll = computeMaxScrollY()
        if (maxScroll <= 0) return
        val targetY = (fraction.coerceIn(0f, 1f) * maxScroll).toInt().coerceIn(0, maxScroll)
        if (scrollY != targetY) {
            isProgrammaticJump = true
            try {
                scrollTo(0, targetY)
            } finally {
                isProgrammaticJump = false
            }
        }
        reportScrollMetrics(force = true, userInitiated = false)
    }

    fun jumpToTopOrBottom(toEnd: Boolean) {
        cancelScrollAnimation()
        lockFreeScroll()
        val maxScroll = computeMaxScrollY()
        val targetY = if (toEnd) maxScroll else 0
        val distance = abs(targetY - scrollY)
        if (distance == 0) {
            reportScrollMetrics(force = true, userInitiated = true)
            return
        }

        val shortJumpLimit = height.coerceAtLeast(1) * 3
        if (distance <= shortJumpLimit) {
            isProgrammaticJump = true
            scrollAnimator = ValueAnimator.ofInt(scrollY, targetY).apply {
                duration = 210L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val y = anim.animatedValue as Int
                    scrollTo(0, y)
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (scrollAnimator === animation) {
                            scrollAnimator = null
                            isProgrammaticJump = false
                            reportScrollMetrics(force = true, userInitiated = true)
                        }
                    }

                    override fun onAnimationCancel(animation: android.animation.Animator) {
                        if (scrollAnimator === animation) {
                            scrollAnimator = null
                            isProgrammaticJump = false
                        }
                    }
                })
                start()
            }
        } else {
            // Instant jump avoids frame stalls on very long chapters on low-end GPUs
            isProgrammaticJump = true
            try {
                scrollTo(0, targetY)
            } finally {
                isProgrammaticJump = false
            }
            reportScrollMetrics(force = true, userInitiated = true)
        }
    }

    fun getVisibleCharWindow(bufferChars: Int = 5000): Pair<Int, Int> {
        val len = text?.length ?: 0
        if (len == 0) return 0 to 0
        if (len <= 14000) return 0 to len

        val currentLayout = layout ?: return 0 to min(len, 10000)
        val topLine = currentLayout.getLineForVertical((scrollY - paddingTop).coerceAtLeast(0))
        val bottomY = (scrollY + height - paddingTop).coerceAtLeast(0)
        val bottomLine = currentLayout.getLineForVertical(bottomY)

        val visStart = currentLayout.getLineStart(topLine).coerceIn(0, len)
        val visEnd = currentLayout.getLineEnd(bottomLine).coerceIn(visStart, len)
        return (visStart - bufferChars).coerceAtLeast(0) to (visEnd + bufferChars).coerceAtMost(len)
    }

    internal fun applyComputedMarkdownSpans(
        expectedRevision: Long,
        windowStart: Int,
        windowEnd: Int,
        ops: List<PendingSpanOp>,
        monoTypeface: Typeface
    ) {
        val editable = text ?: return
        if (textRevision != expectedRevision) return

        val savedScrollY = scrollY
        val prevMaxScroll = computeMaxScrollY()
        val wasNearBottom = prevMaxScroll > 0 && savedScrollY >= prevMaxScroll - 6
        val wasAtTop = savedScrollY <= 2
        val tokenBeforeSpans = scrollMoveToken

        val wasSuppressed = suppressCallbacks
        suppressCallbacks = true
        applyingMarkdownSpans = true
        try {
            val existing = editable.getSpans(0, editable.length, EditorMarkdownSpan::class.java)
            for (span in existing) {
                editable.removeSpan(span)
            }
            val len = editable.length
            for (op in ops) {
                val s = op.start.coerceIn(0, len)
                val e = op.end.coerceIn(s, len)
                if (s >= e || s < windowStart || s > windowEnd) continue
                val spanObj: Any = when (op.kind) {
                    PendingSpanOp.KIND_SIZE -> MdSizeSpan(op.floatArg)
                    PendingSpanOp.KIND_STYLE -> MdStyleSpan(op.intArg)
                    PendingSpanOp.KIND_COLOR -> MdColorSpan(op.intArg)
                    PendingSpanOp.KIND_BG -> MdBgSpan(op.intArg)
                    PendingSpanOp.KIND_MONO -> MdMonoSpan(monoTypeface)
                    else -> continue
                }
                editable.setSpan(spanObj, s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } finally {
            applyingMarkdownSpans = false
            suppressCallbacks = wasSuppressed
        }

        // Preserve scroll anchor if MetricAffectingSpans reflowed DynamicLayout lines
        if (freeScrollLocked) {
            post {
                if (!freeScrollLocked || scrollMoveToken != tokenBeforeSpans) {
                    reportScrollMetrics(force = true, userInitiated = false)
                    return@post
                }
                val newMax = computeMaxScrollY()
                val desiredY = when {
                    wasAtTop -> 0
                    wasNearBottom -> newMax
                    else -> savedScrollY.coerceIn(0, newMax)
                }
                if (scrollY != desiredY) {
                    isProgrammaticJump = true
                    try {
                        scrollTo(0, desiredY)
                    } finally {
                        isProgrammaticJump = false
                    }
                }
                reportScrollMetrics(force = true, userInitiated = false)
            }
        }
    }
}

@Composable
fun BookMarkdownEditorField(
    chapterId: String,
    value: TextFieldValue,
    editorFontSp: Int,
    hintText: String,
    onValueChange: (TextFieldValue) -> Unit,
    onSelectionChange: (TextRange) -> Unit,
    scrollController: BookEditorScrollController? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val monoTypeface = remember(context) {
        ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
    }

    val latestOnValueChange = rememberUpdatedState(onValueChange)
    val latestOnSelectionChange = rememberUpdatedState(onSelectionChange)
    val latestScrollController = rememberUpdatedState(scrollController)
    val highlightState = remember { EditorHighlightCoordinator(scope, monoTypeface) }

    DisposableEffect(Unit) {
        onDispose {
            highlightState.cancel()
            latestScrollController.value?.detach()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            BookMarkdownEditText(ctx).apply {
                contentDescription = hintText
                applyFontSizeIfChanged(editorFontSp)
                latestScrollController.value?.attach(this)
                onTextAndSelectionChanged = { tv ->
                    latestOnValueChange.value(tv)
                    highlightState.schedule(this, immediate = tv.text.length < 4000)
                    post { reportScrollMetrics(force = false, userInitiated = false) }
                }
                onSelectionOnlyChanged = { range ->
                    latestOnSelectionChange.value(range)
                }
                onViewportScrollMoved = {
                    if (!isThumbDragging) {
                        highlightState.onScroll(this)
                    }
                }
                onThumbDragEnded = {
                    highlightState.schedule(this, immediate = true)
                }
                onScrollMetricsChanged = { fraction, canScroll, userInitiated ->
                    latestScrollController.value?.onMetricsChanged(
                        fraction = fraction,
                        scrollable = canScroll,
                        revealHandle = userInitiated
                    )
                }
                applyIncomingState(value, hintText)
                highlightState.schedule(this, immediate = true)
                post {
                    reportScrollMetrics(force = true, userInitiated = true)
                }
            }
        },
        update = { view ->
            latestScrollController.value?.attach(view)
            view.applyFontSizeIfChanged(editorFontSp)
            val chapterChanged = highlightState.lastChapterId != chapterId
            val textChangedExternally = value.text !== view.currentSyncedText() &&
                value.text != view.currentSyncedText()
            view.applyIncomingState(value, hintText)
            if (chapterChanged) {
                highlightState.lastChapterId = chapterId
                view.cancelScrollAnimation()
                view.scrollTo(0, 0)
                highlightState.schedule(view, immediate = true)
                view.post {
                    view.reportScrollMetrics(force = true, userInitiated = true)
                }
            } else if (textChangedExternally) {
                highlightState.schedule(view, immediate = true)
                view.post {
                    view.reportScrollMetrics(force = true, userInitiated = false)
                }
            }
        }
    )
}

private class EditorHighlightCoordinator(
    private val scope: CoroutineScope,
    private val monoTypeface: Typeface
) {
    var lastChapterId: String? = null
    private var job: Job? = null
    private var styledWindowStart: Int = -1
    private var styledWindowEnd: Int = -1
    private var styledRevision: Long = -1L

    fun onScroll(view: BookMarkdownEditText) {
        if (view.isThumbDragging) return
        val len = view.text?.length ?: 0
        if (len <= 14000) return
        val (visStart, visEnd) = view.getVisibleCharWindow(bufferChars = 2000)
        // Re-highlight only when viewport approaches edge of already-styled buffer
        if (visStart < styledWindowStart || visEnd > styledWindowEnd) {
            schedule(view, immediate = false)
        }
    }

    fun schedule(view: BookMarkdownEditText, immediate: Boolean) {
        job?.cancel()
        val snapshot = view.currentSyncedText()
        val revision = view.currentTextRevision()
        if (snapshot.isEmpty()) {
            styledWindowStart = 0
            styledWindowEnd = 0
            styledRevision = revision
            return
        }

        job = scope.launch {
            if (!immediate) {
                delay(if (snapshot.length > 40_000) 95L else 40L)
            }
            val (winStart, winEnd) = view.getVisibleCharWindow(bufferChars = 6000)
            if (winStart == styledWindowStart &&
                winEnd == styledWindowEnd &&
                revision == styledRevision
            ) {
                return@launch
            }

            val ops = withContext(Dispatchers.Default) {
                computeSpanOpsForWindow(snapshot, winStart, winEnd)
            }
            view.applyComputedMarkdownSpans(
                expectedRevision = revision,
                windowStart = winStart,
                windowEnd = winEnd,
                ops = ops,
                monoTypeface = monoTypeface
            )
            styledWindowStart = winStart
            styledWindowEnd = winEnd
            styledRevision = revision
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    companion object {
        private val INLINE_TOKEN_REGEX =
            Regex("""(\*\*\*[^*]+\*\*\*|\*\*[^*]+\*\*|__[^_]+__|(?<!\*)\*[^*]+\*(?!\*)|(?<!_)_[^_]+_(?!_)|`[^`]+`)""")
        private val INLINE_IMAGE_REGEX =
            Regex("""\[(?:Insertar imagen|IMAGEN):\s*[^\]]+\]""", RegexOption.IGNORE_CASE)

        private val COLOR_INK_PRIMARY = BookPalette.InkPrimary.toArgb()
        private val COLOR_HEADER_NAVY = BookPalette.HeaderNavy.toArgb()
        private val COLOR_SLATE = BookPalette.SlateText.toArgb()
        private val COLOR_MUTED = BookPalette.MutedText.toArgb()
        private val COLOR_SUBTLE_INK = BookPalette.SubtleInk.toArgb()
        private val COLOR_EMERALD_TEXT = BookPalette.AccentEmeraldText.toArgb()
        private val COLOR_EMERALD_BG = BookPalette.AccentEmeraldSoft.toArgb()
        private val COLOR_CODE_BG = Color.rgb(0xF1, 0xF5, 0xF9)

        private fun computeSpanOpsForWindow(
            raw: String,
            windowStart: Int,
            windowEnd: Int
        ): List<PendingSpanOp> {
            val lines: List<EditorLineClassification> =
                BookTextProcessor.classifyLinesInWindow(raw, windowStart, windowEnd)
            val ops = ArrayList<PendingSpanOp>(lines.size * 2)

            for (line in lines) {
                val start = max(line.startIndex, windowStart)
                val end = min(line.endIndex, windowEnd)
                if (start >= end) continue

                when (line.role) {
                    EditorLineRole.HEADING_1 -> {
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_SIZE, floatArg = 1.38f))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_STYLE, intArg = Typeface.BOLD))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_COLOR, intArg = COLOR_INK_PRIMARY))
                    }
                    EditorLineRole.HEADING_2 -> {
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_SIZE, floatArg = 1.18f))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_STYLE, intArg = Typeface.BOLD))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_COLOR, intArg = COLOR_HEADER_NAVY))
                    }
                    EditorLineRole.HEADING_3 -> {
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_SIZE, floatArg = 1.08f))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_STYLE, intArg = Typeface.BOLD))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_COLOR, intArg = COLOR_SLATE))
                    }
                    EditorLineRole.BLOCKQUOTE -> {
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_STYLE, intArg = Typeface.ITALIC))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_COLOR, intArg = COLOR_MUTED))
                    }
                    EditorLineRole.HORIZONTAL_RULE -> {
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_MONO))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_STYLE, intArg = Typeface.BOLD))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_COLOR, intArg = COLOR_SUBTLE_INK))
                    }
                    EditorLineRole.IMAGE_TAG -> {
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_MONO))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_SIZE, floatArg = 0.88f))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_COLOR, intArg = COLOR_EMERALD_TEXT))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_BG, intArg = COLOR_EMERALD_BG))
                    }
                    EditorLineRole.TABLE_LINE -> {
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_MONO))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_SIZE, floatArg = 0.85f))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_COLOR, intArg = COLOR_HEADER_NAVY))
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_BG, intArg = COLOR_CODE_BG))
                    }
                    EditorLineRole.LIST_ITEM -> {
                        ops.add(PendingSpanOp(start, end, PendingSpanOp.KIND_COLOR, intArg = COLOR_SLATE))
                    }
                    EditorLineRole.NORMAL -> Unit
                }

                if (line.markerPrefixLength > 0 && line.startIndex + line.markerPrefixLength <= line.endIndex) {
                    val pStart = line.startIndex
                    val pEnd = line.startIndex + line.markerPrefixLength
                    if (pStart >= windowStart && pEnd <= windowEnd) {
                        ops.add(PendingSpanOp(pStart, pEnd, PendingSpanOp.KIND_COLOR, intArg = COLOR_SUBTLE_INK))
                        ops.add(PendingSpanOp(pStart, pEnd, PendingSpanOp.KIND_STYLE, intArg = Typeface.NORMAL))
                        ops.add(PendingSpanOp(pStart, pEnd, PendingSpanOp.KIND_MONO))
                    }
                }

                if (line.role != EditorLineRole.IMAGE_TAG && line.role != EditorLineRole.TABLE_LINE) {
                    collectInlineOps(raw, start, end, ops)
                }
            }
            return ops
        }

        private fun collectInlineOps(
            raw: String,
            lineStart: Int,
            lineEnd: Int,
            ops: MutableList<PendingSpanOp>
        ) {
            var hasDelim = false
            var hasBracket = false
            for (idx in lineStart until lineEnd) {
                when (raw[idx]) {
                    '*', '_', '`' -> hasDelim = true
                    '[' -> hasBracket = true
                }
                if (hasDelim && hasBracket) break
            }
            if (!hasDelim && !hasBracket) return

            val slice = raw.subSequence(lineStart, lineEnd)
            if (hasDelim) {
                for (match in INLINE_TOKEN_REGEX.findAll(slice)) {
                    val absStart = lineStart + match.range.first
                    val absEnd = lineStart + match.range.last + 1
                    val len = absEnd - absStart
                    val c0 = raw[absStart]
                    val c1 = if (len > 1) raw[absStart + 1] else '\u0000'
                    val c2 = if (len > 2) raw[absStart + 2] else '\u0000'
                    when {
                        c0 == '*' && c1 == '*' && c2 == '*' && len > 6 -> {
                            ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_STYLE, intArg = Typeface.BOLD_ITALIC))
                        }
                        ((c0 == '*' && c1 == '*') || (c0 == '_' && c1 == '_')) && len > 4 -> {
                            ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_STYLE, intArg = Typeface.BOLD))
                        }
                        (c0 == '*' || c0 == '_') && len > 2 -> {
                            ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_STYLE, intArg = Typeface.ITALIC))
                        }
                        c0 == '`' && len > 2 -> {
                            ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_MONO))
                            ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_BG, intArg = COLOR_CODE_BG))
                            ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_COLOR, intArg = COLOR_HEADER_NAVY))
                        }
                    }
                }
            }
            if (hasBracket) {
                for (imgMatch in INLINE_IMAGE_REGEX.findAll(slice)) {
                    val absStart = lineStart + imgMatch.range.first
                    val absEnd = lineStart + imgMatch.range.last + 1
                    ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_MONO))
                    ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_COLOR, intArg = COLOR_EMERALD_TEXT))
                    ops.add(PendingSpanOp(absStart, absEnd, PendingSpanOp.KIND_BG, intArg = COLOR_EMERALD_BG))
                }
            }
        }
    }
}
