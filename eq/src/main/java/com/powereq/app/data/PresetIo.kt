package com.powereq.app.data

import com.powereq.app.dsp.FilterType
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Import/export of presets: AutoEq / EqualizerAPO text, AutoEq project zip, and our own JSON. */
object PresetIo {

    /** Filter codes of EqualizerAPO text -> band type (mapping read from the original's parser). */
    fun typeForCode(code: String): Int? = when (code.uppercase()) {
        "PK", "PEQ", "MODAL" -> FilterType.PEAKING
        "LS", "LSC" -> FilterType.LOW_SHELF
        "HS", "HSC" -> FilterType.HIGH_SHELF
        "LP", "LPQ" -> FilterType.LOW_PASS
        "HP", "HPQ" -> FilterType.HIGH_PASS
        "BP" -> FilterType.BAND_PASS_APO
        else -> null
    }

    private val numRe = Regex("[-+]?[0-9]*\\.?[0-9]+(?:[eE][-+]?[0-9]+)?")

    private fun numberAfter(line: String, key: String): Double? {
        val i = Regex("(?i)\\b$key\\b").find(line) ?: return null
        return numRe.find(line, i.range.last + 1)?.value?.toDoubleOrNull()
    }

    /** "Preamp: -6.2 dB" + "Filter 1: ON PK Fc 105 Hz Gain -2.3 dB Q 0.70" lines. */
    fun parseParametric(text: String, name: String, kind: Int = PresetKind.USER, id: Long = newId()): Preset? {
        var preamp = 0.0
        val bands = ArrayList<EqBand>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("Preamp:", ignoreCase = true)) {
                numRe.find(line, 7)?.value?.toDoubleOrNull()?.let { preamp = it }
                continue
            }
            if (!line.startsWith("Filter", ignoreCase = true)) continue
            val colon = line.indexOf(':')
            if (colon < 0) continue
            val rest = line.substring(colon + 1).trim().split(Regex("\\s+"))
            if (rest.size < 2 || !rest[0].equals("ON", ignoreCase = true)) continue
            val type = typeForCode(rest[1]) ?: continue
            val fc = numberAfter(line, "Fc") ?: continue
            val gain = numberAfter(line, "Gain") ?: 0.0
            val q = numberAfter(line, "Q") ?: Limits.DEFAULT_PARAM_Q.toDouble()
            bands += EqBand(type, fc.toInt(), q.toFloat(), gain.toFloat()).clamped()
            if (bands.size == Limits.MAX_PARAM_BANDS) break
        }
        if (bands.isEmpty()) return null
        return Preset(
            id = id, name = name, kind = kind, parametric = true, bands = bands,
            preampDb = preamp.toFloat().coerceIn(-30f, 15f), forceCascade = kind == PresetKind.AUTO_EQ,
        )
    }

    /** "GraphicEQ: 20 -1.2; 21 -1.3; ..." -> graphic preset. */
    fun parseGraphic(text: String, name: String, kind: Int = PresetKind.USER, id: Long = newId()): Preset? {
        val start = text.indexOf("GraphicEQ:", ignoreCase = true)
        if (start < 0) return null
        val fs = ArrayList<Float>(); val gs = ArrayList<Float>()
        for (pair in text.substring(start + 10).split(';')) {
            val nums = numRe.findAll(pair).map { it.value.toFloat() }.toList()
            if (nums.size >= 2 && nums[0] > 0f) { fs += nums[0]; gs += nums[1].coerceIn(-Limits.GAIN_DB, Limits.GAIN_DB) }
        }
        if (fs.size < 2) return null
        return Preset(id = id, name = name, kind = kind, parametric = false, graphicFreqs = fs, graphicGains = gs)
    }

    fun parseText(text: String, name: String, kind: Int = PresetKind.USER): Preset? =
        parseParametric(text, name, kind) ?: parseGraphic(text, name, kind)

    /** A zip of the AutoEq project (or any zip with *ParametricEQ.txt files). */
    fun parseAutoEqZip(input: InputStream): List<Preset> {
        val out = ArrayList<Preset>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val n = e.name.substringAfterLast('/')
                if (!e.isDirectory && n.endsWith("ParametricEQ.txt", ignoreCase = true)) {
                    val name = n.removeSuffix("ParametricEQ.txt").removeSuffix(" ").ifBlank { e.name }
                    val text = zip.readBytes().toString(Charsets.UTF_8)
                    parseParametric(text, name, PresetKind.AUTO_EQ, newId())?.let { out += it }
                }
            }
        }
        return out
    }

    fun exportJson(presets: List<Preset>): String =
        JSONObject().put("format", "powereq-presets").put("version", 1)
            .put("presets", JSONArray(presets.map { it.toJson() })).toString(2)

    fun importJson(text: String): List<Preset> {
        val arr = JSONObject(text).optJSONArray("presets") ?: return emptyList()
        return List(arr.length()) { Preset.fromJson(arr.getJSONObject(it)).copy(id = newId()) }
            .map { if (it.kind == PresetKind.BUILT_IN) it.copy(kind = PresetKind.USER) else it }
    }

    fun toApoText(p: Preset): String = buildString {
        append("Preamp: ").append("%.1f".format(p.preampDb)).append(" dB\n")
        val codes = arrayOf("LPQ", "HPQ", "BP", "PK", "LSC", "HSC", "BP")
        p.bands.forEachIndexed { i, b ->
            append("Filter ${i + 1}: ON ${codes[b.type]} Fc ${b.freq} Hz Gain ${"%.1f".format(b.gainDb)} dB Q ${"%.2f".format(b.q)}\n")
        }
    }

    private var last = 0L
    @Synchronized
    fun newId(): Long {
        val t = System.currentTimeMillis() * 1000
        last = if (t > last) t else last + 1
        return last
    }
}
