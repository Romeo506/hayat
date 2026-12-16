#!/usr/bin/env python3
"""Skills system hooks (safe to run again)."""
import os
import re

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


# the latest user message decides which skills are sent to the AI
edit(BASE + 'AiClient.kt',
     '        val turns = prepare(history, screen)\n',
     '        Skills.setQuery(history.lastOrNull { it.first == "user" }?.second ?: "")\n        val turns = prepare(history, screen)\n')

# tell the AI about the new actions
edit(BASE + 'AiClient.kt',
     '[[ACTION {"type":"skill_list"}]]',
     '[[ACTION {"type":"skill_list"}]]\n'
     '[[ACTION {"type":"skills_open"}]]   (opens the Skills screen where the user can add, switch off or delete skills)\n'
     '[[ACTION {"type":"skill_save","name":"short skill name"}]]   (when the user asks you to make a skill: first write the whole skill in ONE code block that starts with ```skill and begins with name: and description: lines, then clear instructions; the app saves it)')

# register the new screen
edit(MAIN + 'AndroidManifest.xml',
     '<activity android:name=".HtmlPreview" android:exported="false" />',
     '<activity android:name=".HtmlPreview" android:exported="false" />\n        <activity android:name=".SkillsActivity" android:exported="false" />')
