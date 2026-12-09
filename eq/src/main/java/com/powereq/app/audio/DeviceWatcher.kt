package com.powereq.app.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.powereq.app.data.EqStore

/** Follows the active output (Bluetooth > USB > wired > speaker) and loads the preset bound to it. */
class DeviceWatcher(private val ctx: Context) {
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())

    private val cb = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh()
    }

    fun start() {
        am.registerAudioDeviceCallback(cb, handler)
        refresh()
    }

    fun stop() = am.unregisterAudioDeviceCallback(cb)

    fun refresh() {
        EqStore.onDeviceChanged(current(am))
    }

    companion object {
        fun describe(d: AudioDeviceInfo): EqStore.DeviceInfo? = when (d.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER ->
                EqStore.DeviceInfo("bt:" + (d.address.ifBlank { d.productName.toString() }), "Bluetooth: " + d.productName)
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY ->
                EqStore.DeviceInfo("usb", "USB: " + d.productName)
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET ->
                EqStore.DeviceInfo("wired", "Wired headphones")
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> EqStore.DeviceInfo("speaker", "Speaker")
            else -> null
        }

        private fun rank(key: String) = when {
            key.startsWith("bt") -> 4
            key == "usb" -> 3
            key == "wired" -> 2
            else -> 1
        }

        fun outputs(am: AudioManager): List<EqStore.DeviceInfo> =
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull { describe(it) }.distinctBy { it.key }

        fun current(am: AudioManager): EqStore.DeviceInfo =
            outputs(am).maxByOrNull { rank(it.key) } ?: EqStore.DeviceInfo("speaker", "Speaker")
    }
}
