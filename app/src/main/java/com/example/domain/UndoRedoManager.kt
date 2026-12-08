package com.example.domain

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.math.min

/**
 * Memory-efficient, diff-based Undo/Redo stack per chapter with typing-burst coalescing.
 * Stores only minimal (prefix-trimmed) diffs instead of full-chapter String snapshots,
 * reducing retained RAM by orders of magnitude on 500–1000 page books.
 */
class UndoRedoManager(
    private val maxStepsPerChapter: Int = 80,
    private val coalesceWindowMs: Long = 650L
) {
    private data class TextDiffEntry(
        val start: Int,
        val deletedText: String,
        val insertedText: String,
        val beforeSelectionStart: Int,
        val beforeSelectionEnd: Int,
        val afterSelectionStart: Int,
        val afterSelectionEnd: Int,
        val timestampMs: Long,
        val coalescible: Boolean
    )

    private val undoStacks = HashMap<String, ArrayDeque<TextDiffEntry>>()
    private val redoStacks = HashMap<String, ArrayDeque<TextDiffEntry>>()

    fun recordEdit(
        chapterId: String,
        before: TextFieldValue,
        after: TextFieldValue,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (before.text == after.text) return
        val diff = computeDiff(before, after, nowMs) ?: return
        val stack = undoStacks.getOrPut(chapterId) { ArrayDeque() }
        val last = stack.lastOrNull()

        if (last != null && canCoalesce(last, diff)) {
            stack[stack.lastIndex] = mergeEntries(last, diff)
        } else {
            stack.addLast(diff)
            if (stack.size > maxStepsPerChapter) {
                stack.removeFirst()
            }
        }
        redoStacks[chapterId]?.clear()
    }

    fun undo(chapterId: String, current: TextFieldValue): TextFieldValue? {
        val stack = undoStacks[chapterId] ?: return null
        if (stack.isEmpty()) return null
        val entry = stack.removeLast()
        val restored = applyInverse(current.text, entry) ?: return null
        val redo = redoStacks.getOrPut(chapterId) { ArrayDeque() }
        redo.addLast(entry)
        if (redo.size > maxStepsPerChapter) {
            redo.removeFirst()
        }
        return restored
    }

    fun redo(chapterId: String, current: TextFieldValue): TextFieldValue? {
        val redo = redoStacks[chapterId] ?: return null
        if (redo.isEmpty()) return null
        val entry = redo.removeLast()
        val restored = applyForward(current.text, entry) ?: return null
        val undo = undoStacks.getOrPut(chapterId) { ArrayDeque() }
        undo.addLast(entry)
        if (undo.size > maxStepsPerChapter) {
            undo.removeFirst()
        }
        return restored
    }

    fun canUndo(chapterId: String?): Boolean {
        return chapterId != null && (undoStacks[chapterId]?.isNotEmpty() == true)
    }

    fun canRedo(chapterId: String?): Boolean {
        return chapterId != null && (redoStacks[chapterId]?.isNotEmpty() == true)
    }

    fun removeChapter(chapterId: String) {
        undoStacks.remove(chapterId)
        redoStacks.remove(chapterId)
    }

    fun clearAll() {
        undoStacks.clear()
        redoStacks.clear()
    }

    private fun computeDiff(
        before: TextFieldValue,
        after: TextFieldValue,
        nowMs: Long
    ): TextDiffEntry? {
        val oldText = before.text
        val newText = after.text
        val minLen = min(oldText.length, newText.length)

        var prefix = 0
        while (prefix < minLen && oldText[prefix] == newText[prefix]) {
            prefix++
        }

        var oldEnd = oldText.length
        var newEnd = newText.length
        while (oldEnd > prefix && newEnd > prefix && oldText[oldEnd - 1] == newText[newEnd - 1]) {
            oldEnd--
            newEnd--
        }

        val deleted = oldText.substring(prefix, oldEnd)
        val inserted = newText.substring(prefix, newEnd)
        if (deleted.isEmpty() && inserted.isEmpty()) return null

        val singleCharInsert = deleted.isEmpty() && inserted.length == 1
        val singleCharDelete = inserted.isEmpty() && deleted.length == 1
        val isWordBoundary = (singleCharInsert && (inserted[0] == '\n' || inserted[0] == ' ')) ||
            (singleCharDelete && (deleted[0] == '\n' || deleted[0] == ' '))

        return TextDiffEntry(
            start = prefix,
            deletedText = deleted,
            insertedText = inserted,
            beforeSelectionStart = before.selection.start.coerceIn(0, oldText.length),
            beforeSelectionEnd = before.selection.end.coerceIn(0, oldText.length),
            afterSelectionStart = after.selection.start.coerceIn(0, newText.length),
            afterSelectionEnd = after.selection.end.coerceIn(0, newText.length),
            timestampMs = nowMs,
            coalescible = (singleCharInsert || singleCharDelete) && !isWordBoundary
        )
    }

    private fun canCoalesce(last: TextDiffEntry, next: TextDiffEntry): Boolean {
        if (!last.coalescible || !next.coalescible) return false
        if (next.timestampMs - last.timestampMs > coalesceWindowMs) return false
        // Consecutive typing right after last inserted text
        val consecutiveTyping = last.deletedText.isEmpty() &&
            next.deletedText.isEmpty() &&
            next.start == last.start + last.insertedText.length
        // Consecutive backspace right before last deleted position
        val consecutiveBackspace = last.insertedText.isEmpty() &&
            next.insertedText.isEmpty() &&
            next.start + next.deletedText.length == last.start
        return consecutiveTyping || consecutiveBackspace
    }

    private fun mergeEntries(last: TextDiffEntry, next: TextDiffEntry): TextDiffEntry {
        return if (last.deletedText.isEmpty() && next.deletedText.isEmpty()) {
            last.copy(
                insertedText = last.insertedText + next.insertedText,
                afterSelectionStart = next.afterSelectionStart,
                afterSelectionEnd = next.afterSelectionEnd,
                timestampMs = next.timestampMs
            )
        } else {
            last.copy(
                start = next.start,
                deletedText = next.deletedText + last.deletedText,
                afterSelectionStart = next.afterSelectionStart,
                afterSelectionEnd = next.afterSelectionEnd,
                timestampMs = next.timestampMs
            )
        }
    }

    private fun applyInverse(currentText: String, entry: TextDiffEntry): TextFieldValue? {
        val expectedEnd = entry.start + entry.insertedText.length
        if (entry.start < 0 || expectedEnd > currentText.length) return null
        val restored = buildString(currentText.length - entry.insertedText.length + entry.deletedText.length) {
            append(currentText, 0, entry.start)
            append(entry.deletedText)
            append(currentText, expectedEnd, currentText.length)
        }
        return TextFieldValue(
            text = restored,
            selection = TextRange(
                entry.beforeSelectionStart.coerceIn(0, restored.length),
                entry.beforeSelectionEnd.coerceIn(0, restored.length)
            )
        )
    }

    private fun applyForward(currentText: String, entry: TextDiffEntry): TextFieldValue? {
        val expectedEnd = entry.start + entry.deletedText.length
        if (entry.start < 0 || expectedEnd > currentText.length) return null
        val restored = buildString(currentText.length - entry.deletedText.length + entry.insertedText.length) {
            append(currentText, 0, entry.start)
            append(entry.insertedText)
            append(currentText, expectedEnd, currentText.length)
        }
        return TextFieldValue(
            text = restored,
            selection = TextRange(
                entry.afterSelectionStart.coerceIn(0, restored.length),
                entry.afterSelectionEnd.coerceIn(0, restored.length)
            )
        )
    }
}
