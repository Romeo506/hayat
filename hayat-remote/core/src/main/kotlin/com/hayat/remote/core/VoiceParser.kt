package com.hayat.remote.core

sealed interface VoiceAction {
    data class Cmd(val cmd: String, val repeat: Int = 1) : VoiceAction
    data class OpenApp(val query: String) : VoiceAction
    data class Type(val text: String) : VoiceAction
    data object Unknown : VoiceAction
}

/**
 * Turns recognised speech into a remote action. Works on plain text, so it is unit-tested on
 * the JVM. English plus common romanised Urdu/Hindi phrases.
 */
object VoiceParser {
    private val splitter = Regex("[^\\p{L}\\p{N}]+")
    private val trailingCount = Regex("(?:^|\\s)(\\d{1,2})(?:\\s+(?:times|bar|baar))?$")

    private val typePrefixes = listOf("type ", "write ", "likho ", "search for ")
    private val openPrefixes = listOf("open ", "launch ", "start ", "kholo ")
    private val openSuffixes = listOf(" kholo", " khol do", " open karo", " open kar do", " chalao", " chala do", " lagao", " laga do", " open")

    private val countable = setOf(
        Commands.VOL_UP, Commands.VOL_DOWN, Commands.UP, Commands.DOWN, Commands.LEFT,
        Commands.RIGHT, Commands.NEXT, Commands.PREV,
    )

    private val rules: List<Pair<String, List<String>>> = listOf(
        Commands.VOL_UP to listOf(
            "volume up", "louder", "increase volume", "turn up", "awaz barhao", "awaz badhao",
            "awaaz barhao", "awaaz badhao", "volume barhao", "volume badhao", "volume tez", "volume zyada", "awaz tez",
        ),
        Commands.VOL_DOWN to listOf(
            "volume down", "quieter", "decrease volume", "turn down", "awaz kam", "awaaz kam",
            "volume kam", "awaz dheemi", "volume ghatao", "awaz ghatao",
        ),
        Commands.MUTE to listOf("mute", "unmute", "silent", "khamosh", "awaz band", "awaaz band", "chup"),
        Commands.STOP to listOf("stop"),
        Commands.PLAY_PAUSE to listOf("pause", "play", "resume", "ruko", "ruk jao", "chalao", "chalo"),
        Commands.NEXT to listOf("next", "agla", "agli", "skip"),
        Commands.PREV to listOf("previous", "pichla", "pichli", "last song"),
        Commands.REWIND to listOf("rewind"),
        Commands.FORWARD to listOf("forward", "aage"),
        Commands.RECENTS to listOf("recents", "recent apps", "recent"),
        Commands.MENU to listOf("menu"),
        Commands.HOME to listOf("home", "ghar"),
        Commands.BACK to listOf("back", "wapas", "vapas", "peeche"),
        Commands.ENTER to listOf("enter"),
        Commands.OK to listOf("ok", "okay", "select"),
        Commands.UP to listOf("up", "upar", "oopar"),
        Commands.DOWN to listOf("down", "neeche", "niche"),
        Commands.LEFT to listOf("left", "baen", "bayen", "baya"),
        Commands.RIGHT to listOf("right", "daen", "dayen", "daya"),
    )

    fun normalize(raw: String): String =
        raw.lowercase().split(splitter).filter { it.isNotEmpty() }.joinToString(" ")

    fun parse(raw: String): VoiceAction {
        var text = normalize(raw)
        if (text.startsWith("please ")) text = text.removePrefix("please ")
        if (text.endsWith(" please")) text = text.removeSuffix(" please")
        text = text.trim()
        if (text.isEmpty()) return VoiceAction.Unknown

        for (p in typePrefixes) {
            if (text.startsWith(p) && text.length > p.length) return VoiceAction.Type(text.removePrefix(p).trim())
        }
        for (p in openPrefixes) {
            if (text.startsWith(p) && text.length > p.length) return VoiceAction.OpenApp(text.removePrefix(p).trim())
        }
        for (s in openSuffixes) {
            if (text.endsWith(s) && text.length > s.length) return VoiceAction.OpenApp(text.removeSuffix(s).trim())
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
