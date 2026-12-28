package dev.relay.clock.ring

import android.app.KeyguardManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.*
import android.provider.Settings
import dev.relay.clock.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.ZoneId

data class Ring(
    val ids: List<Long>, val at: Long, val label: String, val timerMs: Long,
    /** Every ring of the run this one belongs to. Just [at] when there is only one. */
    val rings: List<Long>, val snoozeMin: Int,
) {
    val isTimer get() = ids.isEmpty()
    val count get() = rings.size
    val index get() = rings.count { it <= at }
    val nextAt get() = rings.firstOrNull { it > at }
    val left get() = count - index
}

/** Alive only while something is ringing. */
class RingService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var generation = 0
    private var wake: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val vibrator by lazy { getSystemService(VibratorManager::class.java).defaultVibrator }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ring = current.value
        when (intent?.action) {
            RING -> start(intent)
            SNOOZE -> { ring?.let(::snooze); finish() }
            STOP_REST -> { ring?.ids?.forEach { Clock.stopRest(this, it, ring.at) }; finish() }
            else -> finish()
        }
        // If Android kills us mid-ring, bring the ring back.
        return START_REDELIVER_INTENT
    }

    private fun start(intent: Intent) {
        val now = System.currentTimeMillis()
        val at = intent.getLongExtra("at", now)
        val ids = intent.getLongArrayExtra("ids")?.toList().orEmpty()
        val timerMs = intent.getLongExtra("timer", 0)
        val old = current.value
        val alarm = Store.get(this).alarms.firstOrNull { it.id in ids }

        // A timer ending during an alarm must not replace the alarm's screen.
        val timerDuringAlarm = alarm == null && old != null && !old.isTimer
        val ring = if (timerDuringAlarm) old.copy(label = listOf(old.label, "Timer done").filter(String::isNotBlank).joinToString(" · ")) else {
            val zone = ZoneId.systemDefault()
            val run = alarm?.let { Schedule.runContaining(it, at, zone) } ?: listOf(at)
            Ring(
                ids = if (alarm == null) emptyList() else ids, at = at, label = alarm?.label.orEmpty(), timerMs = timerMs,
                rings = run, snoozeMin = alarm?.snoozeMin ?: 0,
            )
        }
        current.value = ring
        startForeground(Notify.RING_ID, Notify.ringing(this, ring), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        showScreenIfLocked()
        if (timerDuringAlarm) return

        val limit = (alarm?.ringMin ?: 5) * 60_000L
        if (wake == null) wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "relay:ring")
        wake?.setReferenceCounted(false)
        wake?.acquire(limit + 30_000)
        main.removeCallbacksAndMessages(null)
        main.postDelayed({
            if (!ring.isTimer) Notify.missed(this, ring.at, ring.label)
            finish()
        }, limit)

        stopSound()
        vibrate((alarm ?: Store.get(this).settings.defaults).vibrate)
        playSound(alarm)
    }

    /**
     * The full-screen notification covers a dark screen. But if another app is showing over the lock
     * screen (an always-on display, say), Android treats the phone as in use and posts only a banner,
     * which that app can hide. So open the ringing screen ourselves whenever the phone is locked.
     */
    private fun showScreenIfLocked() {
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (locked && Settings.canDrawOverlays(this)) {
            startActivity(Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun playSound(alarm: Alarm?) {
        val mine = ++generation
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(ATTRS).build()
            .also { audio.requestAudioFocus(it) }
        val onCall = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
        val top = if (onCall) 0.1f else 1f
        val fade = alarm?.fadeIn == true && !onCall
        val last = Store.get(this).lastSound
        val settings = Store.get(this).settings

        fun begin(p: MediaPlayer, uri: Uri) {
            if (mine != generation || current.value == null || player != null) return p.release()
            player = p
            p.setVolume(if (fade) 0.05f else top, if (fade) 0.05f else top)
            p.start()
            if (fade) fadeIn(p, 1)
            Store.set(this, Store.get(this).copy(lastSound = uri.toString()))
        }
        // Opening a file can block (missing SD card, dead provider), so do it off the main thread...
        Thread {
            for (uri in Sounds.candidates(this, alarm ?: settings.defaults, settings, last)) {
                val p = open(uri) ?: continue
                main.post { begin(p, uri) }
                break
            }
        }.start()
        // ...and stop waiting after four seconds.
        main.postDelayed({
            if (mine == generation && player == null && current.value != null) Sounds.bundled(this).let { u -> open(u)?.let { begin(it, u) } }
        }, 4000)
    }

    private fun open(uri: Uri): MediaPlayer? {
        val p = MediaPlayer()
        return try {
            p.setAudioAttributes(ATTRS)
            p.setDataSource(this, uri)
            p.isLooping = true
            p.prepare()
            p
        } catch (_: Exception) {
            p.release()
            null
        }
    }

    private fun fadeIn(p: MediaPlayer, step: Int) {
        main.postDelayed({
            if (player !== p) return@postDelayed
            val v = (step / 30f).let { it * it }.coerceIn(0.05f, 1f)
            p.setVolume(v, v)
            if (step < 30) fadeIn(p, step + 1)
        }, 1000)
    }

    private fun vibrate(on: Boolean) {
        vibrator.cancel()
        if (on) vibrator.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 500, 300, 500, 1200), 0),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
    }

    private fun snooze(r: Ring) = Clock.update(this) { s ->
        val until = System.currentTimeMillis() + r.snoozeMin * 60_000L
        s.copy(snoozes = s.snoozes + r.ids.map { it to until })
    }

    private fun stopSound() {
        generation++
        player?.release(); player = null
        focus?.let { audio.abandonAudioFocusRequest(it) }; focus = null
    }

    private fun finish() {
        current.value = null
        busy = emptySet()
        Clock.update(this) // removes a temporary alarm that has just had its last ring
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        stopSound()
        vibrator.cancel()
        wake?.let { if (it.isHeld) it.release() }
        current.value = null
    }

    companion object {
        const val RING = "ring"; const val STOP = "stop"; const val SNOOZE = "snooze"; const val STOP_REST = "stopRest"
        private val ATTRS = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

        private val current = MutableStateFlow<Ring?>(null)
        val ring: StateFlow<Ring?> = current

        /** Alarms that are ringing or about to, so they must not be deleted yet. */
        @Volatile var busy: Set<Long> = emptySet()
            private set

        fun ring(ctx: Context, ids: List<Long> = emptyList(), at: Long = System.currentTimeMillis(), timerMs: Long = 0) {
            if (ids.isNotEmpty()) busy = ids.toSet()
            ctx.startForegroundService(
                command(ctx, RING).putExtra("ids", ids.toLongArray()).putExtra("at", at).putExtra("timer", timerMs),
            )
        }

        fun command(ctx: Context, action: String): Intent = Intent(ctx, RingService::class.java).setAction(action)
    }
}
