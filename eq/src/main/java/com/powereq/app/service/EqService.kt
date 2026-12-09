package com.powereq.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.powereq.app.MainActivity
import com.powereq.app.R
import com.powereq.app.audio.DeviceWatcher
import com.powereq.app.audio.EqEngine
import com.powereq.app.audio.Spectrum
import com.powereq.app.data.EqSettings
import com.powereq.app.data.EqStore
import com.powereq.app.widget.EqWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** Keeps the equalizer attached to players' audio sessions while music plays. */
class EqService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val engine = EqEngine(
        newSessionId = { am.generateAudioSessionId() },
        outputRate = { am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000 },
    )
    /** Engine calls take hundreds of ms (one binder call per band), so they run off the main thread. */
    private val engineThread = HandlerThread("eq-engine").apply { start() }
    private val engineHandler = Handler(engineThread.looper)
    private val enginePending = AtomicBoolean(false)
    @Volatile private var wantedSessions: Set<Int> = emptySet()
    private lateinit var watcher: DeviceWatcher
    private lateinit var am: AudioManager
    /** session id -> player package; read from the engine thread too. */
    private val playerSessions = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private var lastShown: Triple<String, Boolean, Boolean>? = null

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = handleSessionIntent(i)
    }
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = updateVolume()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        EqStore.init(this)
        am = getSystemService(AUDIO_SERVICE) as AudioManager
        createChannel()
        startForegroundCompat(buildNotification(EqStore.settings.value))
        watcher = DeviceWatcher(this).also { it.start() }
        val f = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(this, sessionReceiver, f, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(this, volumeReceiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_EXPORTED)
        synchronized(pending) {
            playerSessions.putAll(pending)
            pending.clear()
        }
        updateVolume()
        instance = this
        running.value = true
        scope.launch {
            EqStore.settings.collect { s -> onSettings(s) }
        }
    }

    private fun updateVolume() {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        engine.volumeFraction = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
        scheduleEngine()
    }

    /**
     * Brings the engine up to date with the latest settings. Requests that arrive while an update is
     * running are merged into one, so a moving slider never builds a backlog.
     */
    private fun scheduleEngine() {
        if (!enginePending.compareAndSet(false, true)) return
        engineHandler.post {
            enginePending.set(false)
            val s = EqStore.settings.value
            val wanted = wantedSessions
            (engine.attachedSessions - wanted).forEach { engine.detach(it) }
            (wanted - engine.attachedSessions).forEach { engine.attach(it, s) }
            engine.apply(s)
            attached.value = engine.attachedSessions.associateWith { playerSessions[it] ?: "Global output" }
        }
    }

    private fun onSettings(s: EqSettings) {
        syncSessions(s)
        // Only refresh the notification, widget and tile when what they show changes,
        // not on every slider movement (that would flood the phone's system UI).
        val shown = Triple(s.current.name + "|" + EqStore.activeDevice.value.label, s.enabled, s.modified)
        if (shown != lastShown) {
            lastShown = shown
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(s))
            EqWidgetProvider.updateAll(this)
            runCatching { TileService.requestListeningState(this, ComponentName(this, EqTileService::class.java)) }
        }
        val canVis = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (s.visualizer && canVis && s.enabled) Spectrum.start(0) else Spectrum.stop()
    }

    /** Global mode attaches to the output mix (session 0); otherwise to each player's session. */
    private fun syncSessions(s: EqSettings) {
        wantedSessions = if (s.globalMode) setOf(0) else playerSessions.keys.toSet()
        scheduleEngine()
    }

    internal fun handleSessionIntent(i: Intent) {
        val session = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioManager.ERROR)
        if (session == AudioManager.ERROR) return
        val pkg = i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "player"
        when (i.action) {
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, ACTION_OPEN -> playerSessions[session] = pkg
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, ACTION_CLOSE -> playerSessions.remove(session)
        }
        syncSessions(EqStore.settings.value)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> EqStore.update { it.copy(enabled = !it.enabled) }
            ACTION_NEXT -> EqStore.nextPreset()
            ACTION_OPEN, ACTION_CLOSE -> handleSessionIntent(intent)
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running.value = false
        instance = null
        scope.cancel()
        runCatching { unregisterReceiver(sessionReceiver) }
        runCatching { unregisterReceiver(volumeReceiver) }
        watcher.stop()
        Spectrum.stop()
        engineHandler.post { engine.releaseAll() }
        engineThread.quitSafely()
        attached.value = emptyMap()
        super.onDestroy()
    }

    private fun createChannel() {
        val ch = NotificationChannel(CHANNEL, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIF_ID, n)
    }

    private fun pending(action: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, EqService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun buildNotification(s: EqSettings): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val state = if (s.enabled) getString(R.string.state_on) else getString(R.string.state_off)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_eq)
            .setContentTitle(s.current.name + if (s.modified) " *" else "")
            .setContentText("$state · ${EqStore.activeDevice.value.label}")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, if (s.enabled) getString(R.string.turn_off) else getString(R.string.turn_on), pending(ACTION_TOGGLE, 1))
            .addAction(0, getString(R.string.next_preset), pending(ACTION_NEXT, 2))
            .addAction(0, getString(R.string.stop), pending(ACTION_STOP, 3))
            .build()
    }

    companion object {
        const val CHANNEL = "eq"
        const val NOTIF_ID = 7
        const val ACTION_TOGGLE = "com.powereq.app.TOGGLE"
        const val ACTION_NEXT = "com.powereq.app.NEXT"
        const val ACTION_STOP = "com.powereq.app.STOP"
        const val ACTION_OPEN = "com.powereq.app.OPEN_SESSION"
        const val ACTION_CLOSE = "com.powereq.app.CLOSE_SESSION"

        val running = MutableStateFlow(false)
        /** The running service, so broadcasts can reach it without starting a service from the background. */
        @Volatile internal var instance: EqService? = null
        /** Sessions announced while the service couldn't be started; picked up when it starts. */
        internal val pending = LinkedHashMap<Int, String>()
        /** session id -> player package */
        val attached = MutableStateFlow<Map<Int, String>>(emptyMap())

        fun start(ctx: Context, action: String? = null, extras: Intent? = null) {
            val i = Intent(ctx, EqService::class.java).setAction(action)
            extras?.extras?.let { i.putExtras(it) }
            runCatching { ContextCompat.startForegroundService(ctx, i) }.onFailure { android.util.Log.w(EqEngine.TAG, "cannot start the service now", it) }
        }
    }
}
