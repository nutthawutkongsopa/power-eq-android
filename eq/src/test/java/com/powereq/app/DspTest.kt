package com.powereq.app

import com.powereq.app.data.BuiltInPresets
import com.powereq.app.data.EqBand
import com.powereq.app.data.EqSettings
import com.powereq.app.data.PresetIo
import com.powereq.app.dsp.Biquad
import com.powereq.app.dsp.Curve
import com.powereq.app.dsp.FilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DspTest {
    private fun db(type: Int, f0: Double, q: Double, g: Double, at: Double): Double {
        val c = Biquad.coefs(type, f0, q, g, 48000)
        return Biquad.responseDb(c, g, at, 48000)
    }

    @Test fun peakingHitsGainAtCentre() {
        assertEquals(6.0, db(FilterType.PEAKING, 1000.0, 1.0, 6.0, 1000.0), 0.01)
        assertEquals(-9.0, db(FilterType.PEAKING, 250.0, 2.0, -9.0, 250.0), 0.01)
    }

    @Test fun shelvesReachGainFarAway() {
        assertEquals(6.0, db(FilterType.LOW_SHELF, 200.0, 0.707, 6.0, 20.0), 0.2)
        assertEquals(6.0, db(FilterType.HIGH_SHELF, 4000.0, 0.707, 6.0, 20000.0), 0.3)
    }

    @Test fun toneLowPassScalesByGain() {
        // Low pass "bass" band: gain * |H|, full gain far below the corner, ~0 far above.
        assertEquals(12.0, db(FilterType.LOW_PASS, 90.0, 0.8, 12.0, 20.0), 0.3)
        assertTrue(db(FilterType.LOW_PASS, 90.0, 0.8, 12.0, 5000.0) < 0.1)
    }

    @Test fun flatPresetIsFlat() {
        val s = EqSettings(current = BuiltInPresets.flat())
        val c = Curve.displayDb(s, Curve.logFreqs(50))
        c.forEach { assertEquals(0.0, it, 1e-6) }
    }

    @Test fun envelopeDoesNotSpike() {
        val p = BuiltInPresets.flat().copy(parametric = true, bands = listOf(
            EqBand(FilterType.PEAKING, 1000, 1f, 6f), EqBand(FilterType.PEAKING, 1100, 1f, 6f)))
        val env = Curve.displayDb(EqSettings(current = p, parametricOverlap = 0), doubleArrayOf(1050.0))[0]
        val cas = Curve.displayDb(EqSettings(current = p, parametricOverlap = 1), doubleArrayOf(1050.0))[0]
        assertTrue(cas > 11.0)
        assertTrue(env <= 6.5)
    }

    @Test fun parsesAutoEqText() {
        val t = """
            Preamp: -6.4 dB
            Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
            Filter 2: ON PK Fc 2400 Hz Gain -3.1 dB Q 1.41
            Filter 3: ON HSC Fc 10000 Hz Gain 2.0 dB Q 0.70
        """.trimIndent()
        val p = PresetIo.parseParametric(t, "Test")
        assertNotNull(p)
        p!!
        assertEquals(-6.4f, p.preampDb, 1e-4f)
        assertEquals(3, p.bands.size)
        assertEquals(FilterType.LOW_SHELF, p.bands[0].type)
        assertEquals(2400, p.bands[1].freq)
        assertEquals(1.41f, p.bands[1].q, 1e-4f)
    }

    @Test fun parsesGraphicEq() {
        val p = PresetIo.parseGraphic("GraphicEQ: 20 -1.5; 100 2; 1000 0; 10000 3.5", "G")
        assertNotNull(p)
        assertEquals(4, p!!.graphicFreqs.size)
    }
}
