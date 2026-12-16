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

/** Skills Store: scan a GitHub repo or ZIP, see risks, install, update, switch on/off, delete. */
class SkillsActivity : Activity() {
    private lateinit var list: LinearLayout
    private val gold = Color.parseColor("#D4A64A")
    private val dim = Color.parseColor("#9A9A9A")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(m: String) = runOnUiThread { Toast.makeText(this, m, Toast.LENGTH_LONG).show() }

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
            text = "Skill HAYAT ko sikhati hai ke kisi kaam par kaise jawab de. Install se pehle har skill ka hifazati scan hota hai. Sirf wahi skill istemal hoti hai jo aap ke sawal se milti ho."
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
        bar.addView(btn("ZIP / File") { pickFile() }, LinearLayout.LayoutParams(0, -2, 1f))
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
                text = "\nAbhi koi skill nahi. Upar se GitHub link (poora repo scan hota hai), ZIP, file ya likh kar lagayein.\nYa chat mein bolein: \"ek skill banao jo ...\""
                setTextColor(dim)
            })
            return
        }
        for (s in skills) {
            val m = SkillRepo.meta(this, s.id)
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
                setOnClickListener { details(s) }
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
            val tags = listOf(m.optString("version").let { if (it.isEmpty()) "" else "v$it" }, m.optString("author"), m.optString("risk").let { if (it.isEmpty()) "" else "risk: $it" })
                .filter { it.isNotEmpty() }.joinToString("  \u2022  ")
            if (tags.isNotEmpty()) col.addView(TextView(this).apply { text = tags; textSize = 11f; setTextColor(Color.parseColor("#6E6E6E")) })
            val del = Button(this).apply {
                text = "\u2715"
                setOnClickListener {
                    AlertDialog.Builder(this@SkillsActivity)
                        .setTitle("'${s.name}' hata dein?")
                        .setPositiveButton("Haan") { _, _ ->
                            Skills.delete(this@SkillsActivity, s.id)
                            SkillRepo.dropMeta(this@SkillsActivity, s.id)
                            render()
                        }
                        .setNegativeButton("Nahi", null).show()
                }
            }
            row.addView(sw)
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(del)
            list.addView(row)
        }
    }

    private fun details(s: Skills.Skill) {
        val m = SkillRepo.meta(this, s.id)
        fun line(k: String, v: String) = if (v.isBlank()) "" else "$k: $v\n"
        val msg = s.desc + "\n\n" + line("Author", m.optString("author")) + line("Version", m.optString("version")) +
            line("Source", m.optString("src")) + line("Zaroori tools", m.optString("requires")) +
            line("Hifazat", m.optString("risk")) + line("License", m.optString("license"))
        AlertDialog.Builder(this).setTitle(s.name).setMessage(msg)
            .setPositiveButton("Update check") { _, _ ->
                toast("Check ho raha hai...")
                Thread {
                    val r = SkillRepo.update(this, s.id)
                    toast(r)
                    runOnUiThread { render() }
                }.start()
            }
            .setNegativeButton("Band", null).show()
    }

    /** Shows the skills that were found, each with its safety result. Risky ones start unticked. */
    private fun chooser(cands: List<Cand>, note: String) {
        runOnUiThread {
            if (cands.isEmpty()) {
                toast(note.ifEmpty { "Koi skill nahi mili." })
                return@runOnUiThread
            }
            val labels = cands.map {
                it.name + "  [" + it.risk + "]" + (it.warnings.firstOrNull()?.let { w -> " - $w" } ?: "")
            }.toTypedArray()
            val checked = BooleanArray(cands.size) { cands[it].risk != "high" }
            AlertDialog.Builder(this).setTitle("${cands.size} skill mili (khatarnak par tick nahi)")
                .setMultiChoiceItems(labels, checked) { _, i, v -> checked[i] = v }
                .setPositiveButton("Install") { _, _ ->
                    val msgs = cands.indices.filter { checked[it] }.map { SkillRepo.install(this, cands[it]) }
                    toast(if (msgs.isEmpty()) "Kuch chuna nahi." else msgs.size.toString() + " skill ka kaam: " + msgs.last())
                    render()
                }
                .setNegativeButton("Band", null).show()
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

    private fun addGithub() = ask("GitHub link (repo ya folder)", "https://github.com/naam/repo", false) { link ->
        if (link.isNotEmpty()) {
            toast("Repo scan ho raha hai...")
            SkillRepo.scanGithub(this, link) { cands, note -> chooser(cands, note) }
        }
    }

    private fun addText() = ask("Skill likhein", "Pehli lines mein name: aur description:, phir hidayat", true) { text ->
        if (text.isNotEmpty()) chooser(listOf(SkillRepo.makeCand("typed/SKILL.md", text, "typed")), "")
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
                        if (ix >= 0) name = c.getString(ix)
                    }
                }
                val ins = contentResolver.openInputStream(uri)
                if (ins == null) { toast("File khul nahi saki."); return@Thread }
                if (name.endsWith(".zip", true)) {
                    val (cands, note) = ins.use { SkillRepo.scanZip(it, name) }
                    chooser(cands, note)
                } else {
                    val text = ins.bufferedReader().use { it.readText() }.take(30000)
                    if (text.isBlank()) toast("File khali hai ya text nahi (.md, .txt ya .zip chahiye).")
                    else chooser(listOf(SkillRepo.makeCand(name.substringBeforeLast('.') + "/SKILL.md", text, "file:$name")), "")
                }
            } catch (e: Exception) {
                toast("File nahi khul saki: ${e.message}")
            }
        }.start()
    }
}
