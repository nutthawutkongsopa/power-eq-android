package com.powereq.app.audio

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.util.Log
import com.powereq.app.data.EqSettings
import com.powereq.app.dsp.Curve
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Applies the settings to every attached audio session with Android's DynamicsProcessing:
 * per-channel input gain (preamp + balance), a many-band EQ sampled from the computed curve,
 * a two-band compressor (MBC) and the limiter. Reverb uses EnvironmentalReverb on the same session.
 *
 * The EQ curve is sampled at [Layout.total] log-spaced bands. When the device caps the bands per
 * stage (128 on the AIDL effect engine of Android 14+), the curve is split: the pre-EQ stage
 * carries the low bands and the post-EQ stage the high ones, each with one flat band covering the
 * other half, so the two stages in series give twice the resolution of one.
 */
class EqEngine(private val newSessionId: () -> Int, private val outputRate: () -> Int = { 48000 }) {
    /** [preN] curve bands in pre-EQ, the rest in post-EQ (0 when one stage holds everything). */
    private data class Layout(val total: Int, val preN: Int) {
        val split get() = preN < total
        val preBands get() = if (split) preN + 1 else total
        val postBands get() = if (split) total - preN + 1 else 0
    }

    private class SessionFx(val session: Int, val dp: DynamicsProcessing, val layout: Layout, var reverb: EnvironmentalReverb?) {
        /** Last values sent to the engine, so an update only sends what changed. */
        val sentPre = Array(CHANNELS) { FloatArray(layout.preBands) { Float.NaN } }
        val sentPost = Array(CHANNELS) { FloatArray(layout.postBands) { Float.NaN } }
        val sentInput = FloatArray(CHANNELS) { Float.NaN }
        var sentLimiter: List<Any>? = null
        var sentMbc: List<Any>? = null
    }

    private val sessions = LinkedHashMap<Int, SessionFx>()
    private var last: EqSettings? = null
    @Volatile var volumeFraction: Float = 0.5f
    /** Most bands one stage may have on this device; found once by [probeStageCap]. */
    private var stageCap: Int? = null

    val attachedSessions: Set<Int> get() = sessions.keys

    /** EQ band gains, rounded to [GAIN_STEP_DB] (0 stays exactly 0, as in the original's qd0.о). */
    private fun g(v: Double): Float = Math.round(v.toFloat().coerceIn(MIN_DB, MAX_DB) / GAIN_STEP_DB) * GAIN_STEP_DB

    /** Input gains, rounded to 0.01 dB. */
    private fun q(v: Float): Float = Math.round(v * 100f) / 100f

    private fun bandCount(s: EqSettings) = if (s.increasedAccuracy) BANDS_ACCURATE else BANDS_NORMAL

    /** Sample rate and FFT size the effect engine runs at (set when a session is attached). */
    @Volatile private var rate = 48000
    @Volatile private var fft = DEFAULT_BLOCK_SAMPLES

    /** FFT size for a frame, as the original computes it (h7.B): next power of two, 8..16384. */
    private fun fftSize(rate: Int, frameMs: Float): Int {
        var n = (rate * frameMs / 1000f).toInt()
        if (n < 8) n = 8 else if (Integer.bitCount(n) != 1) n = Integer.highestOneBit(n) shl 1
        return minOf(n, 16384)
    }

    /**
     * Upper edges of the EQ stage bands, laid out on the engine's FFT bins as the original does
     * (qd0.B): one band per bin at the bottom (edge = (k + 0.1) x bin width, so each band holds
     * exactly bin k), then log-spaced from where a log step becomes wider than one bin, and the
     * last band up to Nyquist. Log-spaced edges instead leave most low bands without a bin and
     * shift and widen the low bells.
     */
    private fun cutoffs(n: Int): FloatArray {
        val bin = rate.toDouble() / fft
        var top = rate / 2.0 - bin
        val limit = minOf(20000.0, top)
        var k = linearBins(n, bin, limit)
        if ((k + 1) * bin < limit) top = limit else k = linearBins(n, bin, top)
        val m = n - k - 2
        val out = FloatArray(n)
        for (i in 0..k) out[i] = ((i + 0.1) * bin).toFloat()
        val base = k * bin
        for (j in 1..m) out[k + j] = (base * Math.pow(top / base, j.toDouble() / m)).toFloat()
        out[n - 1] = rate / 2f
        return out
    }

    /** How many one-bin bands fit before switching to log spacing (qd0.В). */
    private fun linearBins(n: Int, bin: Double, top: Double): Int {
        var k = 2
        while (true) {
            val k1 = k + 1
            val f = k1 * bin
            if (f >= top) return k
            if (Math.ceil(ln(top / f) / Math.log1p(1.0 / k1)) + (k + 3) > n) return k
            k = k1
        }
    }

    /** Gain of each band: the curve averaged (in dB) over the FFT bins the band holds. */
    private fun bandFreqs(cut: FloatArray): Array<DoubleArray> {
        val bin = rate.toDouble() / fft
        return Array(cut.size) { i ->
            val lo = if (i == 0) 0.0 else cut[i - 1].toDouble()
            val hi = cut[i].toDouble()
            val first = Math.floor(lo / bin).toInt() + 1
            val last = Math.floor(hi / bin).toInt()
            if (last >= first) DoubleArray(last - first + 1) { (first + it) * bin }.map { it.coerceAtLeast(Curve.F_MIN / 2) }.toDoubleArray()
            else doubleArrayOf(sqrt(maxOf(lo, 1.0) * hi))
        }
    }

    @Synchronized
    fun attach(session: Int, s: EqSettings) {
        if (sessions.containsKey(session)) return
        var lastError: Throwable? = null
        for (layout in layouts(bandCount(s))) {
            try {
                var dp = create(session, s, layout)
                if (!dp.hasControl()) {
                    // A rejected attempt left a half-built effect holding control of the session;
                    // free it (it is only released on finalization) and build ours again.
                    dp.release()
                    releaseLeaked()
                    dp = create(session, s, layout)
                }
                val fx = SessionFx(session, dp, layout, null)
                sessions[session] = fx
                watch(fx)
                apply(fx, s)
                forceEnabled(fx, s.enabled)
                Log.i(TAG, "attached session=$session bands=${layout.total} pre=${layout.preBands} post=${layout.postBands}")
                return
            } catch (t: Throwable) {
                lastError = t
                releaseLeaked()
            }
        }
        Log.e(TAG, "attach session=$session failed", lastError)
    }

    /** Layouts to try, best first. The per-stage cap comes from [probeStageCap]. */
    private fun layouts(preferred: Int): List<Layout> {
        val cap = stageCap ?: probeStageCap(preferred).also { stageCap = it }
        val caps = listOf(cap) + STAGE_CAPS.filter { it < cap }
        return caps.map { c -> if (preferred <= c) Layout(preferred, preferred) else Layout(minOf(preferred, 2 * c - 2), c - 1) }.distinct()
    }

    /**
     * Finds how many bands one stage may have, on a throwaway session as the original does
     * (DetectPipelineNewModel). A rejected DynamicsProcessing is only freed by the GC and holds
     * control of its session meanwhile, so the probe never runs on a player's session.
     */
    private fun probeStageCap(preferred: Int): Int {
        val scratch = runCatching { newSessionId() }.getOrNull() ?: return STAGE_CAPS.first()
        for (n in listOf(preferred) + STAGE_CAPS.filter { it < preferred }) {
            val ok = runCatching {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, CHANNELS, true, n, false, 0, false, 0, false,
                ).build()
                DynamicsProcessing(0, scratch, cfg).release()
            }.isSuccess
            releaseLeaked()
            if (ok) { Log.i(TAG, "effect engine accepts $n bands per stage"); return n }
        }
        return STAGE_CAPS.last()
    }

    /**
     * The audio server shares one effect per session between handles. When a previous owner of the
     * effect goes away (e.g. our own process restarting) its cleanup can switch the shared effect
     * off, while our handle still believes it's on and so ignores a plain enable. Toggling off and
     * on again resyncs both sides; do it on attach and whenever control comes back to us.
     */
    private fun forceEnabled(fx: SessionFx, want: Boolean) {
        runCatching { fx.dp.enabled = false; if (want) fx.dp.enabled = true }
    }

    private fun watch(fx: SessionFx) {
        fx.dp.setControlStatusListener { _, controlGranted ->
            if (controlGranted) synchronized(this) { if (sessions[fx.session] === fx) forceEnabled(fx, last?.enabled ?: true) }
        }
    }

    /** A DynamicsProcessing whose constructor threw is never returned, so only a GC can release it. */
    private fun releaseLeaked() {
        System.gc()
        System.runFinalization()
    }

    private fun create(session: Int, s: EqSettings, layout: Layout): DynamicsProcessing {
        rate = runCatching { outputRate() }.getOrDefault(48000).takeIf { it in 8000..384000 } ?: 48000
        fft = fftSize(rate, frameMs(s))
        val cut = cutoffs(layout.total)
        val cfgB = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, CHANNELS,
            true, layout.preBands, true, MBC_BANDS, layout.split, layout.postBands, true,
        )
        cfgB.setPreferredFrameDuration(frameMs(s))
        cfgB.setPreEqAllChannelsTo(flatEq(preCutoffs(layout, cut)))
        if (layout.split) cfgB.setPostEqAllChannelsTo(flatEq(postCutoffs(layout, cut)))
        val cfg = cfgB
            .setMbcAllChannelsTo(mbc(s))
            .setLimiterAllChannelsTo(limiter(s))
            .build()
        return DynamicsProcessing(PRIORITY, session, cfg)
    }

    /**
     * Processing block length. DynamicsProcessing works on FFT blocks, so a short block blurs the EQ
     * at low frequencies (a +6 dB bell at 125 Hz came out as +1.4 dB). The original sets 4096
     * samples by default (peq_blocksize, qd0.К), so do the same unless the user picked a size.
     */
    private fun frameMs(s: EqSettings): Float {
        if (s.blockSizeMs > 0f) return s.blockSizeMs
        val rate = runCatching { outputRate() }.getOrDefault(48000).takeIf { it in 8000..384000 } ?: 48000
        return DEFAULT_BLOCK_SAMPLES * 1000f / rate
    }

    private fun flatEq(cut: FloatArray) = DynamicsProcessing.Eq(true, true, cut.size).also { eq ->
        for (i in cut.indices) eq.setBand(i, DynamicsProcessing.EqBand(true, cut[i], 0f))
    }

    /** Pre-EQ: the low curve bands, then one flat band up to the top. */
    private fun preCutoffs(l: Layout, cut: FloatArray) =
        if (!l.split) cut else FloatArray(l.preBands) { if (it < l.preN) cut[it] else cut[l.total - 1] }

    /** Post-EQ: one flat band up to where pre-EQ stopped, then the high curve bands. */
    private fun postCutoffs(l: Layout, cut: FloatArray) =
        FloatArray(l.postBands) { if (it == 0) cut[l.preN - 1] else cut[l.preN + it - 1] }

    @Synchronized
    fun detach(session: Int) {
        sessions.remove(session)?.let { fx ->
            runCatching { fx.dp.enabled = false; fx.dp.release() }
            runCatching { fx.reverb?.release() }
        }
    }

    @Synchronized
    fun releaseAll() {
        sessions.keys.toList().forEach { detach(it) }
    }

    @Synchronized
    fun apply(s: EqSettings) {
        val needRebuild = last?.let { it.increasedAccuracy != s.increasedAccuracy || it.blockSizeMs != s.blockSizeMs } ?: false
        if (needRebuild) {
            val ids = sessions.keys.toList()
            ids.forEach { detach(it) }
            ids.forEach { attach(it, s) }
        } else {
            sessions.values.forEach { apply(it, s) }
        }
        last = s
    }

    private fun limiter(s: EqSettings) = DynamicsProcessing.Limiter(
        true, s.limiterEnabled, 0, LIMITER_ATTACK_MS, s.limiterReleaseMs, LIMITER_RATIO, s.limiterThresholdDb, 0f,
    )

    /**
     * Two-band MBC as in the original (qd0.P): band 0 ends at the compressor Frequency, band 1 covers the
     * rest; when the compressor is on both bands get the same parameters.
     */
    private fun mbcBand(s: EqSettings, cutoff: Float) =
        if (s.compressorEnabled) DynamicsProcessing.MbcBand(
            true, cutoff, s.comprAttackMs, s.comprReleaseMs, s.comprRatio, s.comprThresholdDb,
            s.comprKneeDb, s.comprNoiseGateDb, s.comprExpandRatio, s.comprPreGainDb, s.comprMakeupDb,
        )
        // Some effect engines (the AIDL one on Android 16 vivo) run the MBC stage even when it's
        // disabled, so an "off" compressor must also be neutral: ratio 1, no gate, no gain.
        else DynamicsProcessing.MbcBand(false, cutoff, 1f, 1f, 1f, 0f, 0f, -90f, 1f, 0f, 0f)

    private fun mbc(s: EqSettings) = DynamicsProcessing.Mbc(true, s.compressorEnabled, MBC_BANDS).also {
        it.setBand(0, mbcBand(s, s.comprFreqHz.coerceIn(20f, 20000f)))
        it.setBand(1, mbcBand(s, Curve.F_MAX.toFloat()))
    }

    private fun apply(fx: SessionFx, s: EqSettings) {
        try {
            val dp = fx.dp
            dp.enabled = s.enabled
            if (!s.enabled) { fx.reverb?.enabled = false; return }
            val l = fx.layout
            val n = l.total
            val cut = cutoffs(n)
            val groups = bandFreqs(cut)
            val flat = groups.flatMap { it.toList() }.toDoubleArray()
            val curves = arrayOf(0, 1).map { ch ->
                val v = Curve.curveDb(s, flat, ch)
                var o = 0
                DoubleArray(n) { i -> val g = groups[i]; var sum = 0.0; for (j in g.indices) sum += v[o + j]; o += g.size; sum / g.size }
            }.toTypedArray()
            val pre = preCutoffs(l, cut)
            val post = if (l.split) postCutoffs(l, cut) else null
            for (ch in 0 until CHANNELS) {
                val c = curves[ch]
                for (i in pre.indices) {
                    val gain = if (i < l.preN) g(c[i]) else 0f
                    if (fx.sentPre[ch][i] != gain) {
                        dp.setPreEqBandByChannelIndex(ch, i, DynamicsProcessing.EqBand(true, pre[i], gain))
                        fx.sentPre[ch][i] = gain
                    }
                }
                if (post != null) for (i in post.indices) {
                    val gain = if (i == 0) 0f else g(c[l.preN + i - 1])
                    if (fx.sentPost[ch][i] != gain) {
                        dp.setPostEqBandByChannelIndex(ch, i, DynamicsProcessing.EqBand(true, post[i], gain))
                        fx.sentPost[ch][i] = gain
                    }
                }
            }
            // Preamp, balance and the optional "smooth gains" headroom go to the input gain.
            var preamp = s.current.preampDb
            if (s.smoothGains) {
                val peak = maxOf(curves[0].maxOrNull() ?: 0.0, curves[1].maxOrNull() ?: 0.0).toFloat() + preamp
                if (peak > 0f) preamp -= peak * volumeFraction * volumeFraction
            }
            val b = s.balance.coerceIn(-1f, 1f)
            val att = floatArrayOf(if (b > 0f) balanceDb(b) else 0f, if (b < 0f) balanceDb(-b) else 0f)
            for (ch in 0 until CHANNELS) {
                val v = q(preamp + att[ch])
                if (fx.sentInput[ch] != v) { dp.setInputGainbyChannel(ch, v); fx.sentInput[ch] = v }
            }
            val lim = listOf<Any>(s.limiterEnabled, s.limiterReleaseMs, s.limiterThresholdDb)
            if (fx.sentLimiter != lim) { dp.setLimiterAllChannelsTo(limiter(s)); fx.sentLimiter = lim }
            val mbc = listOf<Any>(
                s.compressorEnabled, s.comprFreqHz, s.comprAttackMs, s.comprReleaseMs, s.comprRatio, s.comprThresholdDb,
                s.comprKneeDb, s.comprNoiseGateDb, s.comprExpandRatio, s.comprPreGainDb, s.comprMakeupDb,
            )
            if (fx.sentMbc != mbc) { dp.setMbcAllChannelsTo(mbc(s)); fx.sentMbc = mbc }
            applyReverb(fx, s)
        } catch (t: Throwable) {
            Log.e(TAG, "apply session=${fx.session} failed", t)
        }
    }

    /** Balance attenuation of the opposite side in dB (estimated law: 20*log10(1-|b|), floor -60 dB). */
    private fun balanceDb(x: Float): Float = if (x >= 0.999f) -60f else (20 * log10(1.0 - x)).toFloat().coerceAtLeast(-60f)

    private fun applyReverb(fx: SessionFx, s: EqSettings) {
        if (!s.reverbEnabled) {
            fx.reverb?.let { runCatching { it.enabled = false } }
            return
        }
        try {
            val r = fx.reverb ?: EnvironmentalReverb(PRIORITY, fx.session).also { fx.reverb = it }
            val p = s.reverb
            // Mapping of the Size/Damp/Fade/Filter/Mix/Pre-delay controls onto EnvironmentalReverb (estimated).
            r.decayTime = (100 + (p.size * 0.6f + p.fade * 0.4f) * 7900).toInt().coerceIn(100, 20000)
            r.decayHFRatio = (2000 - p.damp * 1900).toInt().toShort()
            r.roomHFLevel = (-p.filter * 4000).toInt().toShort()
            r.density = (p.size * 1000).toInt().toShort()
            r.diffusion = (1000 - p.filter * 500).toInt().toShort()
            r.reverbLevel = mb(p.mix, 2000)
            r.reflectionsLevel = mb(p.preDelayMix, 1000)
            r.reflectionsDelay = p.preDelayMs.toInt().coerceIn(0, 300)
            r.reverbDelay = (p.preDelayMs / 3).toInt().coerceIn(0, 100)
            r.roomLevel = 0
            r.enabled = true
        } catch (t: Throwable) {
            Log.w(TAG, "reverb not available on session ${fx.session}", t)
        }
    }

    private fun mb(x: Float, max: Int): Short {
        if (x <= 0.001f) return -9000
        return (2000 * log10(x.toDouble())).toInt().coerceIn(-9000, max).toShort()
    }

    companion object {
        const val TAG = "PowerEqEngine"
        const val CHANNELS = 2
        /** The original creates its DynamicsProcessing with priority 1337. */
        const val PRIORITY = 1337
        /** EQ stage band counts of the original's default pipeline: 300, or 450 with increased accuracy (qd0.<init>). */
        const val BANDS_ACCURATE = 450
        const val BANDS_NORMAL = 300
        /** Per-stage band caps tried in order when the device rejects one stage of the preferred count. */
        val STAGE_CAPS = listOf(128, 64, 32)
        const val MBC_BANDS = 2
        /** Default DynamicsProcessing block, in samples, as in the original (peq_blocksize = 4096). */
        const val DEFAULT_BLOCK_SAMPLES = 4096
        const val LIMITER_ATTACK_MS = 0.000001f
        /** Limiter ratio 768 in the default pipeline mode (qd0.<init>), i.e. a hard ceiling. */
        const val LIMITER_RATIO = 768f
        /**
         * EQ gain resolution. Each changed band costs one binder call (~0.6 ms), so bands that moved by
         * less than this aren't resent while a slider moves; 0.1 dB is far below what anyone can hear.
         */
        const val GAIN_STEP_DB = 0.1f
        const val MIN_DB = -60f
        const val MAX_DB = 30f
    }
}
