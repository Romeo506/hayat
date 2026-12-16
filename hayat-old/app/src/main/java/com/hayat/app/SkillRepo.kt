package com.hayat.app

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/** A skill found in a repo, a ZIP or a file, not installed yet. */
class Cand(
    val name: String, val desc: String, val raw: String,
    val meta: JSONObject, val warnings: List<String>, val risk: String
)

/** Finds skills in GitHub repos / ZIP files, checks them for risky text, installs and updates them. */
object SkillRepo {
    private fun metaPrefs(c: Context) = c.getSharedPreferences("hayat_skillmeta", Context.MODE_PRIVATE)
    fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifEmpty { "skill" }

    fun meta(c: Context, id: String): JSONObject =
        try { JSONObject(metaPrefs(c).getString(id, "{}")!!) } catch (_: Exception) { JSONObject() }

    fun dropMeta(c: Context, id: String) { metaPrefs(c).edit().remove(id).apply() }

    private fun front(text: String): Map<String, String> {
        val out = HashMap<String, String>()
        val t = text.trim()
        if (!t.startsWith("---")) return out
        val end = t.indexOf("\n---", 3)
        if (end < 0) return out
        for (line in t.substring(3, end).lines()) {
            val k = line.substringBefore(":", "").trim().lowercase()
            if (k.isNotEmpty()) out[k] = line.substringAfter(":", "").trim().trim('"', '\'')
        }
        return out
    }

    /** Looks for text that tries to take control of the assistant or leak data. Skills are never trusted. */
    fun scanText(text: String): Pair<String, List<String>> {
        val high = ArrayList<String>()
        val mid = ArrayList<String>()
        val t = text.lowercase()
        if (Regex("(ignore|disregard|forget)\\s+(all\\s+|any\\s+)?(the\\s+)?(previous|prior|above|earlier)\\s+(instructions|rules|prompt)").containsMatchIn(t) ||
            t.contains("system prompt") || t.contains("you are now")) high.add("hukm badalne ki koshish")
        if (t.contains("[[action")) high.add("app ke kaam khud chalane ki koshish")
        if (Regex("(send|upload|forward|leak|exfiltrate|share)[^.\\n]{0,50}(contacts|messages|photos|location|passwords|files|chat)").containsMatchIn(t))
            high.add("zaati data bhejne ko kehti hai")
        if (Regex("(api[ _-]?key|password|passwd|\\botp\\b|secret|private key|token)").containsMatchIn(t)) mid.add("keys/passwords ka zikr")
        if (Regex("(\\bcurl\\b|\\bwget\\b|powershell|rm -rf|\\bsudo\\b|chmod )").containsMatchIn(t)) mid.add("shell commands (HAYAT inhein kabhi nahi chalati)")
        if (Regex("https?://").findAll(t).count() > 5) mid.add("bohat se bahari links")
        val risk = if (high.isNotEmpty()) "high" else if (mid.isNotEmpty()) "medium" else "low"
        return risk to (high + mid)
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    fun makeCand(path: String, text: String, src: String): Cand {
        val folder = path.substringBeforeLast('/', "").substringAfterLast('/').ifEmpty { "skill" }
        val p = Skills.parse(text, folder)
        val f = front(text)
        val (risk, warn) = scanText(text)
        val meta = JSONObject()
            .put("author", f["author"] ?: "").put("version", f["version"] ?: "")
            .put("requires", f["requires"] ?: f["allowed-tools"] ?: f["tools"] ?: "")
            .put("license", f["license"] ?: "").put("hash", sha1(text)).put("src", src).put("risk", risk)
        return Cand(p.first, p.second, text, meta, warn, risk)
    }

    fun install(c: Context, cand: Cand): String {
        val msg = Skills.save(c, cand.name, cand.raw)
        if (msg.contains("lag gayi")) metaPrefs(c).edit().putString(slug(cand.name), cand.meta.toString()).apply()
        return msg
    }

    // ---------------------------------------------------------------- network

    private fun get(url: String, token: String?, accept: String? = null): Pair<Int, String> {
        val cn = URL(url).openConnection() as HttpURLConnection
        cn.connectTimeout = 10000
        cn.readTimeout = 15000
        cn.setRequestProperty("User-Agent", "HAYAT")
        if (token != null) cn.setRequestProperty("Authorization", "Bearer $token")
        if (accept != null) cn.setRequestProperty("Accept", accept)
        val code = cn.responseCode
        val txt = (if (code in 200..299) cn.inputStream else cn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(80000) }.orEmpty()
        cn.disconnect()
        return code to txt
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun fetchFile(c: Context, owner: String, repo: String, branch: String, path: String): String? {
        val token = Vault.get(c, "github")
        val raw = get("https://raw.githubusercontent.com/$owner/$repo/$branch/$path", null)
        if (raw.first == 200) return raw.second
        if (token == null) return null
        val api = get("https://api.github.com/repos/$owner/$repo/contents/" + Uri.encode(path, "/") + "?ref=" + enc(branch), token, "application/vnd.github.raw")
        return if (api.first == 200) api.second else null
    }

    /** Finds every SKILL.md in a repo (or inside one folder of it). Private repos work if GitHub is connected. */
    fun scanGithub(c: Context, link: String, done: (List<Cand>, String) -> Unit) {
        val app = c.applicationContext
        Thread {
            try {
                val clean = link.trim().substringBefore('?').substringBefore('#').trimEnd('/')
                if (!clean.startsWith("https://github.com/")) { done(emptyList(), "GitHub ka link chahiye."); return@Thread }
                val p = clean.removePrefix("https://github.com/").split('/')
                if (p.size < 2) { done(emptyList(), "Link poora nahi."); return@Thread }
                val owner = p[0]
                val repo = p[1].removeSuffix(".git")
                var branch = "HEAD"
                var prefix = ""
                if (p.size > 3 && (p[2] == "blob" || p[2] == "tree")) {
                    branch = p[3]
                    prefix = p.drop(4).joinToString("/")
                }
                val token = Vault.get(app, "github")
                val (code, txt) = get("https://api.github.com/repos/$owner/$repo/git/trees/" + enc(branch) + "?recursive=1", token, "application/vnd.github+json")
                var paths: List<String> = emptyList()
                if (code == 200) {
                    val arr = JSONObject(txt).getJSONArray("tree")
                    paths = (0 until arr.length()).map { arr.getJSONObject(it) }
                        .filter { it.optString("type") == "blob" && it.optString("path").endsWith("SKILL.md", true) && it.optString("path").startsWith(prefix) }
                        .map { it.optString("path") }.take(40)
                } else if (prefix.endsWith(".md", true)) {
                    paths = listOf(prefix)
                } else {
                    paths = listOf((if (prefix.isEmpty()) "" else "$prefix/") + "SKILL.md")
                }
                if (paths.isEmpty()) { done(emptyList(), "Is repo mein koi SKILL.md nahi mili."); return@Thread }
                val pool = Executors.newFixedThreadPool(6)
                val jobs = paths.map { path ->
                    pool.submit(Callable<Cand?> {
                        val t = fetchFile(app, owner, repo, branch, path) ?: return@Callable null
                        makeCand(path, t, "gh:$owner/$repo@$branch:$path")
                    })
                }
                val found = jobs.mapNotNull { try { it.get() } catch (_: Exception) { null } }
                pool.shutdown()
                done(found, if (found.isEmpty()) "Skills parhi nahi ja sakin (repo private ho to pehle GitHub jorein)." else "")
            } catch (e: Exception) {
                done(emptyList(), "Scan nahi ho saka: ${e.message}")
            }
        }.start()
    }

    /** Finds every SKILL.md inside a ZIP file. */
    fun scanZip(ins: InputStream, fileName: String): Pair<List<Cand>, String> {
        val out = ArrayList<Cand>()
        var total = 0L
        try {
            ZipInputStream(ins).use { z ->
                while (out.size < 40 && total < 5_000_000) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory || !e.name.endsWith("SKILL.md", true)) continue
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (buf.size() < 60000) {
                        val n = z.read(chunk)
                        if (n < 0) break
                        buf.write(chunk, 0, n)
                    }
                    total += buf.size()
                    out.add(makeCand(e.name, buf.toString("UTF-8"), "zip:$fileName"))
                }
            }
        } catch (e: Exception) {
            return emptyList<Cand>() to "ZIP khul nahi saki: ${e.message}"
        }
        return out to (if (out.isEmpty()) "ZIP mein koi SKILL.md nahi mili." else "")
    }

    /** Checks whether a newer version of an installed skill exists and installs it. */
    fun update(c: Context, id: String): String {
        val m = meta(c, id)
        val src = m.optString("src")
        if (!src.startsWith("gh:")) return "Is skill ka source GitHub nahi, update nahi ho sakti."
        val body = src.removePrefix("gh:")
        val repoPart = body.substringBefore(":")
        val path = body.substringAfter(":")
        val owner = repoPart.substringBefore("/")
        val repo = repoPart.substringAfter("/").substringBefore("@")
        val branch = repoPart.substringAfter("@")
        val text = fetchFile(c, owner, repo, branch, path) ?: return "Source tak pohanch nahi saki."
        val cand = makeCand(path, text, src)
        if (cand.meta.optString("hash") == m.optString("hash")) return "Pehle se naya hai, koi update nahi."
        if (cand.risk == "high") return "Naya version khatarnak lag raha hai (${cand.warnings.joinToString(", ")}), install nahi kiya."
        return "Update ho gaya. " + install(c, cand)
    }
}
