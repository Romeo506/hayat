package com.hayat.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Connections: connect GitHub (real API) or your own HTTPS API. Tokens are stored encrypted. */
class ConnectionsActivity : Activity() {
    private lateinit var list: LinearLayout
    private val gold = Color.parseColor("#D4A64A")
    private val dim = Color.parseColor("#9A9A9A")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B0B"))
            fitsSystemWindows = true
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        root.addView(label("Connections", 26f, gold, true))
        root.addView(label("Asli services jodein. Token yahin phone mein encrypted rehta hai, chat ya log mein kabhi nahi dikhta.", 13f, dim).apply { setPadding(0, dp(4), 0, dp(10)) })
        val bar = LinearLayout(this)
        bar.addView(Button(this).apply { text = "+ GitHub"; isAllCaps = false; setOnClickListener { addGithub() } }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(Button(this).apply { text = "+ Apni API"; isAllCaps = false; setOnClickListener { addApi() } }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(bar)
        val sv = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(list)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        render()
    }

    private fun card(title: String, sub: String, test: () -> String, remove: () -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        box.addView(label(title, 17f, gold, true))
        box.addView(label(sub, 12f, dim))
        val row = LinearLayout(this)
        row.addView(Button(this).apply {
            text = "Test"
            isAllCaps = false
            setOnClickListener {
                Toast.makeText(this@ConnectionsActivity, "Test ho raha hai...", Toast.LENGTH_SHORT).show()
                Thread {
                    val r = test()
                    runOnUiThread { Toast.makeText(this@ConnectionsActivity, r.take(200), Toast.LENGTH_LONG).show() }
                }.start()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(this).apply {
            text = "Disconnect"
            isAllCaps = false
            setOnClickListener {
                AlertDialog.Builder(this@ConnectionsActivity).setTitle("'$title' hata dein? (access khatam)")
                    .setPositiveButton("Haan") { _, _ -> remove(); render() }
                    .setNegativeButton("Nahi", null).show()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(row)
        list.addView(box)
    }

    private fun render() {
        list.removeAllViews()
        var any = false
        if (Vault.has(this, "github")) {
            any = true
            card("GitHub", "Asli GitHub API: repos, files, issues parhna; likhna sirf aap ki manzoori se, alag branch par",
                { ToolEngine.test(this, "github") }, { Connections.disconnectGithub(this) })
        }
        for (a in Connections.apis(this)) {
            any = true
            val id = a.optString("id")
            card(a.optString("name"), a.optString("base"), { ToolEngine.test(this, id) }, { Connections.removeApi(this, id) })
        }
        if (!any) list.addView(label("\nAbhi koi connection nahi. Upar se GitHub ya apni API jodein.", 14f, dim))
        val hist = ToolEngine.history(this)
        if (hist.isNotEmpty()) {
            list.addView(label("\nPichle kaam", 15f, gold, true))
            hist.take(15).forEach { list.addView(label(it, 11f, dim)) }
        }
    }

    private fun field(hint: String, secret: Boolean = false) = EditText(this).apply {
        this.hint = hint
        if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    private fun addGithub() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        box.addView(label("github.com/settings/personal-access-tokens par 'Fine-grained token' banayein, apni repos chunein, aur Contents, Issues, Pull requests ko Read and write dein. Token yahan paste karein.", 12f, Color.DKGRAY))
        val tok = field("GitHub token", true)
        box.addView(tok)
        AlertDialog.Builder(this).setTitle("GitHub jorein").setView(box)
            .setPositiveButton("Jorein") { _, _ ->
                val t = tok.text.toString().trim()
                if (t.isNotEmpty()) {
                    Connections.connectGithub(this, t)
                    Thread {
                        val r = ToolEngine.test(this, "github")
                        if (r.startsWith("GitHub")) Connections.disconnectGithub(this)
                        runOnUiThread {
                            Toast.makeText(this, if (r.startsWith("GitHub")) "Token qabool nahi hua: $r" else r, Toast.LENGTH_LONG).show()
                            render()
                        }
                    }.start()
                }
            }.setNegativeButton("Band", null).show()
    }

    private fun addApi() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val name = field("Naam (jaise weather)")
        val base = field("Address (https://api.example.com/v1)")
        val header = field("Header ka naam (Authorization ya x-api-key)")
        val key = field("Key ya token (poori value, jaise Bearer abc)", true)
        listOf(name, base, header, key).forEach { box.addView(it) }
        AlertDialog.Builder(this).setTitle("Apni API jorein").setView(box)
            .setPositiveButton("Jorein") { _, _ ->
                val r = Connections.addApi(this, name.text.toString().trim(), base.text.toString().trim(), header.text.toString().trim(), key.text.toString().trim())
                Toast.makeText(this, r, Toast.LENGTH_LONG).show()
                render()
            }.setNegativeButton("Band", null).show()
    }
}
