package com.cse489.smartlandmarks.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Formatters {

    private fun twoDecimals(locale: Locale) = DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(locale))

    /** Two decimals at most. A tiny negative such as -0.004 (or -0.0) would print as "-0"; it is shown as "0". */
    fun score(value: Double, locale: Locale = Locale.getDefault()): String {
        val format = twoDecimals(locale)
        val text = format.format(value)
        // Checks the printed text itself, so it matches whatever rounding this device's DecimalFormat used.
        val shown = runCatching { format.parse(text)?.toDouble() }.getOrNull() ?: return text
        return if (shown == 0.0) format.format(0.0) else text
    }

    /** Distance exactly as the server returns it, in metres (e.g. "1,168.92 m"). */
    fun distance(meters: Double?, locale: Locale = Locale.getDefault()): String =
        if (meters == null || !meters.isFinite()) "—" else twoDecimals(locale).format(meters) + " m"

    /** "No visits yet" / "1 visit · avg 812.35 m" / "Visits: —" when the server sent no count. */
    fun visitSummary(visitCount: Int?, avgDistance: Double?, locale: Locale = Locale.getDefault()): String = when {
        visitCount == null -> "Visits: —"
        visitCount <= 0 -> "No visits yet"
        else -> "$visitCount ${if (visitCount == 1) "visit" else "visits"} · avg ${distance(avgDistance, locale)}"
    }

    fun dateTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", locale).withZone(zone).format(Instant.ofEpochMilli(epochMillis))

    /** Coordinates are always written with '.' so they parse the same everywhere. */
    fun coordinate(value: Double): String = String.format(Locale.US, "%.6f", value)
}
