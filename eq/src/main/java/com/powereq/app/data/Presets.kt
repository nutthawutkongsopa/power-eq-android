package com.powereq.app.data

import com.powereq.app.dsp.FilterType
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

object GraphicLayout {
    /** 10-band layout = the keys of the original's built-in preset strings. */
    val TEN = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    /** ISO 2/3-octave centres. */
    val ISO15 = floatArrayOf(25f, 40f, 63f, 100f, 160f, 250f, 400f, 630f, 1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 16000f)
    /** ISO 1/3-octave centres. */
    val ISO31 = floatArrayOf(
        20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 200f, 250f, 315f, 400f, 500f, 630f,
        800f, 1000f, 1250f, 1600f, 2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f,
    )

    fun logSpaced(n: Int, first: Float, last: Float): List<Float> {
        if (n <= 1) return listOf(first)
        val a = ln(first.toDouble()); val b = ln(last.toDouble())
        return List(n) { exp(a + (b - a) * it / (n - 1)).toFloat() }
    }

    /**
     * Graphic band layout, as the original computes it (hf.А(IIIZ)): first/last frequency per band
     * count, log-spaced centres rounded to whole Hz.
     */
    fun range(n: Int): Pair<Float, Float> = when {
        n < 10 -> 60f to 14000f
        n < 12 -> 31f to 16000f
        n < 15 -> 29.5f to 16000f
        n < 24 -> 25f to 16000f
        n < 31 -> 25f to 20000f
        else -> 15.874f to 20000f
    }

    fun layout(n0: Int, first: Float, last: Float): List<Float> {
        val n = n0.coerceIn(5, 32)
        val lf = kotlin.math.log10(first.toDouble()); val ll = kotlin.math.log10(last.toDouble())
        return List(n) { i -> Math.round(10.0.pow(lf + (ll - lf) * i / (n - 1))).toFloat() }
    }

    fun freqs(s: EqSettings): List<Float> {
        if (s.customBands) return layout(s.customBandsNum, s.customFirstHz.toFloat().coerceIn(5f, 400f), s.customLastHz.toFloat().coerceIn(10000f, 24000f))
        val (f, l) = range(s.graphicBandCount)
        return layout(s.graphicBandCount, f, l)
    }

    /** Graphic band Q grows with the band count: 1.0841 at 5 bands .. 3.33 at 32 bands (hf.А). */
    fun qForCount(n: Int): Float = 1.0841f + (3.33f - 1.0841f) * ((n.coerceIn(5, 32) - 5) / 27f)

    fun qFor(freqs: List<Float>): Float = qForCount(freqs.size)

    /** Linear interpolation in log-frequency of (fs, gs) at f. */
    fun interp(fs: List<Float>, gs: List<Float>, f: Float): Float {
        if (fs.isEmpty() || gs.isEmpty()) return 0f
        val n = minOf(fs.size, gs.size)
        if (f <= fs[0]) return gs[0]
        if (f >= fs[n - 1]) return gs[n - 1]
        for (i in 1 until n) {
            if (f <= fs[i]) {
                val t = (ln(f / fs[i - 1]) / ln(fs[i] / fs[i - 1]))
                return gs[i - 1] + (gs[i] - gs[i - 1]) * t
            }
        }
        return gs[n - 1]
    }

    /** Gains of [p] re-sampled on [layout]. */
    fun gainsOn(p: Preset, layout: List<Float>): List<Float> =
        if (p.graphicFreqs.isEmpty()) List(layout.size) { 0f }
        else layout.map { interp(p.graphicFreqs, p.graphicGains, it) }
}

object BuiltInPresets {
    const val FLAT_ID = -5L

    /**
     * Built-in graphic presets: normalised gains at 31..16K (x 15 dB), tone bass x 22.5 dB,
     * tone treble x 15 dB, preamp linear. Values from the original's preset table.
     */
    private data class G(val idx: Int, val name: String, val g: FloatArray, val bass: Float = 0f, val treble: Float = 0f, val preamp: Float = 1f)

    private val graphic = listOf(
        G(1, "Bass", floatArrayOf(.39f, .39f, .2f, 0f, -.1f, -.1f, 0f, 0f, 0f, 0f), bass = .15f),
        G(2, "Bass Extreme", floatArrayOf(.4f, .4f, .33f, 0f, -.1f, -.1f, 0f, 0f, 0f, 0f), bass = .60f, preamp = .8f),
        G(3, "Bass & Treble", floatArrayOf(.39f, .39f, .2f, 0f, -.1f, -.1f, 0f, .1f, .39f, .39f), bass = .15f, treble = .20f),
        G(4, "Treble", floatArrayOf(-.2f, -.2f, -.2f, -.2f, -.1f, -.1f, 0f, .42f, .64f, .82f)),
        G(5, "Flat", floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        G(6, "Classical", floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, -.2f, -.2f, -.2f, -.3f)),
        G(7, "Dance", floatArrayOf(.39f, .21f, .141f, 0f, 0f, -.178f, -.132f, -.146f, -.04f, .007f)),
        G(8, "Rock", floatArrayOf(.39f, .213f, .086f, -.199f, -.15f, .15f, .24f, .39f, .39f, .39f)),
        G(9, "Techno", floatArrayOf(.39f, .39f, 0f, -.19f, -.143f, 0f, .24f, .492f, .516f, .499f)),
        G(10, "Phone Speaker", floatArrayOf(-.19f, -.19f, .169f, .241f, .317f, .312f, .399f, .3999f, .2f, .2f), preamp = 1.6f),
        G(11, "Live", floatArrayOf(-.30f, -.25f, .15f, .15f, .15f, .15f, .14f, .1f, .1f, .1f)),
        G(12, "Middle", floatArrayOf(-.30f, -.3f, -.1f, .1f, .3f, .3f, .1f, 0f, -.3f, -.4f)),
        G(13, "Pop", floatArrayOf(.1f, .3f, .39f, .2f, .1f, 0f, 0f, 0f, .1f, .2f)),
        G(14, "Soft", floatArrayOf(.3691548f, .1653552f, .058627367f, -.17592722f, -.3307554f, -.70558697f, -.8295697f, -.8890234f, -.7044911f, -.44787562f)),
        G(15, "Soft Bass", floatArrayOf(.2f, .2f, .2f, 0f, -.2f, -.2f, 0f, 0f, 0f, 0f)),
        G(16, "Soft Treble", floatArrayOf(0f, 0f, -.3f, -.3f, -.3f, -.3f, -.2f, 0f, .3f, .3f)),
    )

    private fun linToDb(x: Float) = (20.0 * kotlin.math.log10(x.toDouble().coerceAtLeast(1e-4))).toFloat()

    private fun fromG(g: G) = Preset(
        id = -g.idx.toLong(), name = g.name, kind = PresetKind.BUILT_IN, parametric = false,
        graphicFreqs = GraphicLayout.TEN.toList(), graphicGains = g.g.map { it * Limits.GAIN_DB },
        bassDb = g.bass * Limits.BASS_MAX_DB, trebleDb = g.treble * Limits.TREBLE_MAX_DB, preampDb = linToDb(g.preamp),
    )

    fun flat() = fromG(graphic.first { it.idx == 5 })

    /** Parametric built-ins (bands read from the original's preset seeding code). */
    private fun parametric(): List<Preset> = listOf(
        Preset(-103, "Bass & Treble (Parametric)", PresetKind.BUILT_IN, parametric = true, bands = listOf(
            EqBand(FilterType.LOW_PASS, 100, 1.03f, 10.5f),
            EqBand(FilterType.HIGH_PASS, 8000, 0.83f, 6.2f),
        )),
        Preset(-117, "Punchy Bass", PresetKind.BUILT_IN, parametric = true, bands = listOf(
            EqBand(FilterType.LOW_PASS, 142, 1.99f, 10.5f),
        )),
        Preset(-115, "Soft Bass (Parametric)", PresetKind.BUILT_IN, parametric = true, bands = listOf(
            EqBand(FilterType.LOW_SHELF, 131, 0.97f, 6.3f),
        )),
        Preset(-118, "Clarity", PresetKind.BUILT_IN, parametric = true, bands = listOf(
            EqBand(FilterType.HIGH_PASS, 3350, 1.25f, 6.0f),
        )),
        // Tone presets: only the tone knobs move (bass 8/15 of 22.5 dB = 12 dB, treble 6 dB).
        Preset(-119, "Tone: Lows", PresetKind.BUILT_IN, parametric = true, bassDb = 8f / 15f * Limits.BASS_MAX_DB),
        Preset(-120, "Tone: Highs", PresetKind.BUILT_IN, parametric = true, trebleDb = 6f),
        Preset(-121, "Tone: Lows & Highs", PresetKind.BUILT_IN, parametric = true, bassDb = 8f / 15f * Limits.BASS_MAX_DB, trebleDb = 6f),
        // Middle and Voice: bands from the original's band helper (hm0.invoke cases 0 and 1).
        Preset(-112, "Middle (Parametric)", PresetKind.BUILT_IN, parametric = true, bands = listOf(
            EqBand(FilterType.BAND_PASS, 1500, 0.72f, 9f),
            EqBand(FilterType.LOW_SHELF, 200, 1.01f, -3.8f),
            EqBand(FilterType.HIGH_SHELF, 12000, 0.6f, -5.4f),
        )),
        Preset(-122, "Voice", PresetKind.BUILT_IN, parametric = true, bands = listOf(
            EqBand(FilterType.BAND_PASS, 505, 1.32f, 3f),
            EqBand(FilterType.BAND_PASS, 1450, 1.022f, 6f),
            EqBand(FilterType.LOW_PASS, 56, 1.05f, -12.9f),
            EqBand(FilterType.HIGH_PASS, 8500, 0.83f, -5.9f),
        )),
    )

    fun all(): List<Preset> = graphic.map { fromG(it) } + parametric()
}
