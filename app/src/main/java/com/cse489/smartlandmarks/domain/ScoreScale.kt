package com.cse489.smartlandmarks.domain

import kotlin.math.abs

/**
 * Maps a score to 0..1 (low → high) for colouring, by its RANK among the distinct scores the server
 * returned. Ranking keeps the colours meaningful even when one score is an extreme outlier — e.g. the
 * real server gives a visit made from far away a score in the tens of thousands below zero, which on
 * a linear scale would paint every other landmark the same colour.
 */
class ScoreRange private constructor(private val sorted: List<Double>) {

    val isEmpty: Boolean get() = sorted.isEmpty()

    /** Distinct scores, lowest first (used by the minimum-score filter). */
    val steps: List<Double> get() = sorted

    fun fraction(score: Double): Double {
        if (sorted.isEmpty() || !score.isFinite()) return 0.0
        if (sorted.size == 1) return 0.5 // all scores equal: neither low nor high
        val index = sorted.binarySearch(score)
        val rank = if (index >= 0) index.toDouble() else (-index - 1) - 0.5 // between two known scores
        return (rank / (sorted.size - 1)).coerceIn(0.0, 1.0)
    }

    companion object {
        val EMPTY = ScoreRange(emptyList())

        fun from(scores: Iterable<Double>): ScoreRange =
            ScoreRange(scores.filter { it.isFinite() }.distinct().sorted())
    }
}

/** Continuous low → high colour scale: red → amber → green. Pure Kotlin so it is unit-testable. */
object ScoreColors {
    private const val SATURATION = 0.80f
    private const val VALUE = 0.82f

    fun argbFor(fraction: Double): Int =
        hsvToArgb(hue = (fraction.coerceIn(0.0, 1.0) * 120.0).toFloat(), saturation = SATURATION, value = VALUE)

    /** Equivalent of android.graphics.Color.HSVToColor, without needing the Android runtime. */
    fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val c = value * saturation
        val x = c * (1 - abs((h / 60f) % 2f - 1))
        val m = value - c
        val (r, g, b) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun channel(v: Float) = ((v + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}
