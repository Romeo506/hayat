#!/usr/bin/env python3
"""Skills can use other installed skills: a skill whose text names another skill brings it along (safe to run again)."""
import os

BASE = 'hayat-old/app/src/main/java/com/hayat/app/'


def edit(path, old, new):
    s = open(path, encoding='utf-8').read()
    if new in s:
        print('skip (already done):', os.path.basename(path))
        return
    if old not in s:
        print('WARNING text not found:', os.path.basename(path), old[:60].strip())
        return
    open(path, 'w', encoding='utf-8').write(s.replace(old, new, 1))
    print('patched:', os.path.basename(path))


edit(BASE + 'Skills.kt',
     '        if (picked.isEmpty() && on.size <= 2) picked = on\n',
     '        if (picked.isEmpty() && on.size <= 2) picked = on\n'
     '        val withNeeded = on.filter { o -> picked.none { it.id == o.id } && o.name.length >= 4 && picked.any { it.body.contains(o.name, true) } }.take(2)\n'
     '        picked = picked + withNeeded\n')
