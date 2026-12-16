package com.hayat.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** The Skills screen: add from GitHub, a file or typed text; switch on/off; delete. */
class SkillsActivity : Activity() {
    private lateinit var list: LinearLayout
    private val gold = Color.parseColor("#D4A64A")
    private val dim = Color.parseColor("#9A9A9A")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B0B"))
            fitsSystemWindows = true
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        root.addView(TextView(this).apply {
            text = "Skills"
            textSize = 26f
            setTextColor(gold)
            setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Skill HAYAT ko sikhati hai ke kisi kaam par kaise jawab de. Sirf wahi skill istemal hoti hai jo aap ke sawal se milti ho."
            textSize = 13f
            setTextColor(dim)
            setPadding(0, dp(4), 0, dp(10))
        })
        val bar = LinearLayout(this)
        fun btn(label: String, click: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { click() }
        }
        bar.addView(btn("GitHub link") { addGithub() }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(btn("File se") { pickFile() }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(btn("Likh kar") { addText() }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(bar)
        val sv = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(list)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        render()
    }

    private fun render() {
        list.removeAllViews()
        val skills = Skills.all(this)
        if (skills.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "\nAbhi koi skill nahi. Upar se GitHub link, file ya likh kar lagayein.\nYa chat mein bolein: \"ek skill banao jo ...\""
                setTextColor(dim)
            })
            return
        }
        for (s in skills) {
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
            }
            val sw = Switch(this).apply {
                isChecked = s.on
                setOnCheckedChangeListener { _, on -> Skills.setOn(this@SkillsActivity, s.id, on) }
            }
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(8), 0)
            }
            col.addView(TextView(this).apply {
                text = s.name
                textSize = 16f
                setTextColor(gold)
                setTypeface(typeface, Typeface.BOLD)
            })
            col.addView(TextView(this).apply {
                text = s.desc.ifEmpty { "(koi tafseel nahi)" }
                textSize = 12f
                maxLines = 2
                setTextColor(dim)
            })
            val del = Button(this).apply {
                text = "\u2715"
                setOnClickListener {
                    AlertDialog.Builder(this@SkillsActivity)
                        .setTitle("'${s.name}' hata dein?")
                        .setPositiveButton("Haan") { _, _ -> Skills.delete(this@SkillsActivity, s.id); render() }
                        .setNegativeButton("Nahi", null).show()
                }
            }
            row.addView(sw)
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(del)
            list.addView(row)
        }
    }

    private fun ask(title: String, hint: String, multi: Boolean, ok: (String) -> Unit) {
        val et = EditText(this).apply {
            this.hint = hint
            if (multi) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = 6
                gravity = Gravity.TOP
            }
        }
        AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("Theek hai") { _, _ -> ok(et.text.toString().trim()) }
            .setNegativeButton("Band", null).show()
    }

    private fun done(msg: String) {
        runOnUiThread {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            render()
        }
    }

    private fun addGithub() = ask("GitHub link", "https://github.com/naam/repo", false) { link ->
        if (link.isNotEmpty()) Toast.makeText(this, Skills.add(this, link) { done(it) }, Toast.LENGTH_SHORT).show()
    }

    private fun addText() = ask("Skill likhein", "Pehli lines mein naam aur kaam, phir hidayat", true) { text ->
        if (text.isNotEmpty()) done(Skills.save(this, null, text))
    }

    private fun pickFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        startActivityForResult(i, 77)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode != 77 || resultCode != RESULT_OK) return
        Thread {
            try {
                var name = "skill"
                contentResolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val ix = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (ix >= 0) name = c.getString(ix).substringBeforeLast('.')
                    }
                }
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                done(if (text.isBlank()) "File khali hai ya parhi nahi ja saki (text ya .md file chahiye)." else Skills.save(this, name, text.take(30000)))
            } catch (e: Exception) {
                done("File nahi khul saki: ${e.message}")
            }
        }.start()
    }
}
