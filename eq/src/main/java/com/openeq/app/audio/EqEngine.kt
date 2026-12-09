package com.openeq.app.audio

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.util.Log
import com.openeq.app.data.EqSettings
import com.openeq.app.dsp.Curve
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Applies the settings to every attached audio session with Android's DynamicsProcessing:
 * per-channel input gain (preamp + balance), a many-band EQ stage sampled from the computed curve,
 * a one-band compressor (MBC) and the limiter. Reverb uses EnvironmentalReverb on the same session.
 */
class EqEngine {
    private class SessionFx(val session: Int, val dp: DynamicsProcessing, val bandCount: Int, var reverb: EnvironmentalReverb?)

    private val sessions = LinkedHashMap<Int, SessionFx>()
    private var last: EqSettings? = null
    var volumeFraction: Float = 0.5f

    val attachedSessions: Set<Int> get() = sessions.keys

    /** Gains within +-0.005 dB are sent as exactly 0 (qd0.о). */
    private fun g(v: Double): Float = if (v > -0.005 && v < 0.005) 0f else v.toFloat().coerceIn(MIN_DB, MAX_DB)

    private fun bandCount(s: EqSettings) = if (s.increasedAccuracy) BANDS_ACCURATE else BANDS_NORMAL

    /** Upper edges of the EQ stage bands, log-spaced up to the 24 kHz graph limit. */
    private fun cutoffs(n: Int): FloatArray {
        val a = ln(Curve.F_MIN); val b = ln(Curve.F_MAX)
        return FloatArray(n) { exp(a + (b - a) * (it + 1) / n).toFloat() }
    }

    @Synchronized
    fun attach(session: Int, s: EqSettings) {
        if (sessions.containsKey(session)) return
        val n = bandCount(s)
        try {
            val eq = DynamicsProcessing.Eq(true, true, n)
            val cut = cutoffs(n)
            for (i in 0 until n) eq.setBand(i, DynamicsProcessing.EqBand(true, cut[i], 0f))
            val cfgB = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, CHANNELS,
                true, n, true, MBC_BANDS, false, 0, true,
            )
            if (s.blockSizeMs > 0f) cfgB.setPreferredFrameDuration(s.blockSizeMs)
            val cfg = cfgB
                .setPreEqAllChannelsTo(eq)
                .setMbcAllChannelsTo(mbc(s))
                .setLimiterAllChannelsTo(limiter(s))
                .build()
            val dp = DynamicsProcessing(PRIORITY, session, cfg)
            val fx = SessionFx(session, dp, n, null)
            sessions[session] = fx
            apply(fx, s, force = true)
        } catch (t: Throwable) {
            Log.e(TAG, "attach session=$session failed", t)
        }
    }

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
            sessions.values.forEach { apply(it, s, force = false) }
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
    private fun mbcBand(s: EqSettings, cutoff: Float) = DynamicsProcessing.MbcBand(
        true, cutoff, s.comprAttackMs, s.comprReleaseMs, s.comprRatio, s.comprThresholdDb,
        s.comprKneeDb, s.comprNoiseGateDb, s.comprExpandRatio, s.comprPreGainDb, s.comprMakeupDb,
    )

    private fun mbc(s: EqSettings) = DynamicsProcessing.Mbc(true, s.compressorEnabled, MBC_BANDS).also {
        it.setBand(0, mbcBand(s, s.comprFreqHz.coerceIn(20f, 20000f)))
        it.setBand(1, mbcBand(s, Curve.F_MAX.toFloat()))
    }

    private fun apply(fx: SessionFx, s: EqSettings, force: Boolean) {
        try {
            val dp = fx.dp
            dp.enabled = s.enabled
            if (!s.enabled) { fx.reverb?.enabled = false; return }
            val n = fx.bandCount
            val cut = cutoffs(n)
            val centres = DoubleArray(n) { i ->
                val lo = if (i == 0) Curve.F_MIN else cut[i - 1].toDouble()
                sqrt(lo * cut[i])
            }
            val left = Curve.curveDb(s, centres, 0)
            val right = Curve.curveDb(s, centres, 1)
            for (i in 0 until n) {
                dp.setPreEqBandByChannelIndex(0, i, DynamicsProcessing.EqBand(true, cut[i], g(left[i])))
                dp.setPreEqBandByChannelIndex(1, i, DynamicsProcessing.EqBand(true, cut[i], g(right[i])))
            }
            // Preamp, balance and the optional "smooth gains" headroom go to the input gain.
            var pre = s.current.preampDb
            if (s.smoothGains) {
                val peak = maxOf(left.maxOrNull() ?: 0.0, right.maxOrNull() ?: 0.0).toFloat() + pre
                if (peak > 0f) pre -= peak * volumeFraction * volumeFraction
            }
            val b = s.balance.coerceIn(-1f, 1f)
            val lAtt = if (b > 0f) balanceDb(b) else 0f
            val rAtt = if (b < 0f) balanceDb(-b) else 0f
            dp.setInputGainbyChannel(0, pre + lAtt)
            dp.setInputGainbyChannel(1, pre + rAtt)
            dp.setLimiterAllChannelsTo(limiter(s))
            dp.setMbcAllChannelsTo(mbc(s))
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
        const val TAG = "OpenEqEngine"
        const val CHANNELS = 2
        /** The original creates its DynamicsProcessing with priority 1337. */
        const val PRIORITY = 1337
        /** EQ stage band counts of the original's default pipeline: 300, or 450 with increased accuracy (qd0.<init>). */
        const val BANDS_ACCURATE = 450
        const val BANDS_NORMAL = 300
        const val MBC_BANDS = 2
        const val LIMITER_ATTACK_MS = 0.000001f
        /** Limiter ratio 768 in the default pipeline mode (qd0.<init>), i.e. a hard ceiling. */
        const val LIMITER_RATIO = 768f
        const val MIN_DB = -60f
        const val MAX_DB = 30f
    }
}
