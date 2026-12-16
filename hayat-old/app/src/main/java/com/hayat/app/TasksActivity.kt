package com.hayat.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

/** Task Center: running and finished tasks, progress, approvals and the agents' log. */
class TasksActivity : Activity() {
    private lateinit var list: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val gold = Color.parseColor("#D4A64A")
    private val dim = Color.parseColor("#9A9A9A")
    private val tick = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 3000)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TaskEngine.boot(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B0B"))
            fitsSystemWindows = true
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        root.addView(TextView(this).apply {
            text = "Tasks"
            textSize = 26f
            setTextColor(gold)
            setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Lambe kaam: HAYAT plan banati hai, alag agents steps karte hain, aur kaam tab mukammal hota hai jab asli saboot (jaise build pass) mile."
            textSize = 13f
            setTextColor(dim)
            setPadding(0, dp(4), 0, dp(10))
        })
        root.addView(Button(this).apply { text = "+ Naya task"; isAllCaps = false; setOnClickListener { newTask() } })
        val sv = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(list)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun statusText(s: String) = when (s) {
        "queued" -> "line mein"
        "planning" -> "plan ban raha hai"
        "running" -> "chal raha hai"
        "waiting" -> "manzoori chahiye"
        "done" -> "mukammal"
        "failed" -> "nahi ho saka"
        "stopped" -> "ruka hua"
        else -> s
    }

    private fun render() {
        list.removeAllViews()
        val tasks = TaskEngine.all(this)
        if (tasks.isEmpty()) {
            list.addView(label("\nAbhi koi task nahi. Upar se naya banayein, ya chat mein bolein: \"ek task shuru karo: ...\"", 14f, dim))
            return
        }
        for (t in tasks) {
            val steps = t.optJSONArray("steps")
            val total = steps?.length() ?: 0
            val done = (0 until total).count { steps!!.getJSONObject(it).optString("status") == "done" }
            val lastLog = t.optJSONArray("log")?.let { if (it.length() > 0) it.getString(it.length() - 1) else "" }.orEmpty()
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(12), 0, dp(12))
                setOnClickListener { details(t) }
                setOnLongClickListener { confirmDelete(t); true }
            }
            box.addView(label(t.optString("goal").take(90), 16f, gold, true))
            box.addView(label(statusText(t.optString("status")) + (if (total > 0) "  \u2022  $done/$total qadam" else ""), 12f, Color.parseColor("#C9C9C9")))
            if (lastLog.isNotEmpty()) box.addView(label(lastLog, 11f, dim))
            list.addView(box)
        }
    }

    private fun confirmDelete(t: JSONObject) {
        AlertDialog.Builder(this).setTitle("Ye task hata dein?")
            .setPositiveButton("Haan") { _, _ -> TaskEngine.stop(this, t.optString("id")); TaskEngine.delete(this, t.optString("id")); render() }
            .setNegativeButton("Nahi", null).show()
    }

    private fun details(t0: JSONObject) {
        val id = t0.optString("id")
        val t = TaskEngine.get(this, id) ?: return
        val sb = StringBuilder()
        sb.append(t.optString("goal")).append("\n\n")
        val steps = t.optJSONArray("steps")
        if (steps != null) for (i in 0 until steps.length()) {
            val s = steps.getJSONObject(i)
            val mark = when (s.optString("status")) { "done" -> "\u2714"; "running" -> "\u25B6"; else -> "\u25CB" }
            sb.append("$mark ${i + 1}. [${s.optString("role")}] ${s.optString("title")}\n")
            if (s.optString("result").isNotEmpty()) sb.append("   ").append(s.optString("result").replace("\n", " ").take(220)).append('\n')
        }
        if (t.optString("ask").isNotEmpty()) sb.append("\nManzoori chahiye:\n").append(t.optString("ask")).append('\n')
        if (t.optString("summary").isNotEmpty()) sb.append("\nNatija: ").append(t.optString("summary")).append('\n')
        val log = t.optJSONArray("log")
        if (log != null && log.length() > 0) {
            sb.append("\nLog:\n")
            for (i in maxOf(0, log.length() - 12) until log.length()) sb.append(log.getString(i)).append('\n')
        }
        val b = AlertDialog.Builder(this).setTitle(statusText(t.optString("status"))).setMessage(sb.toString())
        when (t.optString("status")) {
            "waiting" -> b.setPositiveButton("Manzoor") { _, _ -> TaskEngine.approve(this, id, false); render() }
                .setNeutralButton("Is task ke liye hamesha") { _, _ -> TaskEngine.approve(this, id, true); render() }
                .setNegativeButton("Mana") { _, _ -> TaskEngine.deny(this, id); render() }
            "queued", "planning", "running" -> b.setPositiveButton("Roko") { _, _ -> TaskEngine.stop(this, id); render() }
                .setNegativeButton("Band", null)
            "failed", "stopped" -> b.setPositiveButton("Dobara shuru") { _, _ -> TaskEngine.resume(this, id); render() }
                .setNegativeButton("Band", null)
            else -> b.setNegativeButton("Band", null)
        }
        b.show()
    }

    private fun newTask() {
        val et = EditText(this).apply {
            hint = "Kya karwana hai? (jaise: hayat repo ki feature/platform branch par ... theek karo)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            gravity = Gravity.TOP
        }
        AlertDialog.Builder(this).setTitle("Naya task").setView(et)
            .setPositiveButton("Shuru") { _, _ ->
                val g = et.text.toString().trim()
                if (g.isNotEmpty()) { TaskEngine.start(this, g); render() }
            }.setNegativeButton("Band", null).show()
    }
}
