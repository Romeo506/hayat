#!/usr/bin/env python3
"""Research Studio entry in the + menu (safe to run again)."""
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


edit(BASE + 'CodeStudioActivity.kt',
     '                "connections" -> ConnectionsActivity::class.java\n',
     '                "connections" -> ConnectionsActivity::class.java\n                "research" -> ResearchActivity::class.java\n')

mp = BASE + 'MainActivity.kt'
ms = open(mp, encoding='utf-8').read()
if 'Entry.open("research")' in ms:
    print('skip (already done): research menu item')
else:
    rx = re.compile(r'(Entry\.open\("tasks"\) \}\))')
    item = '\n                                DropdownMenuItem(text = { Text("\U0001F50E  Research Studio") }, onClick = { plus = false; Entry.open("research") })'
    t, n = rx.subn(lambda m: m.group(1) + item, ms, count=1)
    if n:
        open(mp, 'w', encoding='utf-8').write(t)
        print('patched: research menu item')
    else:
        print('WARNING: tasks menu anchor not found')

edit(MAIN + 'AndroidManifest.xml',
     '<activity android:name=".CodeStudioActivity" android:exported="false" />',
     '<activity android:name=".CodeStudioActivity" android:exported="false" />\n        <activity android:name=".ResearchActivity" android:exported="false" />')
