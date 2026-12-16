#!/usr/bin/env python3
"""Connections and Tool Engine hooks (safe to run again)."""
import os

BASE = 'hayat-old/app/src/main/java/com/hayat/app/'
MAIN = 'hayat-old/app/src/main/'


def edit(path, old, new):
    s = open(path, encoding='utf-8').read()
    if new in s:
        print('skip (already done):', os.path.basename(path), new[:40].strip())
        return
    if old not in s:
        print('WARNING text not found:', os.path.basename(path), old[:60].strip())
        return
    open(path, 'w', encoding='utf-8').write(s.replace(old, new, 1))
    print('patched:', os.path.basename(path), new[:40].strip())


# the AI also hears about connected tools (only when something is connected)
edit(BASE + 'AiClient.kt', 'Memory.promptText(c) + Skills.promptText(c)',
     'Memory.promptText(c) + Skills.promptText(c) + ToolEngine.promptText(c)')

# let tool results come back into the chat
edit(BASE + 'Brain.kt', '    private fun reply(text0: String) {', '    fun reply(text0: String) {')

# new AI actions
edit(BASE + 'Skills.kt',
     'private val types = setOf("skill_add", "skill_save", "skill_remove", "skill_list", "skills_open", "preview_html")',
     'private val types = setOf("skill_add", "skill_save", "skill_remove", "skill_list", "skills_open", "preview_html", "tool", "connections_open")')
edit(BASE + 'Skills.kt',
     '                "skill_list" -> Skills.list(c)\n',
     '                "skill_list" -> Skills.list(c)\n'
     '                "tool" -> ToolEngine.start(c, obj)\n'
     '                "connections_open" -> {\n'
     '                    c.startActivity(Intent(c, ConnectionsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))\n'
     '                    "Connections ka screen khol diya."\n'
     '                }\n')
edit(BASE + 'AiClient.kt',
     '[[ACTION {"type":"skills_open"}]]',
     '[[ACTION {"type":"skills_open"}]]\n'
     '[[ACTION {"type":"connections_open"}]]   (opens the Connections screen where the user connects GitHub or their own API)')

edit(MAIN + 'AndroidManifest.xml',
     '<activity android:name=".SkillsActivity" android:exported="false" />',
     '<activity android:name=".SkillsActivity" android:exported="false" />\n        <activity android:name=".ConnectionsActivity" android:exported="false" />')
