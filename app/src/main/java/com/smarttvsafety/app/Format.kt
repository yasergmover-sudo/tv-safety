package com.smarttvsafety.app

/**
 * One number format for the whole interface: Arabic-Indic digits, the Arabic percent sign and the
 * Arabic decimal separator. Every number the user reads — gauge, bar, progress, distance and notes —
 * goes through here so two shapes of the same number never meet on one screen.
 */
internal fun fmt(value: Int): String = buildString {
    for (c in value.toString()) append(if (c in '0'..'9') '٠' + (c - '0') else c)
}

internal fun fmt(text: String): String = buildString {
    for (c in text) append(if (c in '0'..'9') '٠' + (c - '0') else c)
}

/** 87 -> «٨٧٪». */
internal fun fmtPercent(value: Int): String = "${fmt(value)}٪"

/** One decimal place with the Arabic decimal separator: 12.5 -> «١٢٫٥». */
internal fun fmtOneDecimal(value: Double): String {
    val tenths = Math.round(value * 10.0)
    val whole = tenths / 10
    val frac = Math.abs(tenths % 10)
    return "${fmt(whole.toInt())}٫${fmt(frac.toInt())}"
}
