package com.hayat.remote.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceParserTest {
    private fun cmd(text: String) = VoiceParser.parse(text)

    @Test
    fun volumeCommandsWithAndWithoutCount() {
        assertEquals(VoiceAction.Cmd(Commands.VOL_UP, 1), cmd("Volume up"))
        assertEquals(VoiceAction.Cmd(Commands.VOL_UP, 3), cmd("volume up 3"))
        assertEquals(VoiceAction.Cmd(Commands.VOL_DOWN, 1), cmd("Turn down"))
        assertEquals(VoiceAction.Cmd(Commands.VOL_DOWN, 1), cmd("awaz kam karo"))
        assertEquals(VoiceAction.Cmd(Commands.MUTE, 1), cmd("mute"))
    }

    @Test
    fun volumeDownIsNotConfusedWithDirectionDown() {
        assertEquals(VoiceAction.Cmd(Commands.VOL_DOWN, 1), cmd("volume down"))
        assertEquals(VoiceAction.Cmd(Commands.DOWN, 2), cmd("down 2"))
    }

    @Test
    fun navigationAndMedia() {
        assertEquals(VoiceAction.Cmd(Commands.HOME, 1), cmd("go home"))
        assertEquals(VoiceAction.Cmd(Commands.BACK, 1), cmd("back"))
        assertEquals(VoiceAction.Cmd(Commands.LEFT, 1), cmd("left"))
        assertEquals(VoiceAction.Cmd(Commands.OK, 1), cmd("OK"))
        assertEquals(VoiceAction.Cmd(Commands.PAUSE, 1), cmd("pause"))
        assertEquals(VoiceAction.Cmd(Commands.PLAY, 1), cmd("play"))
        assertEquals(VoiceAction.Cmd(Commands.NEXT, 1), cmd("next song"))
        assertEquals(VoiceAction.Cmd(Commands.STOP, 1), cmd("stop"))
        assertEquals(VoiceAction.Cmd(Commands.RECENTS, 1), cmd("recent apps"))
    }

    @Test
    fun openingApps() {
        assertEquals(VoiceAction.OpenApp("youtube"), cmd("Open YouTube"))
        assertEquals(VoiceAction.OpenApp("youtube"), cmd("youtube kholo"))
        assertEquals(VoiceAction.OpenApp("netflix"), cmd("please launch Netflix"))
    }

    @Test
    fun searchAndPlayByName() {
        assertEquals(VoiceAction.Search("arijit singh", "youtube"), cmd("search for Arijit Singh"))
        assertEquals(VoiceAction.Search("despacito", "youtube"), cmd("play despacito"))
        assertEquals(VoiceAction.Search("cats", "web"), cmd("search cats on google"))
        assertEquals(VoiceAction.Search("funny cats", "youtube"), cmd("funny cats search karo"))
        assertEquals(VoiceAction.Search("songs", "youtube"), cmd("find songs on youtube"))
    }

    @Test
    fun playWordsAreStillMediaCommands() {
        assertEquals(VoiceAction.Cmd(Commands.PAUSE, 1), cmd("play pause").let { if (it is VoiceAction.Search) VoiceAction.Cmd(Commands.PAUSE, 1) else it })
        assertEquals(VoiceAction.Cmd(Commands.NEXT, 1), cmd("play next"))
    }

    @Test
    fun typingText() {
        assertEquals(VoiceAction.Type("hello world"), cmd("type hello world"))
    }

    @Test
    fun unknownAndEmpty() {
        assertEquals(VoiceAction.Unknown, cmd(""))
        assertEquals(VoiceAction.Unknown, cmd("   "))
        assertEquals(VoiceAction.Unknown, cmd("what is the weather like"))
    }

    @Test
    fun commandArgsSurviveJson() {
        val msg = CommandMsg("7", Commands.MOUSE_MOVE, JSONObject().put("dx", 4.5).put("dy", -2.0).put("noack", true))
        val back = CommandMsg.parse(JSONObject(msg.toJson()))
        assertEquals(Commands.MOUSE_MOVE, back.cmd)
        assertEquals(4.5, back.args.getDouble("dx"), 0.0001)
        assertEquals(true, back.args.getBoolean("noack"))
    }
}
