package com.powereq.app.audio

import android.media.audiofx.Visualizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.exp

/** Spectrum bars for the graph, from Android's Visualizer (capture size 1024 as in the original). */
object Spectrum {
    const val BARS = 48
    val bars = MutableStateFlow(FloatArray(BARS))

    private var vis: Visualizer? = null
    private var session = -1

    @Synchronized
    fun start(sessionId: Int) {
        if (vis != null && session == sessionId) return
        stop()
        try {
            val v = Visualizer(sessionId)
            v.captureSize = 1024
            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
            val rate = Visualizer.getMaxCaptureRate()
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) bars.value = toBars(fft, samplingRate / 1000)
                }
            }, rate, false, true)
            v.enabled = true
            vis = v
            session = sessionId
        } catch (t: Throwable) {
            Log.w("PowerEqSpectrum", "visualizer unavailable", t)
            vis = null
        }
    }

    @Synchronized
    fun stop() {
        vis?.let { runCatching { it.enabled = false; it.release() } }
        vis = null
        session = -1
        bars.value = FloatArray(BARS)
    }

    /** Log-spaced bars from 20 Hz to 20 kHz, 0..1 for -60..0 dB. */
    private fun toBars(fft: ByteArray, rate: Int): FloatArray {
        val n = fft.size / 2
        val sr = if (rate > 0) rate else 48000
        val prev = bars.value
        val out = FloatArray(BARS)
        val a = ln(20.0); val b = ln(20000.0)
        for (i in 0 until BARS) {
            val f0 = exp(a + (b - a) * i / BARS); val f1 = exp(a + (b - a) * (i + 1) / BARS)
            val k0 = (f0 / (sr / 2.0) * n).toInt().coerceIn(1, n - 1)
            val k1 = (f1 / (sr / 2.0) * n).toInt().coerceIn(k0, n - 1)
            var m = 0.0
            for (k in k0..k1) m = maxOf(m, hypot(fft[2 * k].toDouble(), fft[2 * k + 1].toDouble()))
            val db = 20 * log10((m / 128.0).coerceAtLeast(1e-4))
            val v = ((db + 60) / 60).toFloat().coerceIn(0f, 1f)
            out[i] = maxOf(v, prev[i] * 0.85f)
        }
        return out
    }
}
