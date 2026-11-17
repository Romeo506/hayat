package com.hayat.remote.core

sealed interface VoiceAction {
    data class Cmd(val cmd: String, val repeat: Int = 1) : VoiceAction
    data class OpenApp(val query: String) : VoiceAction
    data class Type(val text: String) : VoiceAction
    data class Search(val query: String, val target: String) : VoiceAction
    data object Unknown : VoiceAction
}

/**
 * Turns recognised speech into a remote action. Works on plain text, so it is unit-tested on
 * the JVM. English, romanised Urdu/Hindi, and the most common Urdu and Hindi script phrases.
 */
object VoiceParser {
    private val splitter = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    private val trailingCount = Regex("(?:^|\\s)(\\d{1,2})(?:\\s+(?:times|bar|baar))?$")

    private val typePrefixes = listOf("type ", "write ", "likho ")
    private val searchPrefixes = listOf("search for ", "search ", "find ", "dhundo ", "dhoondo ", "talash karo ")
    private val searchSuffixes = listOf(
        " search karo", " search kar do", " dhundo", " dhoondo", " talash karo",
        " تلاش کرو", " ڈھونڈو", " खोजो", " ढूंढो",
    )
    private val openPrefixes = listOf("open ", "launch ", "start ", "kholo ")
    private val openSuffixes = listOf(
        " kholo", " khol do", " open karo", " open kar do", " chalao", " chala do", " lagao", " laga do", " open",
        " کھولو", " खोलो",
    )
    private val notAQuery = setOf("it", "this", "video", "pause", "resume", "next", "previous", "back", "forward")

    private val countable = setOf(
        Commands.VOL_UP, Commands.VOL_DOWN, Commands.UP, Commands.DOWN, Commands.LEFT,
        Commands.RIGHT, Commands.NEXT, Commands.PREV,
    )

    private val rules: List<Pair<String, List<String>>> = listOf(
        Commands.VOL_UP to listOf(
            "volume up", "louder", "increase volume", "turn up", "awaz barhao", "awaz badhao",
            "awaaz barhao", "awaaz badhao", "volume barhao", "volume badhao", "volume tez", "volume zyada", "awaz tez",
            "آواز بڑھاؤ", "آواز زیادہ", "आवाज बढ़ाओ", "आवाज़ बढ़ाओ", "वॉल्यूम बढ़ाओ",
        ),
        Commands.VOL_DOWN to listOf(
            "volume down", "quieter", "decrease volume", "turn down", "awaz kam", "awaaz kam",
            "volume kam", "awaz dheemi", "volume ghatao", "awaz ghatao",
            "آواز کم", "आवाज कम", "आवाज़ कम", "वॉल्यूम कम",
        ),
        Commands.MUTE to listOf("mute", "unmute", "silent", "khamosh", "awaz band", "awaaz band", "chup", "خاموش", "میوٹ", "म्यूट", "चुप"),
        Commands.STOP to listOf("stop"),
        Commands.PAUSE to listOf("pause", "ruko", "ruk jao", "روکو", "رکو", "रुको", "रोको"),
        Commands.PLAY to listOf("play", "resume", "chalao", "chalo", "چلاؤ", "پلے", "चलाओ", "प्ले"),
        Commands.NEXT to listOf("next", "agla", "agli", "skip", "اگلا", "अगला"),
        Commands.PREV to listOf("previous", "pichla", "pichli", "last song", "پچھلا", "पिछला"),
        Commands.REWIND to listOf("rewind"),
        Commands.FORWARD to listOf("forward", "aage"),
        Commands.RECENTS to listOf("recents", "recent apps", "recent"),
        Commands.MENU to listOf("menu"),
        Commands.HOME to listOf("home", "ghar", "ہوم", "होम"),
        Commands.BACK to listOf("back", "wapas", "vapas", "peeche", "واپس", "वापस"),
        Commands.ENTER to listOf("enter"),
        Commands.OK to listOf("ok", "okay", "select"),
        Commands.UP to listOf("up", "upar", "oopar"),
        Commands.DOWN to listOf("down", "neeche", "niche"),
        Commands.LEFT to listOf("left", "baen", "bayen", "baya"),
        Commands.RIGHT to listOf("right", "daen", "dayen", "daya"),
    )

    fun normalize(raw: String): String =
        raw.lowercase().split(splitter).filter { it.isNotEmpty() }.joinToString(" ")

    private fun searchOf(query: String): VoiceAction {
        var q = query.trim()
        var target = "youtube"
        if (q.endsWith(" on google")) {
            q = q.removeSuffix(" on google").trim()
            target = "web"
        } else if (q.endsWith(" on youtube")) {
            q = q.removeSuffix(" on youtube").trim()
        }
        return if (q.isEmpty()) VoiceAction.Unknown else VoiceAction.Search(q, target)
    }

    fun parse(raw: String): VoiceAction {
        var text = normalize(raw)
        if (text.startsWith("please ")) text = text.removePrefix("please ")
        if (text.endsWith(" please")) text = text.removeSuffix(" please")
        text = text.trim()
        if (text.isEmpty()) return VoiceAction.Unknown

        for (p in typePrefixes) {
            if (text.startsWith(p) && text.length > p.length) return VoiceAction.Type(text.removePrefix(p).trim())
        }
        for (p in searchPrefixes) {
            if (text.startsWith(p) && text.length > p.length) return searchOf(text.removePrefix(p))
        }
        for (s in searchSuffixes) {
            if (text.endsWith(s) && text.length > s.length) return searchOf(text.removeSuffix(s))
        }
        for (p in openPrefixes) {
            if (text.startsWith(p) && text.length > p.length) return VoiceAction.OpenApp(text.removePrefix(p).trim())
        }
        for (s in openSuffixes) {
            if (text.endsWith(s) && text.length > s.length) return VoiceAction.OpenApp(text.removeSuffix(s).trim())
        }
        if (text.startsWith("play ") && text.length > 5) {
            val rest = text.removePrefix("play ").trim()
            if (rest !in notAQuery) return searchOf(rest)
        }

        val tokens = text.split(' ').toSet()
        for ((cmd, phrases) in rules) {
            if (phrases.any { matches(text, tokens, it) }) {
                val count = if (cmd in countable) {
                    trailingCount.find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 20) ?: 1
                } else {
                    1
                }
                return VoiceAction.Cmd(cmd, count)
            }
        }
        return VoiceAction.Unknown
    }

    private fun matches(text: String, tokens: Set<String>, phrase: String): Boolean =
        if (phrase.contains(' ')) text.contains(phrase) else tokens.contains(phrase)
}
