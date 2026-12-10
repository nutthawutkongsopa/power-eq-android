package com.powereq.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Single source of truth for settings, presets and per-device bindings. */
object EqStore {
    private lateinit var prefs: SharedPreferences
    private lateinit var presetsFile: File

    private val _settings = MutableStateFlow(EqSettings())
    val settings: StateFlow<EqSettings> = _settings.asStateFlow()

    /** User + AutoEq presets (built-ins come from code). */
    private val _saved = MutableStateFlow<List<Preset>>(emptyList())
    val saved: StateFlow<List<Preset>> = _saved.asStateFlow()

    /** device key -> preset id. Keys: speaker, wired, usb, bt, bt:<address>. */
    private val _bindings = MutableStateFlow<Map<String, Long>>(emptyMap())
    val bindings: StateFlow<Map<String, Long>> = _bindings.asStateFlow()

    private val _dismissed = MutableStateFlow<Set<String>>(emptySet())
    val dismissedSuggestions: StateFlow<Set<String>> = _dismissed.asStateFlow()

    /** Output currently in use (set by the device watcher). */
    val activeDevice = MutableStateFlow(DeviceInfo("speaker", "Speaker"))

    data class DeviceInfo(val key: String, val label: String)

    private var ready = false

    @Synchronized
    fun init(ctx: Context) {
        if (ready) return
        prefs = ctx.getSharedPreferences("powereq", Context.MODE_PRIVATE)
        presetsFile = File(ctx.filesDir, "presets.json")
        prefs.getString("settings", null)?.let { runCatching { _settings.value = EqSettings.fromJson(JSONObject(it)) } }
        if (presetsFile.exists()) runCatching {
            val arr = JSONArray(presetsFile.readText())
            _saved.value = List(arr.length()) { Preset.fromJson(arr.getJSONObject(it)) }
        }
        prefs.getString("bindings", null)?.let {
            runCatching {
                val o = JSONObject(it)
                _bindings.value = o.keys().asSequence().associateWith { k -> o.getLong(k) }
            }
        }
        _dismissed.value = prefs.getStringSet("dismissed", emptySet())!!.toSet()
        ready = true
    }

    fun allPresets(): List<Preset> = BuiltInPresets.all() + _saved.value

    fun findPreset(id: Long): Preset? = allPresets().firstOrNull { it.id == id }

    // ---- settings ----
    fun update(transform: (EqSettings) -> EqSettings) {
        val n = transform(_settings.value)
        _settings.value = n
        prefs.edit().putString("settings", n.toJson().toString()).apply()
    }

    fun selectPreset(p: Preset) = update { it.copy(presetId = p.id, current = p, modified = false) }

    /** Change the working preset; with autosave, user presets are written back immediately. */
    fun editCurrent(transform: (Preset) -> Preset) {
        val s = _settings.value
        val edited = transform(s.current)
        val isUser = edited.kind == PresetKind.USER && _saved.value.any { it.id == edited.id }
        if (s.autosave && isUser) {
            savePresets(_saved.value.map { if (it.id == edited.id) edited else it })
            update { it.copy(current = edited, modified = false) }
        } else {
            update { it.copy(current = edited, modified = true) }
        }
    }

    /** Set one graphic band gain on the active layout. */
    fun setGraphicGain(index: Int, gainDb: Float) = editCurrent { p ->
        val layout = _settings.value.graphicFreqs()
        val gains = GraphicLayout.gainsOn(p, layout).toMutableList()
        if (index in gains.indices) gains[index] = gainDb.coerceIn(-Limits.GAIN_DB, Limits.GAIN_DB)
        p.copy(parametric = false, graphicFreqs = layout, graphicGains = gains)
    }

    fun resetGains() = editCurrent { p ->
        if (p.parametric) p.copy(bands = p.bands.map { it.copy(gainDb = 0f) }, bassDb = 0f, trebleDb = 0f, preampDb = 0f)
        else p.copy(graphicGains = p.graphicGains.map { 0f }, bassDb = 0f, trebleDb = 0f, preampDb = 0f)
    }

    // ---- presets ----
    private fun savePresets(list: List<Preset>) {
        _saved.value = list
        runCatching { presetsFile.writeText(JSONArray(list.map { it.toJson() }).toString()) }
    }

    /** Same name as a user preset overwrites it (keeping its id, so device bindings stay); built-in/AutoEq names get " (my)". */
    fun saveCurrentAs(input: String): Preset {
        val s = _settings.value
        val base = s.current
        var name = input.trim()
        if (allPresets().any { it.kind != PresetKind.USER && it.name == name }) name += " (my)"
        val old = _saved.value.firstOrNull { it.kind == PresetKind.USER && it.name == name }
        val id = old?.id ?: PresetIo.newId()
        val p = if (base.parametric) base.copy(id = id, name = name, kind = PresetKind.USER)
        else {
            val layout = s.graphicFreqs()
            base.copy(id = id, name = name, kind = PresetKind.USER, graphicFreqs = layout, graphicGains = GraphicLayout.gainsOn(base, layout))
        }
        savePresets(if (old != null) _saved.value.map { if (it.id == id) p else it } else _saved.value + p)
        update { it.copy(presetId = p.id, current = p, modified = false) }
        return p
    }

    fun newParametric(name: String) {
        val p = Preset(PresetIo.newId(), name, PresetKind.USER, parametric = true,
            bands = listOf(EqBand(freq = 100), EqBand(freq = 1000), EqBand(freq = 8000)))
        savePresets(_saved.value + p)
        selectPreset(p)
    }

    fun addPresets(list: List<Preset>, overwriteSameName: Boolean = true): Int {
        if (list.isEmpty()) return 0
        val names = list.map { it.name to it.kind }.toSet()
        val kept = if (overwriteSameName) _saved.value.filterNot { (it.name to it.kind) in names } else _saved.value
        savePresets(kept + list)
        return list.size
    }

    fun rename(p: Preset, name: String) {
        if (p.kind == PresetKind.BUILT_IN) return
        savePresets(_saved.value.map { if (it.id == p.id) it.copy(name = name) else it })
        if (_settings.value.current.id == p.id) update { it.copy(current = it.current.copy(name = name)) }
    }

    fun duplicate(p: Preset) {
        savePresets(_saved.value + p.copy(id = PresetIo.newId(), name = p.name + " (copy)", kind = PresetKind.USER))
    }

    fun delete(p: Preset) {
        if (p.kind == PresetKind.BUILT_IN) return
        savePresets(_saved.value.filterNot { it.id == p.id })
        setBindings(_bindings.value.filterValues { it != p.id })
        if (_settings.value.presetId == p.id) selectPreset(BuiltInPresets.flat())
    }

    fun deleteAllAutoEq() = savePresets(_saved.value.filterNot { it.kind == PresetKind.AUTO_EQ })

    /** Next preset in list order (notification / widget button). */
    fun nextPreset() {
        val all = allPresets()
        if (all.isEmpty()) return
        val i = all.indexOfFirst { it.id == _settings.value.presetId }
        selectPreset(all[(i + 1).mod(all.size)])
    }

    // ---- device bindings ----
    private fun setBindings(m: Map<String, Long>) {
        _bindings.value = m
        val o = JSONObject(); m.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("bindings", o.toString()).apply()
    }

    fun bind(deviceKey: String, presetId: Long?) =
        setBindings(if (presetId == null) _bindings.value - deviceKey else _bindings.value + (deviceKey to presetId))

    fun dismissSuggestion(deviceKey: String) {
        _dismissed.value = _dismissed.value + deviceKey
        prefs.edit().putStringSet("dismissed", _dismissed.value).apply()
    }

    fun resetDismissed() {
        _dismissed.value = emptySet()
        prefs.edit().putStringSet("dismissed", emptySet()).apply()
    }

    /** Called when the output changes: load the preset bound to it (specific device first). */
    fun onDeviceChanged(info: DeviceInfo) {
        activeDevice.value = info
        val generic = if (info.key.startsWith("bt:")) "bt" else info.key
        val id = _bindings.value[info.key] ?: _bindings.value[generic] ?: return
        val p = findPreset(id) ?: return
        if (_settings.value.presetId != id) selectPreset(p)
    }

    /** AutoEq presets whose name matches the device label (suggestion). */
    fun autoEqSuggestions(label: String): List<Preset> {
        val words = label.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }
        if (words.isEmpty()) return emptyList()
        return _saved.value.filter { it.kind == PresetKind.AUTO_EQ }
            .map { p -> p to words.count { w -> p.name.lowercase().contains(w) } }
            .filter { it.second >= minOf(2, words.size) }
            .sortedByDescending { it.second }
            .take(5).map { it.first }
    }
}
