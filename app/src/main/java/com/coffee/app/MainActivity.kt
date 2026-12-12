package com.coffee.app
import android.app.*
import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
import org.json.*
import java.net.*
import kotlin.concurrent.thread
import android.os.*
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.*
import java.io.File
import java.util.*

class MainActivity : Activity() {
    private lateinit var tts: TextToSpeech
    private lateinit var box: LinearLayout
    private lateinit var list: TextView
    private lateinit var info: TextView
    private val cream = Color.parseColor("#F3E3CF")
    private val thoughts = listOf("Small steps still move you forward.", "Do the hardest task first.", "Spend your attention on purpose.", "Done is better than perfect.", "Be kind to yourself and stay steady.")
    private val tasks get() = prefs().getString("tasks", "")!!.split("\n").filter { it.isNotBlank() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (prefs().getString("day", "") != today()) prefs().edit().putString("day", today()).remove("tasks").apply()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 0)
        tts = TextToSpeech(this) { prefs().getString("tts", null)?.let { n -> tts.voices?.find { it.name == n }?.let { tts.voice = it } } }
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 96) }
        val width = minOf(resources.displayMetrics.widthPixels, (600 * resources.displayMetrics.density).toInt())
        val outer = FrameLayout(this)
        outer.addView(box, FrameLayout.LayoutParams(width, -2, Gravity.CENTER_HORIZONTAL))
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#2B1A12")); addView(outer) })

        label("☕ Coffee", 34f)
        info = label(alarmText())
        button("Set wake-up time") {
            TimePickerDialog(this, { _, h, m ->
                prefs().edit().putInt("h", h).putInt("m", m).putBoolean("on", true).apply(); schedule(this); info.text = alarmText()
            }, prefs().getInt("h", 6), prefs().getInt("m", 0), false).show()
        }
        button("Turn alarm off") {
            prefs().edit().putBoolean("on", false).apply()
            getSystemService(AlarmManager::class.java).cancel(alarmIntent(this)); info.text = alarmText()
        }
        button("Choose my wake-up shout") { pick(1) }
        button("Choose Hanuman Chalisa audio") { pick(2) }
        button("Test alarm") { startForegroundService(Intent(this, AlarmService::class.java)) }

        label("Today's list", 24f)
        val input = EditText(this).apply { hint = "Add a task"; setTextColor(cream); setHintTextColor(Color.GRAY) }
        box.addView(input)
        button("Add task") { add(input.text.toString()); input.setText("") }
        list = label("")
        button("Clear list") { prefs().edit().remove("tasks").apply(); draw() }
        button("Save today's list") { save() }

        label("Assistant", 24f)
        button("🎙 Speak") {
            try { startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM), 3) }
            catch (e: Exception) { say("Voice input is not available on this phone.") }
        }
        val q = EditText(this).apply { hint = "Or type to Coffee"; setTextColor(cream); setHintTextColor(Color.GRAY) }
        box.addView(q)
        button("Send") { ask(q.text.toString()); q.setText("") }
        answer = label("")
        button("Next voice (pick a female one)") { nextVoice() }
        button("Gemini key (free AI chat)") { setting("gemini") }
        button("ElevenLabs key (voice clone)") { setting("eleven") }
        button("ElevenLabs voice ID") { setting("voice") }
        label("Reels and Shorts", 24f)
        button("Turn on blocker") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        draw()
    }
    private fun alarmText() = if (prefs().getBoolean("on", false)) "Alarm daily at %02d:%02d".format(prefs().getInt("h", 6), prefs().getInt("m", 0)) else "Alarm is off"
    private fun label(s: String, size: Float = 18f) = TextView(this).apply { text = s; textSize = size; setTextColor(cream); setPadding(0, 24, 0, 12); box.addView(this) }
    private fun button(s: String, f: () -> Unit) { box.addView(Button(this).apply { text = s; isAllCaps = false; setOnClickListener { f() } }) }
    private lateinit var answer: TextView
    private var player: MediaPlayer? = null
    private val history = JSONArray()
    private fun say(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
        val key = prefs().getString("eleven", "")!!; val id = prefs().getString("voice", "")!!
        if (key.isEmpty() || id.isEmpty()) { phoneSay(s); return }
        thread {
            try {
                val audio = post("https://api.elevenlabs.io/v1/text-to-speech/$id", "xi-api-key", key, JSONObject().put("text", s).put("model_id", "eleven_multilingual_v2"))
                val f = File(cacheDir, "say.mp3").apply { writeBytes(audio) }
                runOnUiThread { player?.release(); player = MediaPlayer().apply { setDataSource(f.path); prepare(); start() } }
            } catch (e: Exception) { runOnUiThread { phoneSay(s) } }
        }
    }
    private fun phoneSay(s: String) { tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "u") }
    private fun post(url: String, header: String, key: String, body: JSONObject): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = 60000
        c.setRequestProperty(header, key); c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode != 200) throw Exception("Error ${c.responseCode}")
        return c.inputStream.use { it.readBytes() }
    }
    private fun turn(role: String, text: String) = JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", text)))
    private fun ask(q: String) {
        if (q.isBlank()) return
        val key = prefs().getString("gemini", "")!!
        if (key.isEmpty()) { say("Add your free Gemini key first."); return }
        answer.text = "Thinking..."
        val contents = JSONArray()
        for (i in 0 until history.length()) contents.put(history.get(i))
        contents.put(turn("user", q))
        val system = JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "You are Coffee, a warm female assistant. Reply briefly, plain text, in the user's language. Tasks today: " + tasks.joinToString())))
        thread {
            try {
                val r = JSONObject(String(post("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent", "x-goog-api-key", key, JSONObject().put("systemInstruction", system).put("contents", contents))))
                val parts = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                val a = (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
                runOnUiThread { history.put(turn("user", q)); history.put(turn("model", a)); answer.text = a; say(a) }
            } catch (e: Exception) { runOnUiThread { answer.text = "AI failed: ${e.message}" } }
        }
    }
    private fun nextVoice() {
        val v = tts.voices?.filter { it.locale.language == Locale.getDefault().language }?.sortedBy { it.name }.orEmpty()
        if (v.isEmpty()) { say("No other voices found."); return }
        val n = v[(v.indexOfFirst { it.name == tts.voice?.name } + 1) % v.size]
        tts.voice = n; prefs().edit().putString("tts", n.name).apply(); phoneSay("Hello, I am Coffee.")
    }
    private fun setting(name: String) {
        val e = EditText(this).apply { setText(prefs().getString(name, "")) }
        AlertDialog.Builder(this).setTitle("Paste here").setView(e)
            .setPositiveButton("Save") { _, _ -> prefs().edit().putString(name, e.text.toString().trim()).apply() }.show()
    }
    private fun draw() { list.text = tasks.joinToString("\n") { "• $it" }.ifEmpty { "Add at least 3 tasks." } }
    private fun add(s: String) { if (s.isNotBlank()) { prefs().edit().putString("tasks", (tasks + s.trim()).joinToString("\n")).apply(); draw() } }
    private fun save() {
        if (tasks.size < 3) { say("Add at least three tasks."); return }
        prefs().edit().putString("saved", today()).apply()
        stopService(Intent(this, AlarmService::class.java))
        say("Good morning. Your first task is ${tasks[0]}. Thought of the day: ${thoughts.random()}")
    }
    private fun pick(code: Int) = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), code)
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (result != RESULT_OK || data == null) return
        if (code == 3) {
            val q = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.lowercase() ?: return
            when {
                q.startsWith("add task") -> { add(q.removePrefix("add task")); say("Added") }
                "my task" in q -> say(tasks.joinToString().ifEmpty { "Your list is empty" })
                q == "what is the time" || q == "time" -> say(java.text.DateFormat.getTimeInstance(3).format(Date()))
                "thought" in q -> say(thoughts.random())
                else -> ask(q)
            }
        } else data.data?.let { uri ->
            contentResolver.openInputStream(uri)?.use { src -> File(filesDir, if (code == 1) "shout" else "chalisa").outputStream().use { src.copyTo(it) } }
            say("Saved")
        }
    }
    override fun onDestroy() { tts.shutdown(); super.onDestroy() }
}
