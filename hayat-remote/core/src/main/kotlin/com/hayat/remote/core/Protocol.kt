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
    const val STATE = "STATE"

    const val UP = "UP"
    const val DOWN = "DOWN"
    const val LEFT = "LEFT"
    const val RIGHT = "RIGHT"
    const val OK = "OK"
    const val BACK = "BACK"
    const val HOME = "HOME"
    const val MENU = "MENU"
    const val RECENTS = "RECENTS"
    const val ENTER = "ENTER"
    const val POWER = "POWER"

    const val VOL_UP = "VOL_UP"
    const val VOL_DOWN = "VOL_DOWN"
    const val MUTE = "MUTE"

    const val PLAY = "PLAY"
    const val PAUSE = "PAUSE"
    const val PLAY_PAUSE = "PLAY_PAUSE"
    const val STOP = "STOP"
    const val NEXT = "NEXT"
    const val PREV = "PREV"
    const val REWIND = "REWIND"
    const val FORWARD = "FORWARD"

    const val APPS = "APPS"
    const val LAUNCH = "LAUNCH"
    const val SEARCH = "SEARCH"
    const val TEXT = "TEXT"

    const val MOUSE_MODE = "MOUSE_MODE"
    const val MOUSE_MOVE = "MOUSE_MOVE"
    const val CLICK = "CLICK"
    const val LONG_CLICK = "LONG_CLICK"
    const val SCROLL = "SCROLL"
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
 * Every command is answered with exactly one Ack (except high-rate cursor moves, which the
 * sender marks "noack"). UNSUPPORTED and FAILED carry a reason, so the controller never has
 * to guess whether something really happened.
 */
data class Ack(val id: String, val status: AckStatus, val detail: String) {
    fun toJson(): String =
        JSONObject().put("t", "ack").put("id", id).put("status", status.name).put("detail", detail).toString()

    companion object {
        fun parse(o: JSONObject): Ack =
            Ack(o.getString("id"), AckStatus.valueOf(o.getString("status")), o.optString("detail", ""))
    }
}
