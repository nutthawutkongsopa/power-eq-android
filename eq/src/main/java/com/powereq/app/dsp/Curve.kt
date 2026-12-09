package com.powereq.app.dsp

import com.powereq.app.data.EqBand
import com.powereq.app.data.EqSettings
import com.powereq.app.data.GraphicLayout
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/** One evaluated filter: coefficients + its gain (for the gain-scaled types). */
class EvalBand(val c: Coefs, val gainDb: Double, val type: Int, private val silent: Boolean = false) {
    private fun raw(f: Double) = Biquad.responseDb(c, gainDb, f, Curve.RATE)
    fun db(f: Double) = if (silent) 0.0 else raw(f)

    /**
     * 0..1 shape used by the Envelope overlap mode. A band at 0 dB has no shape: otherwise flat
     * neighbours dilute a single raised band (measured on the original: one +5.9 dB graphic band
     * gives exactly gain x |H|, not a third of it).
     */
    fun shape(f: Double): Double = when {
        abs(gainDb) <= 1e-9 -> 0.0
        !c.gainIncluded -> Biquad.magnitude(c, f, Curve.RATE)
        type == FilterType.BAND_PASS_APO -> 0.0
        abs(gainDb) > 1e-9 -> (raw(f) / gainDb).coerceIn(0.0, 1.0)
        else -> 0.0
    }
}

object Curve {
    /** Graph/evaluator sample rate and range (MECHANICS: 48000 Hz, 20..24000 Hz). */
    const val RATE = 48000
    const val F_MIN = 20.0
    const val F_MAX = 24000.0

    fun logFreqs(n: Int, fMin: Double = F_MIN, fMax: Double = F_MAX): DoubleArray {
        val a = ln(fMin); val b = ln(fMax)
        return DoubleArray(n) { exp(a + (b - a) * it / (n - 1).coerceAtLeast(1)) }
    }

    fun toneBands(s: EqSettings): List<EvalBand> {
        if (!s.toneEnabled) return emptyList()
        val out = ArrayList<EvalBand>(2)
        if (s.current.bassDb > 0.01f)
            out += EvalBand(Biquad.coefs(FilterType.LOW_PASS, s.bassFreq.toDouble(), s.bassQ.toDouble(), 0.0, RATE), s.current.bassDb.toDouble(), FilterType.LOW_PASS)
        if (s.current.trebleDb > 0.01f)
            out += EvalBand(Biquad.coefs(FilterType.HIGH_PASS, s.trebleFreq.toDouble(), s.trebleQ.toDouble(), 0.0, RATE), s.current.trebleDb.toDouble(), FilterType.HIGH_PASS)
        return out
    }

    /** Graphic bands are Band Pass filters (type 2): dB = gain x |H|, as in the original (hf.А). */
    fun graphicBands(s: EqSettings): List<EvalBand> {
        val fs = s.graphicFreqs()
        val gains = GraphicLayout.gainsOn(s.current, fs)
        val q = GraphicLayout.qFor(fs).toDouble()
        return fs.indices.map { i ->
            EvalBand(Biquad.coefs(FilterType.BAND_PASS, fs[i].toDouble(), q, 0.0, RATE), gains[i].toDouble(), FilterType.BAND_PASS)
        }
    }

    /** channel: 0 = left, 1 = right. */
    fun paramBands(s: EqSettings, channel: Int): List<EvalBand> =
        s.current.bands.filter { it.enabled && (it.channels == 0 || it.channels == channel + 1) }.map { eval(it) }

    fun eval(b: EqBand) = EvalBand(
        Biquad.coefs(b.type, b.freq.toDouble(), b.q.toDouble(), b.gainDb.toDouble(), RATE), b.gainDb.toDouble(), b.type,
    )

    /** Combine bands: Cascade sums dB; Envelope divides by the summed overlap so neighbours never spike. */
    fun combine(bands: List<EvalBand>, f: Double, envelope: Boolean): Double {
        var sum = 0.0
        if (!envelope) {
            for (b in bands) sum += b.db(f)
            return sum
        }
        var shapes = 0.0
        var free = 0.0
        for (b in bands) {
            val d = b.db(f)
            if (b.type == FilterType.BAND_PASS_APO) { free += d; continue }
            sum += d
            shapes += b.shape(f)
        }
        return sum / max(1.0, shapes) + free
    }

    /** EQ + tone curve in dB for a channel (without preamp). */
    fun curveDb(s: EqSettings, freqs: DoubleArray, channel: Int): DoubleArray {
        val tone = toneBands(s)
        val eq: List<EvalBand>
        val envelope: Boolean
        if (!s.eqEnabled) {
            eq = emptyList(); envelope = false
        } else if (s.current.parametric) {
            eq = paramBands(s, channel)
            envelope = s.parametricOverlap == 0 && !s.current.forceCascade
        } else {
            eq = graphicBands(s)
            envelope = s.graphicOverlap == 0
        }
        return DoubleArray(freqs.size) { i ->
            val f = freqs[i]
            var v = combine(eq, f, envelope)
            for (t in tone) v += t.db(f)
            v
        }
    }

    /** Displayed total: both channels averaged, plus preamp. */
    fun displayDb(s: EqSettings, freqs: DoubleArray): DoubleArray {
        val l = curveDb(s, freqs, 0)
        val r = curveDb(s, freqs, 1)
        val pre = s.current.preampDb.toDouble()
        return DoubleArray(freqs.size) { (l[it] + r[it]) / 2.0 + pre }
    }
}
