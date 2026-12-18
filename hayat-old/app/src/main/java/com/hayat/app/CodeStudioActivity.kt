package com.hayat.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Opens the extra screens from the + menu. */
object Entry {
    fun open(which: String) {
        try {
            val c = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Context ?: return
            val cls = when (which) {
                "code" -> CodeStudioActivity::class.java
                "skills" -> SkillsActivity::class.java
                "connections" -> ConnectionsActivity::class.java
                "research" -> ResearchActivity::class.java
                else -> TasksActivity::class.java
            }
            c.startActivity(Intent(c, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

/**
 * Code Studio: a separate page for writing premium websites, games and tools.
 * The page itself (assets/studio/index.html) is the design; this class only talks to Gemini with a long output
 * limit (so code is not cut short), streams the code live, and saves / opens the result.
 */
class CodeStudioActivity : Activity() {
    private lateinit var web: WebView
    @Volatile private var cancelled = false
    @Volatile private var running = false
    private val models = listOf("gemini-3.5-flash", "gemini-3.5-flash-lite", "gemini-2.5-pro", "gemini-2.5-flash")

    private val system = """
        You are a senior product designer and front-end engineer who builds award-level, premium web pages and apps.
        Output rules: reply with ONE complete file inside a single ```html code block and nothing else (no explanation). All CSS and JavaScript are inline in that one file.
        Before writing, silently decide a distinctive art direction for THIS brief: one strong accent colour on a calm base, a font pairing (load from Google Fonts), a spacing scale, a layout rhythm. Never use a generic purple-blue gradient or neon glow everywhere.
        Quality bar:
        - Real, specific copywriting for the topic. No lorem ipsum, no placeholder names like Company or Product.
        - Fully responsive (mobile first, works at 360px and 1440px). Semantic HTML, good contrast, visible focus states.
        - Rich sections (hero, features, social proof, pricing or catalogue, FAQ, footer) when it is a website. Strong hierarchy, generous whitespace, consistent radius and shadows.
        - Motion with taste: scroll-reveal with IntersectionObserver, hover and press states, smooth transitions, subtle animated details. Respect prefers-reduced-motion.
        - Visuals without external images: inline SVG illustrations, CSS shapes, gradients, patterns, emoji or icon SVGs. Do not link to images that may not load.
        - Real interactivity in JavaScript: working menu, tabs, accordion, counters, form validation, filters, cart or similar when it fits.
        - Games: canvas, requestAnimationFrame with delta time, touch AND keyboard controls, score, game over and restart, juicy effects, sound optional.
        - The page runs in a sandboxed iframe: wrap localStorage and cookies in try/catch.
        - Write complete, working code. Never leave TODOs or truncated sections.
        If you are given an existing file and a change request, keep everything that works, apply the change precisely, and return the full updated file.
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0B0C"))
            fitsSystemWindows = true
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(Bridge(), "Studio")
            loadUrl("file:///android_asset/studio/index.html")
        }
        setContentView(web)
    }

    override fun onDestroy() {
        cancelled = true
        try { web.destroy() } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun toast(m: String) = runOnUiThread { Toast.makeText(this, m, Toast.LENGTH_SHORT).show() }

    private fun js(fn: String, arg: String?) {
        runOnUiThread { web.evaluateJavascript("window.$fn(" + (if (arg == null) "null" else JSONObject.quote(arg)) + ")", null) }
    }

    inner class Bridge {
        @JavascriptInterface fun hasKey(): Boolean = Store.apiKey(this@CodeStudioActivity).isNotBlank()
        @JavascriptInterface fun close() { runOnUiThread { finish() } }
        @JavascriptInterface fun stop() { cancelled = true }

        @JavascriptInterface fun copy(t: String) {
            runOnUiThread {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", t))
                toast("Copy ho gaya")
            }
        }

        @JavascriptInterface fun fullscreen(html: String) {
            HtmlPreview.pending = html
            runOnUiThread { startActivity(Intent(this@CodeStudioActivity, HtmlPreview::class.java)) }
        }

        @JavascriptInterface fun save(html: String) {
            try {
                val name = "HAYAT_site_${System.currentTimeMillis()}.html"
                if (Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, "text/html")
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                    if (uri != null) contentResolver.openOutputStream(uri)?.use { it.write(html.toByteArray()) }
                } else {
                    File(getExternalFilesDir("Download") ?: filesDir, name).writeText(html)
                }
                toast("Downloads mein save: $name")
            } catch (e: Exception) {
                toast("Save nahi ho saka")
            }
        }

        @JavascriptInterface fun generate(prompt: String, current: String) {
            if (running) return
            running = true
            cancelled = false
            Thread {
                var err: String? = null
                try {
                    val key = Store.apiKey(this@CodeStudioActivity).trim()
                    if (key.isBlank()) {
                        err = "Gemini key nahi mili. Setup mein Gemini key daalein."
                    } else {
                        val user = if (current.isBlank()) "Build this:\n$prompt"
                        else "Here is the current file:\n```html\n$current\n```\nChange request: $prompt\nReturn the complete updated file."
                        var got = false
                        var ok = false
                        for (m in models) {
                            if (cancelled) break
                            val r = streamGemini(key, m, user) { chunk -> got = true; js("onChunk", chunk) }
                            if (r == null) { ok = true; break }
                            err = r
                            if (got) break
                        }
                        if (ok) err = null
                    }
                } catch (e: Exception) {
                    err = e.message ?: "Error"
                }
                running = false
                js("onDone", if (cancelled && err == null) "ruk gaya" else err)
            }.start()
        }
    }

    /** Streams a Gemini answer. Returns null on success, otherwise the error text. */
    private fun streamGemini(key: String, model: String, user: String, onText: (String) -> Unit): String? {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 30000).put("temperature", 0.85))
        val cn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse").openConnection() as HttpURLConnection
        cn.requestMethod = "POST"
        cn.connectTimeout = 12000
        cn.readTimeout = 240000
        cn.doOutput = true
        cn.setRequestProperty("Content-Type", "application/json")
        cn.setRequestProperty("x-goog-api-key", key)
        cn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = cn.responseCode
        if (code !in 200..299) {
            val t = cn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val msg = try { JSONObject(t).getJSONObject("error").optString("message") } catch (_: Exception) { t.take(120) }
            cn.disconnect()
            return "$model HTTP $code: ${msg.take(140)}"
        }
        cn.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
            while (true) {
                if (cancelled) break
                val line = r.readLine() ?: break
                if (!line.startsWith("data:")) continue
                try {
                    val parts = JSONObject(line.substring(5).trim()).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts")
                    for (i in 0 until parts.length()) {
                        val p = parts.getJSONObject(i)
                        if (!p.optBoolean("thought")) { val t = p.optString("text"); if (t.isNotEmpty()) onText(t) }
                    }
                } catch (_: Exception) {
                }
            }
        }
        cn.disconnect()
        return null
    }
}
