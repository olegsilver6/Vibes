package com.vibex.vibes.ui.components

/**
 * Finds the maximum prefix length in `[1, upperBound]` for which [fits] returns true
 * using binary search (O(log N) TextMeasurer calls instead of linear probing).
 */
internal fun findMaxFittingLength(
    upperBound: Int,
    fits: (Int) -> Boolean
): Int {
    if (upperBound <= 1) return upperBound.coerceAtLeast(0)
    if (fits(upperBound)) return upperBound

    var low = 1
    var high = upperBound - 1
    var best = 1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (fits(mid)) {
            best = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return best
}

/**
 * Snaps a raw character cut index back to a nearby whitespace boundary (when within
 * [maxBacktrack]) and strips trailing whitespace/punctuation so ellipsis reads cleanly.
 */
internal fun snapPrefixToWordBoundary(
    text: CharSequence,
    rawCut: Int,
    maxBacktrack: Int = 16
): Int {
    var end = rawCut.coerceIn(0, text.length)
    if (end > 0) {
        val lowerLimit = (end - maxBacktrack).coerceAtLeast(0)
        var lastSpace = -1
        for (i in (end - 1) downTo lowerLimit) {
            val ch = text[i]
            if (ch == ' ' || ch == '\n' || ch == '\t') {
                lastSpace = i
                break
            }
        }
        if (lastSpace > 0) {
            end = lastSpace
        }
    }
    while (end > 0 && isTrailingTrimChar(text[end - 1])) {
        end--
    }
    return end
}

private fun isTrailingTrimChar(ch: Char): Boolean =
    ch == ' ' || ch == '\n' || ch == '\t' ||
        ch == ',' || ch == '.' || ch == ';' || ch == ':' ||
        ch == '—' || ch == '–' || ch == '-'
