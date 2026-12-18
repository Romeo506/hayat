package com.hayat.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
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

/** Research Studio: live Google-grounded research with a readable report and real sources. */
class ResearchActivity : Activity() {
    private lateinit var web: WebView
    @Volatile private var cancelled = false
    @Volatile private var running = false
    private val models = listOf("gemini-3.5-flash", "gemini-3.5-flash-lite", "gemini-2.5-flash", "gemini-2.5-pro")

    private val system = """
        You are a meticulous research analyst. Use Google Search for every factual claim that could have changed recently.
        Write a clear, well structured report in Markdown: a short title (#), a TL;DR of 2-3 lines, then sections (##) with the key findings, concrete numbers, dates and names.
        Where sources disagree say so. Separate what is confirmed from what is uncertain. End with a short 'Nateeja / What to do' section.
        Never invent facts, numbers or sources. If you could not verify something, say so plainly. Mention the date of the information when it matters.
        Use tables for comparisons when they help. No filler, no repeating the question.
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
            loadUrl("file:///android_asset/research/index.html")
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
        @JavascriptInterface fun hasKey(): Boolean = Store.apiKey(this@ResearchActivity).isNotBlank()
        @JavascriptInterface fun close() { runOnUiThread { finish() } }
        @JavascriptInterface fun stop() { cancelled = true }

        @JavascriptInterface fun copy(t: String) {
            runOnUiThread {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("research", t))
                toast("Copy ho gaya")
            }
        }

        @JavascriptInterface fun share(t: String) {
            runOnUiThread {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Share"))
            }
        }

        @JavascriptInterface fun save(t: String) {
            try {
                val name = "HAYAT_research_${System.currentTimeMillis()}.md"
                if (Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, "text/markdown")
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                    if (uri != null) contentResolver.openOutputStream(uri)?.use { it.write(t.toByteArray()) }
                } else {
                    File(getExternalFilesDir("Download") ?: filesDir, name).writeText(t)
                }
                toast("Downloads mein save: $name")
            } catch (e: Exception) {
                toast("Save nahi ho saka")
            }
        }

        @JavascriptInterface fun research(topic: String, deep: Boolean, english: Boolean) {
            if (running) return
            running = true
            cancelled = false
            Thread {
                var err: String? = null
                try {
                    val key = Store.apiKey(this@ResearchActivity).trim()
                    if (key.isBlank()) {
                        err = "Gemini key nahi mili. Setup mein Gemini key daalein."
                    } else {
                        val ask = "Research topic: $topic\n" +
                            (if (deep) "Depth: DEEP. Cover the topic thoroughly (about 1000 to 1500 words), several sections, compare viewpoints, include numbers and dates.\n"
                            else "Depth: QUICK. A tight answer of about 300 to 400 words.\n") +
                            (if (english) "Write in English." else "Write in simple Roman Urdu (keep names, numbers and technical terms as they are).")
                        var got = false
                        var ok = false
                        val sources = LinkedHashMap<String, String>()
                        for (m in models) {
                            if (cancelled) break
                            val r = stream(key, m, ask, sources) { chunk -> got = true; js("onChunk", chunk) }
                            if (r == null) { ok = true; break }
                            err = r
                            if (got) break
                        }
                        if (ok) err = null
                        val arr = JSONArray()
                        for ((u, t) in sources) arr.put(JSONObject().put("u", u).put("t", t))
                        js("onSources", arr.toString())
                    }
                } catch (e: Exception) {
                    err = e.message ?: "Error"
                }
                running = false
                js("onDone", if (cancelled && err == null) "ruk gaya" else err)
            }.start()
        }
    }

    private fun stream(key: String, model: String, user: String, sources: MutableMap<String, String>, onText: (String) -> Unit): String? {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
            .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 12000).put("temperature", 0.4))
        val cn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse").openConnection() as HttpURLConnection
        cn.requestMethod = "POST"
        cn.connectTimeout = 12000
        cn.readTimeout = 180000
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
                    val cand = JSONObject(line.substring(5).trim()).getJSONArray("candidates").getJSONObject(0)
                    val parts = cand.optJSONObject("content")?.optJSONArray("parts")
                    if (parts != null) for (i in 0 until parts.length()) {
                        val p = parts.getJSONObject(i)
                        if (!p.optBoolean("thought")) { val t = p.optString("text"); if (t.isNotEmpty()) onText(t) }
                    }
                    val chunks = cand.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
                    if (chunks != null) for (i in 0 until chunks.length()) {
                        val w = chunks.getJSONObject(i).optJSONObject("web") ?: continue
                        val u = w.optString("uri")
                        if (u.isNotEmpty()) sources[u] = w.optString("title").ifEmpty { u }
                    }
                } catch (_: Exception) {
                }
            }
        }
        cn.disconnect()
        return null
    }
}
