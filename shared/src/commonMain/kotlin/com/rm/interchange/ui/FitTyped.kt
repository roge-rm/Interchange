package com.rm.interchange.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * What a field holding [before] shows after an edit to [now], with no more than [most] characters by [length]. What's
 * put in is cut to the room there is, and the rest of the text stays. Text already over [most] can only get shorter.
 */
internal fun fitTyped(before: String, now: TextFieldValue, most: Int, length: (String) -> Int): TextFieldValue {
    val text = now.text
    if (most == Int.MAX_VALUE || length(text) <= most) return now
    val room = maxOf(most, length(before))
    if (length(text) <= room) return now
    // The new part ends at the cursor, if what follows it was there before.
    var end = now.selection.max
    if (!before.endsWith(text.substring(end))) end = text.length - text.commonSuffixWith(before).length
    var start = text.commonPrefixWith(before).length.coerceAtMost(minOf(end, before.length - (text.length - end)))
    if (start > 0 && text[start - 1].isHighSurrogate()) start--
    val tail = text.substring(end)
    // No character that counts is longer than two, so a long paste is cut to that first.
    var kept = minOf(end, start + 2 * room)
    if (kept in start + 1 until end && text[kept].isLowSurrogate()) kept--
    while (kept > start && length(text.substring(0, kept) + tail) > room) {
        kept--
        if (kept > start && text[kept].isLowSurrogate()) kept--
    }
    return TextFieldValue(text.substring(0, kept) + tail, TextRange(kept))
}
