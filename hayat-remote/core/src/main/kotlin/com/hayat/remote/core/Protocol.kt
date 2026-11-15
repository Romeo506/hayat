package com.hayat.remote.core

import org.json.JSONObject

/** Wire-level constants and the small JSON message set shared by both apps. */
object Protocol {
    const val VERSION = 1
    const val DEFAULT_PORT = 48555
    const val SERVICE_TYPE = "_hayatremote._tcp."
    const val MAX_FRAME = 64 * 1024
}

enum class AckStatus { EXECUTED, UNSUPPORTED, FAILED }

object Commands {
    const val PING = "PING"
    const val CAPS = "CAPS"
}

data class CommandMsg(val id: String, val cmd: String, val args: JSONObject = JSONObject()) {
    fun toJson(): String =
        JSONObject().put("t", "cmd").put("id", id).put("cmd", cmd).put("args", args).toString()

    companion object {
        fun parse(o: JSONObject): CommandMsg =
            CommandMsg(o.getString("id"), o.getString("cmd"), o.optJSONObject("args") ?: JSONObject())
    }
}

/**
 * Every command is answered with exactly one Ack. UNSUPPORTED and FAILED carry a reason, so
 * the controller never has to guess whether something really happened.
 */
data class Ack(val id: String, val status: AckStatus, val detail: String) {
    fun toJson(): String =
        JSONObject().put("t", "ack").put("id", id).put("status", status.name).put("detail", detail).toString()

    companion object {
        fun parse(o: JSONObject): Ack =
            Ack(o.getString("id"), AckStatus.valueOf(o.getString("status")), o.optString("detail", ""))
    }
}
