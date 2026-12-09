package com.powereq.app.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Filter types, numbered as in the original band model (0..6, see MECHANICS.md "Band types").
 */
object FilterType {
    const val LOW_PASS = 0
    const val HIGH_PASS = 1
    const val BAND_PASS = 2
    const val PEAKING = 3
    const val LOW_SHELF = 4
    const val HIGH_SHELF = 5
    const val BAND_PASS_APO = 6
    const val COUNT = 7
}

/** Normalised biquad: a0 == 1. [gainIncluded] tells whether the band gain is inside the coefficients. */
data class Coefs(
    val b0: Double, val b1: Double, val b2: Double,
    val a1: Double, val a2: Double,
    val gainIncluded: Boolean,
)

object Biquad {
    /** Magnitude floor used before converting to dB (MECHANICS: evaluator floor 1e-6). */
    const val MAG_FLOOR = 1e-6

    /**
     * Coefficients for one band. Written from the rules in MECHANICS.md
     * ("Coefficient formulas"): cookbook biquads, A = 10^(gain/40), APO band pass scaled by 10^(gain/20).
     */
    fun coefs(type: Int, freqHz: Double, q: Double, gainDb: Double, rate: Int): Coefs {
        val nyquistSafe = minOf(freqHz, rate / 2.0 - 1.0).coerceAtLeast(1.0)
        val w0 = 2.0 * PI * nyquistSafe / rate
        val cs = cos(w0)
        val sn = sin(w0)
        val qq = q.coerceAtLeast(0.01)
        val alpha = sn / (2.0 * qq)
        var b0: Double; var b1: Double; var b2: Double
        var a0: Double; var a1: Double; var a2: Double
        var included = true
        when (type) {
            FilterType.LOW_PASS -> {
                b1 = 1.0 - cs; b0 = b1 / 2.0; b2 = b0
                a0 = 1.0 + alpha; a1 = -2.0 * cs; a2 = 1.0 - alpha
                included = false
            }
            FilterType.HIGH_PASS -> {
                b0 = (1.0 + cs) / 2.0; b1 = -(1.0 + cs); b2 = b0
                a0 = 1.0 + alpha; a1 = -2.0 * cs; a2 = 1.0 - alpha
                included = false
            }
            FilterType.BAND_PASS, FilterType.BAND_PASS_APO -> {
                b0 = alpha; b1 = 0.0; b2 = -alpha
                a0 = 1.0 + alpha; a1 = -2.0 * cs; a2 = 1.0 - alpha
                if (type == FilterType.BAND_PASS_APO) {
                    val g = 10.0.pow(gainDb / 20.0)
                    b0 *= g; b2 *= g
                } else included = false
            }
            FilterType.PEAKING -> {
                val a = 10.0.pow(gainDb / 40.0)
                b0 = 1.0 + alpha * a; b1 = -2.0 * cs; b2 = 1.0 - alpha * a
                a0 = 1.0 + alpha / a; a1 = -2.0 * cs; a2 = 1.0 - alpha / a
            }
            FilterType.LOW_SHELF -> {
                val a = 10.0.pow(gainDb / 40.0)
                val sq = 2.0 * sqrt(a) * alpha
                b0 = a * ((a + 1) - (a - 1) * cs + sq)
                b1 = 2.0 * a * ((a - 1) - (a + 1) * cs)
                b2 = a * ((a + 1) - (a - 1) * cs - sq)
                a0 = (a + 1) + (a - 1) * cs + sq
                a1 = -2.0 * ((a - 1) + (a + 1) * cs)
                a2 = (a + 1) + (a - 1) * cs - sq
            }
            FilterType.HIGH_SHELF -> {
                val a = 10.0.pow(gainDb / 40.0)
                val sq = 2.0 * sqrt(a) * alpha
                b0 = a * ((a + 1) + (a - 1) * cs + sq)
                b1 = -2.0 * a * ((a - 1) + (a + 1) * cs)
                b2 = a * ((a + 1) + (a - 1) * cs - sq)
                a0 = (a + 1) - (a - 1) * cs + sq
                a1 = 2.0 * ((a - 1) - (a + 1) * cs)
                a2 = (a + 1) - (a - 1) * cs - sq
            }
            else -> return Coefs(1.0, 0.0, 0.0, 0.0, 0.0, true)
        }
        return Coefs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0, included)
    }

    /** |H(e^jw)| at [f] Hz. */
    fun magnitude(c: Coefs, f: Double, rate: Int): Double {
        val w = 2.0 * PI * f / rate
        val c1 = cos(w); val s1 = sin(w)
        val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = c.b0 + c.b1 * c1 + c.b2 * c2
        val ni = -(c.b1 * s1 + c.b2 * s2)
        val dr = 1.0 + c.a1 * c1 + c.a2 * c2
        val di = -(c.a1 * s1 + c.a2 * s2)
        val num = nr * nr + ni * ni
        val den = dr * dr + di * di
        if (den <= 0.0) return 0.0
        val m = num / den
        return if (m <= 0.0) 0.0 else sqrt(m)
    }

    /**
     * Response of one band in dB at frequency f. Bands whose gain is in the coefficients use
     * 20*log10(|H|); the others (low/high/band pass) contribute gainDb * |H| — that is how the
     * tone knobs (low-pass/high-pass bands) become bass and treble boosts.
     */
    fun responseDb(c: Coefs, gainDb: Double, f: Double, rate: Int): Double {
        val m = magnitude(c, f, rate)
        return if (c.gainIncluded) 20.0 * log10(max(m, MAG_FLOOR)) else m * gainDb
    }
}
