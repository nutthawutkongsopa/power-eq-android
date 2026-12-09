package com.powereq.app.data

import com.powereq.app.dsp.FilterType
import org.json.JSONArray
import org.json.JSONObject

/** Limits read from the original band model (MECHANICS.md "Band limits"). */
object Limits {
    const val GAIN_DB = 15f            // graphic/parametric gain = normalised * 15 dB
    const val BASS_MAX_DB = 22.5f      // tone low-pass band (type 0, not an EQ band)
    const val TREBLE_MAX_DB = 15f
    const val FREQ_MIN = 1
    const val FREQ_MAX = 24000
    const val Q_MIN = 0.1f
    const val Q_MAX = 12f
    const val MAX_PARAM_BANDS = 64     // parser stops at 64 bands
    const val BASS_FREQ_MIN = 20f; const val BASS_FREQ_MAX = 250f; const val BASS_FREQ_DEF = 90f
    const val TREBLE_FREQ_MIN = 5000f; const val TREBLE_FREQ_MAX = 15000f; const val TREBLE_FREQ_DEF = 10000f
    const val TONE_Q_MIN = 0.1f; const val TONE_Q_MAX = 2f
    const val BASS_Q_DEF = 0.8f; const val TREBLE_Q_DEF = 0.6f
    const val DEFAULT_PARAM_Q = 0.707107f
    val GRAPHIC_BAND_COUNTS = intArrayOf(5, 10, 12, 15, 16, 24, 31, 32)
    val GRAPHIC_BAND_LABELS = arrayOf("5", "10 (ISO)", "12", "15 (ISO)", "16", "24", "31 (ISO)", "32")
}

/** Channels a parametric band applies to: 0 = L+R, 1 = L, 2 = R. */
data class EqBand(
    val type: Int = FilterType.PEAKING,
    val freq: Int = 1000,
    val q: Float = Limits.DEFAULT_PARAM_Q,
    val gainDb: Float = 0f,
    val channels: Int = 0,
    val enabled: Boolean = true,
) {
    fun clamped() = copy(
        type = type.coerceIn(0, FilterType.COUNT - 1),
        freq = freq.coerceIn(Limits.FREQ_MIN, Limits.FREQ_MAX),
        q = q.coerceIn(Limits.Q_MIN, Limits.Q_MAX),
        gainDb = gainDb.coerceIn(-Limits.GAIN_DB, Limits.GAIN_DB),
        channels = channels.coerceIn(0, 2),
    )

    fun toJson() = JSONObject().apply {
        put("t", type); put("f", freq); put("q", q.toDouble()); put("g", gainDb.toDouble())
        put("c", channels); put("e", enabled)
    }

    companion object {
        fun fromJson(o: JSONObject) = EqBand(
            o.optInt("t", 3), o.optInt("f", 1000), o.optDouble("q", 0.707).toFloat(),
            o.optDouble("g", 0.0).toFloat(), o.optInt("c", 0), o.optBoolean("e", true),
        ).clamped()
    }
}

object PresetKind {
    const val USER = 0
    const val BUILT_IN = 1
    const val AUTO_EQ = 2
}

/**
 * A preset. Graphic presets store gains at [graphicFreqs] (dB); they are re-sampled onto whatever
 * band layout is active. Parametric presets store [bands].
 */
data class Preset(
    val id: Long,
    val name: String,
    val kind: Int = PresetKind.USER,
    val parametric: Boolean = false,
    val graphicFreqs: List<Float> = emptyList(),
    val graphicGains: List<Float> = emptyList(),
    val bands: List<EqBand> = emptyList(),
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val preampDb: Float = 0f,
    /** Parametric presets from AutoEq always use the Cascade mode. */
    val forceCascade: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("kind", kind); put("param", parametric)
        put("ff", JSONArray(graphicFreqs.map { it.toDouble() }))
        put("gg", JSONArray(graphicGains.map { it.toDouble() }))
        put("bands", JSONArray(bands.map { it.toJson() }))
        put("bass", bassDb.toDouble()); put("treble", trebleDb.toDouble()); put("preamp", preampDb.toDouble())
        put("cascade", forceCascade)
    }

    companion object {
        fun fromJson(o: JSONObject): Preset {
            fun floats(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.optDouble(it, 0.0).toFloat() }
            val b = o.optJSONArray("bands")
            return Preset(
                id = o.optLong("id"),
                name = o.optString("name", "Preset"),
                kind = o.optInt("kind", PresetKind.USER),
                parametric = o.optBoolean("param", false),
                graphicFreqs = floats(o.optJSONArray("ff")),
                graphicGains = floats(o.optJSONArray("gg")),
                bands = if (b == null) emptyList() else List(b.length()) { EqBand.fromJson(b.getJSONObject(it)) },
                bassDb = o.optDouble("bass", 0.0).toFloat(),
                trebleDb = o.optDouble("treble", 0.0).toFloat(),
                preampDb = o.optDouble("preamp", 0.0).toFloat(),
                forceCascade = o.optBoolean("cascade", false),
            )
        }
    }
}

data class ReverbParams(
    val size: Float = 0.5f,      // 0..1
    val damp: Float = 0.5f,      // 0..1
    val fade: Float = 0.5f,      // 0..1
    val filter: Float = 0.5f,    // 0..1
    val mix: Float = 0.3f,       // 0..1
    val preDelayMs: Float = 20f, // 0..300
    val preDelayMix: Float = 0.3f,
) {
    fun toJson() = JSONObject().apply {
        put("size", size.toDouble()); put("damp", damp.toDouble()); put("fade", fade.toDouble())
        put("filter", filter.toDouble()); put("mix", mix.toDouble()); put("pd", preDelayMs.toDouble())
        put("pdm", preDelayMix.toDouble())
    }

    companion object {
        fun fromJson(o: JSONObject?) = if (o == null) ReverbParams() else ReverbParams(
            o.optDouble("size", .5).toFloat(), o.optDouble("damp", .5).toFloat(), o.optDouble("fade", .5).toFloat(),
            o.optDouble("filter", .5).toFloat(), o.optDouble("mix", .3).toFloat(), o.optDouble("pd", 20.0).toFloat(),
            o.optDouble("pdm", .3).toFloat(),
        )
    }
}

data class EqSettings(
    val enabled: Boolean = true,
    val eqEnabled: Boolean = true,
    val toneEnabled: Boolean = true,
    val limiterEnabled: Boolean = true,
    val compressorEnabled: Boolean = false,
    val reverbEnabled: Boolean = false,
    val globalMode: Boolean = false,
    val visualizer: Boolean = false,
    val presetId: Long = BuiltInPresets.FLAT_ID,
    val modified: Boolean = false,
    val current: Preset = BuiltInPresets.flat(),
    // graphic layout
    val graphicBandCount: Int = 10,
    val customBands: Boolean = false,
    val customBandsNum: Int = 10,
    val customFirstHz: Int = 20,
    val customLastHz: Int = 16000,
    /** 0 = Envelope, 1 = Cascade (order of the original's overlap list). */
    val graphicOverlap: Int = 0,
    val parametricOverlap: Int = 1,
    // tone
    val bassFreq: Float = Limits.BASS_FREQ_DEF,
    val bassQ: Float = Limits.BASS_Q_DEF,
    val trebleFreq: Float = Limits.TREBLE_FREQ_DEF,
    val trebleQ: Float = Limits.TREBLE_Q_DEF,
    // volume tab
    val balance: Float = 0f,
    val limiterThresholdDb: Float = 0f,
    val limiterReleaseMs: Float = 75f,
    // Compressor defaults/ranges from the original's parameter table (qc0.<clinit>).
    val comprThresholdDb: Float = -50f,
    val comprRatio: Float = 8.7f,
    val comprAttackMs: Float = 2.5f,
    val comprReleaseMs: Float = 17f,
    val comprKneeDb: Float = 4f,
    val comprMakeupDb: Float = 35f,
    val comprExpandRatio: Float = 1f,
    val comprNoiseGateDb: Float = -90f,
    val comprPreGainDb: Float = 0f,
    val comprFreqHz: Float = 20000f,
    // reverb
    val reverbPreset: Int = 0,
    val reverb: ReverbParams = ReverbPresets.list[0].second,
    // engine / ui
    val increasedAccuracy: Boolean = false,
    /** 0 = Auto (system default frame duration), as in the original's default pipeline mode. */
    val blockSizeMs: Float = 0f,
    val smoothGains: Boolean = true,
    /** 0 hidden, 1 dB, 2 % */
    val labels: Int = 1,
    /** 0 system, 1 dark, 2 light */
    val theme: Int = 1,
    val accent: Int = 0,
    val autosave: Boolean = true,
    val suggestAutoEq: Boolean = true,
) {
    fun graphicFreqs(): List<Float> = GraphicLayout.freqs(this)

    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled); put("eq", eqEnabled); put("tone", toneEnabled); put("lim", limiterEnabled)
        put("compr", compressorEnabled); put("rev", reverbEnabled); put("global", globalMode); put("vis", visualizer)
        put("presetId", presetId); put("modified", modified); put("current", current.toJson())
        put("gbc", graphicBandCount); put("cb", customBands); put("cbn", customBandsNum)
        put("cbf", customFirstHz); put("cbl", customLastHz); put("go", graphicOverlap); put("po", parametricOverlap)
        put("bf", bassFreq.toDouble()); put("bq", bassQ.toDouble()); put("tf", trebleFreq.toDouble()); put("tq", trebleQ.toDouble())
        put("bal", balance.toDouble()); put("lt", limiterThresholdDb.toDouble()); put("lr", limiterReleaseMs.toDouble())
        put("ct", comprThresholdDb.toDouble()); put("cr", comprRatio.toDouble()); put("ca", comprAttackMs.toDouble())
        put("crl", comprReleaseMs.toDouble()); put("ck", comprKneeDb.toDouble()); put("cm", comprMakeupDb.toDouble())
        put("ce", comprExpandRatio.toDouble()); put("cn", comprNoiseGateDb.toDouble()); put("cp", comprPreGainDb.toDouble()); put("cf", comprFreqHz.toDouble())
        put("rp", reverbPreset); put("reverb", reverb.toJson())
        put("acc", increasedAccuracy); put("bs", blockSizeMs.toDouble()); put("smooth", smoothGains)
        put("labels", labels); put("theme", theme); put("accent", accent); put("autosave", autosave)
        put("sugg", suggestAutoEq)
    }

    companion object {
        fun fromJson(o: JSONObject): EqSettings {
            val d = EqSettings()
            fun f(k: String, def: Float) = o.optDouble(k, def.toDouble()).toFloat()
            return EqSettings(
                enabled = o.optBoolean("enabled", d.enabled), eqEnabled = o.optBoolean("eq", d.eqEnabled),
                toneEnabled = o.optBoolean("tone", d.toneEnabled), limiterEnabled = o.optBoolean("lim", d.limiterEnabled),
                compressorEnabled = o.optBoolean("compr", d.compressorEnabled), reverbEnabled = o.optBoolean("rev", d.reverbEnabled),
                globalMode = o.optBoolean("global", d.globalMode), visualizer = o.optBoolean("vis", d.visualizer),
                presetId = o.optLong("presetId", d.presetId), modified = o.optBoolean("modified", false),
                current = o.optJSONObject("current")?.let { Preset.fromJson(it) } ?: d.current,
                graphicBandCount = o.optInt("gbc", d.graphicBandCount), customBands = o.optBoolean("cb", false),
                customBandsNum = o.optInt("cbn", d.customBandsNum), customFirstHz = o.optInt("cbf", d.customFirstHz),
                customLastHz = o.optInt("cbl", d.customLastHz), graphicOverlap = o.optInt("go", d.graphicOverlap),
                parametricOverlap = o.optInt("po", d.parametricOverlap),
                bassFreq = f("bf", d.bassFreq), bassQ = f("bq", d.bassQ), trebleFreq = f("tf", d.trebleFreq), trebleQ = f("tq", d.trebleQ),
                balance = f("bal", 0f), limiterThresholdDb = f("lt", d.limiterThresholdDb), limiterReleaseMs = f("lr", d.limiterReleaseMs),
                comprThresholdDb = f("ct", d.comprThresholdDb), comprRatio = f("cr", d.comprRatio), comprAttackMs = f("ca", d.comprAttackMs),
                comprReleaseMs = f("crl", d.comprReleaseMs), comprKneeDb = f("ck", d.comprKneeDb), comprMakeupDb = f("cm", d.comprMakeupDb),
                comprExpandRatio = f("ce", d.comprExpandRatio), comprNoiseGateDb = f("cn", d.comprNoiseGateDb),
                comprPreGainDb = f("cp", d.comprPreGainDb), comprFreqHz = f("cf", d.comprFreqHz),
                reverbPreset = o.optInt("rp", 0), reverb = ReverbParams.fromJson(o.optJSONObject("reverb")),
                increasedAccuracy = o.optBoolean("acc", false), blockSizeMs = f("bs", d.blockSizeMs),
                smoothGains = o.optBoolean("smooth", true), labels = o.optInt("labels", 1), theme = o.optInt("theme", 1),
                accent = o.optInt("accent", 0), autosave = o.optBoolean("autosave", true), suggestAutoEq = o.optBoolean("sugg", true),
            )
        }
    }
}

object ReverbPresets {
    /** Names from the original's reverb preset list; parameter values are estimates. */
    val list: List<Pair<String, ReverbParams>> = listOf(
        "Auditorium" to ReverbParams(0.75f, 0.45f, 0.6f, 0.5f, 0.35f, 40f, 0.3f),
        "Great Hall" to ReverbParams(0.9f, 0.35f, 0.75f, 0.45f, 0.4f, 60f, 0.35f),
        "Small Room" to ReverbParams(0.25f, 0.6f, 0.3f, 0.6f, 0.25f, 8f, 0.4f),
        "Echo" to ReverbParams(0.5f, 0.2f, 0.85f, 0.4f, 0.35f, 250f, 0.6f),
        "Light Reverb" to ReverbParams(0.4f, 0.5f, 0.4f, 0.5f, 0.15f, 15f, 0.2f),
        "Scene" to ReverbParams(0.65f, 0.4f, 0.55f, 0.55f, 0.3f, 30f, 0.3f),
        "Stadium" to ReverbParams(1f, 0.3f, 0.9f, 0.4f, 0.45f, 120f, 0.4f),
        "Studio" to ReverbParams(0.35f, 0.55f, 0.35f, 0.55f, 0.2f, 10f, 0.25f),
    )
}
