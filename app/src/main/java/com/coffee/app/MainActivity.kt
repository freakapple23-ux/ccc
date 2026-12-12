package com.coffee.app
import android.app.*
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.*
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.*
import java.io.File
import java.net.*
import java.util.*
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var tts: TextToSpeech
    private var player: MediaPlayer? = null
    private val history = JSONArray()
    private var tab = 0
    private var busy = false
    private var welcome = "Hello! I am Coffee. How can I help you today?"
    private val dark = Color.parseColor("#2A160D")
    private val brown = Color.parseColor("#5A2E17")
    private val cream = Color.parseColor("#FBEBDD")
    private val tan = Color.parseColor("#F0D3BA")
    private val thoughts = listOf("Small steps every day lead to big changes.", "Discipline today, freedom tomorrow.", "Dream big, work hard, stay kind.", "Done is better than perfect.", "Spend your attention on purpose.")
    private val tasks get() = prefs().getString("tasks", "")!!.split("\n").filter { it.isNotBlank() }
    private fun thought() = thoughts[Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % thoughts.size]

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = dark
        window.navigationBarColor = dark
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 0)
        tts = TextToSpeech(this) { prefs().getString("tts", null)?.let { n -> tts.voices?.find { it.name == n }?.let { tts.voice = it } } }
    }
    override fun onResume() {
        super.onResume()
        if (prefs().getString("day", "") != today()) prefs().edit().putString("day", today()).remove("tasks").remove("done").apply()
        render()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(20).toFloat() }
    private fun space(w: Int = -1) = LinearLayout.LayoutParams(w, -2).apply { setMargins(0, dp(6), 0, dp(6)) }
    private fun label(p: LinearLayout, s: String, size: Float = 16f, color: Int = dark) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); setPadding(0, dp(4), 0, dp(4))
        if (size > 19f) typeface = Typeface.DEFAULT_BOLD
        p.addView(this, space())
    }
    private fun btn(p: LinearLayout, s: String, bg: Int = brown, fg: Int = cream, f: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; textSize = 15f; setTextColor(fg); background = round(bg); stateListAnimator = null
        setOnClickListener { f() }
        p.addView(this, space())
    }
    private fun card(p: LinearLayout, bg: Int = cream) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = round(bg); setPadding(dp(18), dp(14), dp(18), dp(14))
        p.addView(this, space())
    }
    private fun field(p: LinearLayout, h: String) = EditText(this).apply {
        hint = h; setTextColor(dark); setHintTextColor(Color.GRAY); background = round(Color.WHITE); setPadding(dp(16), dp(12), dp(16), dp(12))
        p.addView(this, space())
    }

    private fun render() {
        val wide = resources.configuration.screenWidthDp >= 600
        val root = LinearLayout(this).apply { orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL; setBackgroundColor(dark); fitsSystemWindows = true }
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(12), dp(18), dp(24)) }
        val holder = FrameLayout(this)
        val w = minOf(resources.configuration.screenWidthDp - if (wide) 150 else 0, 640)
        holder.addView(page, FrameLayout.LayoutParams(dp(w), -2, Gravity.CENTER_HORIZONTAL))
        val scroll = ScrollView(this).apply { addView(holder) }
        val nav = LinearLayout(this).apply { orientation = if (wide) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; setPadding(dp(8), dp(4), dp(8), dp(4)) }
        listOf("⌂ Home", "✦ Assistant", "⚙ Settings").forEachIndexed { i, s ->
            val b = btn(nav, s, if (i == tab) tan else dark, if (i == tab) dark else cream) { tab = i; render() }
            if (!wide) b.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        if (wide) { root.addView(nav, dp(150), -1); root.addView(scroll, LinearLayout.LayoutParams(0, -1, 1f)) }
        else { root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)); root.addView(nav, -1, -2) }
        setContentView(root)
        when (tab) { 0 -> home(page); 1 -> chat(page); else -> settings(page) }
    }

    @Suppress("DEPRECATION")
    private fun ringing() = getSystemService(ActivityManager::class.java).getRunningServices(20).any { it.service.className == AlarmService::class.java.name }

    private fun home(p: LinearLayout) {
        label(p, "☕ Coffee", 34f, cream)
        label(p, "Wake • Plan • Focus", 14f, tan)
        if (ringing()) card(p, tan).also { label(it, "🔔 Good morning! Wake up now!", 22f); label(it, "Add at least 3 tasks and save to stop the alarm.") }
        val a = card(p)
        val on = prefs().getBoolean("on", false)
        val h = prefs().getInt("h", 6); val m = prefs().getInt("m", 0)
        label(a, "Daily alarm", 14f, brown)
        label(a, "%02d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM"), 44f)
        label(a, if (on) "On, every day" else "Off")
        btn(a, "Set time") {
            TimePickerDialog(this, { _, nh, nm ->
                prefs().edit().putInt("h", nh).putInt("m", nm).putBoolean("on", true).apply(); schedule(this); render()
            }, h, m, false).show()
        }
        if (on) btn(a, "Turn off", tan, dark) { prefs().edit().putBoolean("on", false).apply(); getSystemService(AlarmManager::class.java).cancel(alarmIntent(this)); render() }

        val t = card(p)
        val done = prefs().getStringSet("done", emptySet())!!
        label(t, "Today's tasks  ${tasks.count { it in done }}/${tasks.size}", 22f)
        tasks.forEach { task ->
            val row = LinearLayout(this)
            row.addView(CheckBox(this).apply {
                text = task; textSize = 16f; setTextColor(dark); isChecked = task in done
                setOnCheckedChangeListener { _, c -> prefs().edit().putStringSet("done", if (c) done + task else done - task).apply(); render() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply { text = "✕"; textSize = 18f; setTextColor(brown); setPadding(dp(14), dp(8), dp(4), dp(8)); setOnClickListener { setTasks(tasks - task) } })
            t.addView(row)
        }
        val input = field(t, "Add a task")
        btn(t, "+ Add task", tan, dark) { add(input.text.toString()) }
        btn(t, "✓ Save tasks") { save() }
        label(card(p, tan), "“${thought()}” ✨", 18f)
    }

    private fun chat(p: LinearLayout) {
        label(p, "👩🏽 Coffee Assistant", 24f, cream)
        bubble(p, welcome, false)
        for (i in 0 until history.length()) {
            val o = history.getJSONObject(i)
            bubble(p, o.getJSONArray("parts").getJSONObject(0).getString("text"), o.getString("role") == "user")
        }
        if (busy) bubble(p, "Thinking…", false)
        listOf("Give me motivation", "Plan my day", "Random thought").forEach { s -> btn(p, s, tan, dark) { ask(s) } }
        val q = field(p, "Type a message…")
        btn(p, "Send ➤") { ask(q.text.toString()) }
        btn(p, "🎙 Speak", tan, dark) {
            try { startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM), 3) }
            catch (e: Exception) { say("Voice input is not available on this phone.") }
        }
    }
    private fun bubble(p: LinearLayout, s: String, mine: Boolean) {
        val v: View = TextView(this).apply { text = s; textSize = 16f; setTextColor(if (mine) cream else dark); background = round(if (mine) brown else cream); setPadding(dp(16), dp(12), dp(16), dp(12)) }
        p.addView(v, space(-2).apply { gravity = if (mine) Gravity.END else Gravity.START })
    }

    private fun settings(p: LinearLayout) {
        label(p, "Settings", 28f, cream)
        val a = card(p); label(a, "Alarm sounds", 20f)
        btn(a, "My wake-up shout") { pick(1) }
        btn(a, "Hanuman Chalisa audio") { pick(2) }
        btn(a, "Test alarm", tan, dark) { startForegroundService(Intent(this, AlarmService::class.java)); tab = 0; window.decorView.postDelayed({ render() }, 500) }
        val k = card(p); label(k, "Assistant and voice", 20f)
        btn(k, "Gemini API key") { setting("gemini") }
        btn(k, "ElevenLabs key (optional)") { setting("eleven") }
        btn(k, "ElevenLabs voice ID") { setting("voice") }
        btn(k, "Next phone voice", tan, dark) { nextVoice() }
        val f = card(p); label(f, "Stop scrolling", 20f)
        label(f, "Set app timers for Instagram and YouTube in Digital Wellbeing.")
        btn(f, "Open phone settings") { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun setTasks(l: List<String>) { prefs().edit().putString("tasks", l.joinToString("\n")).apply(); render() }
    private fun add(s: String) { if (s.isNotBlank()) setTasks(tasks + s.trim()) }
    private fun save() {
        if (tasks.size < 3) { say("Add at least three tasks."); return }
        prefs().edit().putString("saved", today()).apply()
        stopService(Intent(this, AlarmService::class.java))
        welcome = "Good morning! ☕ Your first task is ${tasks[0]}. Thought for today: ${thought()}"
        tab = 1; render(); say(welcome)
    }
    private fun say(s: String) {
        Toast.makeText(this, if (s.length > 60) "Speaking…" else s, Toast.LENGTH_SHORT).show()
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
    private fun turn(role: String, s: String) = JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", s)))
    private fun ask(q: String) {
        if (q.isBlank() || busy) return
        val key = prefs().getString("gemini", "")!!
        if (key.isEmpty()) { say("Add your Gemini key in Settings."); return }
        val contents = JSONArray()
        for (i in 0 until history.length()) contents.put(history.get(i))
        contents.put(turn("user", q))
        val system = turn("system", "You are Coffee, a warm female assistant. Reply briefly, plain text, in the user's language. Tasks today: " + tasks.joinToString())
        busy = true; render()
        thread {
            try {
                val body = JSONObject().put("systemInstruction", system).put("contents", contents)
                val r = JSONObject(String(post("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent", "x-goog-api-key", key, body)))
                val parts = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                val a = (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
                runOnUiThread { busy = false; history.put(turn("user", q)); history.put(turn("model", a)); render(); say(a) }
            } catch (e: Exception) { runOnUiThread { busy = false; render(); say("AI failed: ${e.message}") } }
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
    private fun pick(code: Int) = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), code)
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (result != RESULT_OK || data == null) return
        if (code == 3) {
            val q = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
            if (q.lowercase().startsWith("add task")) { add(q.substring(8)); say("Added") } else ask(q)
        } else data.data?.let { uri ->
            contentResolver.openInputStream(uri)?.use { src -> File(filesDir, if (code == 1) "shout" else "chalisa").outputStream().use { src.copyTo(it) } }
            say("Saved")
        }
    }
    override fun onDestroy() { tts.shutdown(); player?.release(); super.onDestroy() }
}
