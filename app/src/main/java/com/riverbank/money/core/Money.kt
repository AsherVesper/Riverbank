package com.riverbank.money.core

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

private val grouping = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))

/** Money is stored as integer cents everywhere; never as floating point. */
fun formatMoney(cents: Long): String {
    val negative = cents < 0
    val abs = if (negative) -cents else cents
    val yuan = abs / 100
    val frac = abs % 100
    val body = grouping.format(yuan) + "." + frac.toString().padStart(2, '0')
    return if (negative) "−$body" else body
}

fun formatYuan(cents: Long): String {
    val negative = cents < 0
    val abs = if (negative) -cents else cents
    val body = grouping.format(abs / 100)
    return if (negative) "−$body" else body
}

/** Accepts "12", "12.3", "12.34"; rejects anything else. Returns cents. */
fun parseMoney(text: String): Long? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split('.')
    if (parts.size > 2) return null
    val whole = parts[0]
    if (whole.isNotEmpty() && !whole.all { it.isDigit() }) return null
    val frac = if (parts.size == 2) parts[1] else ""
    if (frac.length > 2) return null
    if (frac.isNotEmpty() && !frac.all { it.isDigit() }) return null
    if (whole.isEmpty() && frac.isEmpty()) return null
    val wholeValue = if (whole.isEmpty()) 0L else whole.toLong()
    val fracValue = when (frac.length) {
        0 -> 0L
        1 -> (frac.toLong() * 10)
        else -> frac.toLong()
    }
    return wholeValue * 100 + fracValue
}

/** Plain, grouping-free digits so the result can be re-parsed and pasted into an input field. */
fun centsToInput(cents: Long): String {
    val abs = if (cents < 0) -cents else cents
    return (abs / 100).toString() + "." + (abs % 100).toString().padStart(2, '0')
}
