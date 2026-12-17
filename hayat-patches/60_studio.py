#!/usr/bin/env python3
"""Menu entries, Code Studio screen, natural girl voice (safe to run again)."""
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


# ---- the + menu gets the new screens
mp = BASE + 'MainActivity.kt'
ms = open(mp, encoding='utf-8').read()
if 'Entry.open("code")' in ms:
    print('skip (already done): menu items')
else:
    rx = re.compile(r'(onClick = \{ plus = false; Brain\.clearChat\(\) \}\s*\))')
    items = (
        '\n                                DropdownMenuItem(text = { Text("\U0001F4BB  Code Studio") }, onClick = { plus = false; Entry.open("code") })'
        '\n                                DropdownMenuItem(text = { Text("\U0001F9E9  Skills") }, onClick = { plus = false; Entry.open("skills") })'
        '\n                                DropdownMenuItem(text = { Text("\U0001F517  Connections") }, onClick = { plus = false; Entry.open("connections") })'
        '\n                                DropdownMenuItem(text = { Text("\U0001F4CB  Tasks (agents)") }, onClick = { plus = false; Entry.open("tasks") })'
    )
    t, n = rx.subn(lambda m: m.group(1) + items, ms, count=1)
    if n:
        open(mp, 'w', encoding='utf-8').write(t)
        print('patched: menu items')
    else:
        print('WARNING: menu anchor not found')

edit(MAIN + 'AndroidManifest.xml',
     '<activity android:name=".TasksActivity" android:exported="false" />',
     '<activity android:name=".TasksActivity" android:exported="false" />\n        <activity android:name=".CodeStudioActivity" android:exported="false" />')

# ---- voice: no more robotic Hindi voice; young, lively girl style
edit(BASE + 'NeuralVoice.kt',
     'if (female && System.currentTimeMillis() >= seBlockedUntil) {',
     'if (false && female && System.currentTimeMillis() >= seBlockedUntil) {')
edit(BASE + 'NeuralVoice.kt',
     'val prompt = "Say this in a warm, natural, friendly voice like a close friend speaking Urdu/Hindi conversationally: $text"',
     'val prompt = (if (female) "Speak like a young, bubbly Pakistani girl influencer chatting with her followers: energetic, expressive, '
     'a smile in the voice, natural Urdu-Hindi conversational rhythm, lively pace, soft laughs where natural. Say: " '
     'else "Say this in a warm, natural, friendly voice like a close friend speaking Urdu/Hindi conversationally: ") + text')
