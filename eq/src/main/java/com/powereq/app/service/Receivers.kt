package com.powereq.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.powereq.app.data.EqStore

/** Players announce their audio sessions with these broadcasts. */
class SessionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        EqStore.init(context)
        val action = when (intent.action) {
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> EqService.ACTION_OPEN
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> EqService.ACTION_CLOSE
            else -> return
        }
        // Android 12+ doesn't let a broadcast start a foreground service while the app is in the
        // background, so hand the session to the running service directly, or keep it for later.
        EqService.instance?.let { it.handleSessionIntent(intent); return }
        val session = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioManager.ERROR)
        if (session != AudioManager.ERROR) synchronized(EqService.pending) {
            if (action == EqService.ACTION_OPEN)
                EqService.pending[session] = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "player"
            else EqService.pending.remove(session)
        }
        if (action == EqService.ACTION_OPEN) EqService.start(context, action, intent)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        EqStore.init(context)
        if (EqStore.settings.value.enabled) EqService.start(context)
    }
}

/** Quick Settings tile: tap toggles the equalizer. */
class EqTileService : TileService() {
    override fun onStartListening() {
        EqStore.init(this)
        refresh()
    }

    override fun onClick() {
        EqStore.init(this)
        EqStore.update { it.copy(enabled = !it.enabled) }
        EqService.start(this)
        refresh()
    }

    private fun refresh() {
        val t = qsTile ?: return
        val s = EqStore.settings.value
        t.state = if (s.enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (android.os.Build.VERSION.SDK_INT >= 29) t.subtitle = s.current.name
        t.updateTile()
    }
}
