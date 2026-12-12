package com.coffee.app
import android.app.*
import android.content.*
import android.media.*
import android.os.*
import android.speech.tts.TextToSpeech
import java.io.File
import java.util.*

fun Context.prefs() = getSharedPreferences("coffee", 0)
fun today() = Calendar.getInstance().run { "${get(Calendar.YEAR)}-${get(Calendar.DAY_OF_YEAR)}" }

fun schedule(c: Context) {
    val p = c.prefs(); if (!p.getBoolean("on", false)) return
    val t = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, p.getInt("h", 6)); set(Calendar.MINUTE, p.getInt("m", 0)); set(Calendar.SECOND, 0)
        if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DATE, 1)
    }
    val show = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    c.getSystemService(AlarmManager::class.java).setAlarmClock(AlarmManager.AlarmClockInfo(t.timeInMillis, show), alarmIntent(c))
}
fun alarmIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(c, 0, Intent(c, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        schedule(c)
        if (i.action != Intent.ACTION_BOOT_COMPLETED && c.prefs().getString("saved", "") != today())
            c.startForegroundService(Intent(c, AlarmService::class.java))
    }
}

class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var alive = true
    private val h = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("a", "Alarm", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "a").setSmallIcon(R.drawable.icon).setContentTitle("Wake up now!")
            .setContentText("Save today's list to stop").setContentIntent(open).setFullScreenIntent(open, true).setOngoing(true).build())
        if (tts != null) return START_STICKY
        val am = getSystemService(AudioManager::class.java)
        am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        tts = TextToSpeech(this) { tts?.setAudioAttributes(attrs); shout(3) }
        return START_STICKY
    }
    private fun shout(n: Int) {
        if (!alive) return
        if (n == 0) return chalisa()
        play("shout", { shout(n - 1) }) { speak("Good morning! Wake up now!"); h.postDelayed({ shout(n - 1) }, 3500) }
    }
    private fun chalisa() {
        if (!alive) return
        play("chalisa", { chalisa() }) { speak("Jai Shri Ram. Jai Hanuman."); h.postDelayed({ chalisa() }, 4000) }
    }
    private fun play(name: String, done: () -> Unit, fallback: () -> Unit) {
        player?.release(); player = null
        val f = File(filesDir, name)
        if (!f.exists()) return fallback()
        try {
            player = MediaPlayer().apply { setAudioAttributes(attrs); setDataSource(f.path); setOnCompletionListener { done() }; prepare(); start() }
        } catch (e: Exception) { fallback() }
    }
    private fun speak(s: String) { tts?.speak(s, TextToSpeech.QUEUE_FLUSH, null, "c") }
    override fun onDestroy() { alive = false; h.removeCallbacksAndMessages(null); player?.release(); tts?.shutdown() }
}
