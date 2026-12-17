#!/usr/bin/env python3
"""Runs last: removes any line or block that an earlier patch added twice (self-healing, safe to run again)."""
BASE = 'hayat-old/app/src/main/java/com/hayat/app/'

# --- AI instruction lines: keep only the first copy of every ACTION line
p = BASE + 'AiClient.kt'
lines = open(p, encoding='utf-8').read().split('\n')
seen, out, removed = set(), [], 0
for ln in lines:
    key = ln.strip()
    if key.startswith('[[ACTION {"type"'):
        if key in seen:
            removed += 1
            continue
        seen.add(key)
    out.append(ln)
if removed:
    open(p, 'w', encoding='utf-8').write('\n'.join(out))
print('AiClient duplicate action lines removed:', removed)

# --- Skills.kt: keep only the first copy of every action branch
p = BASE + 'Skills.kt'
s = open(p, encoding='utf-8').read()
blocks = [
    '                "tool" -> ToolEngine.start(c, obj)\n',
    '                "task_start" -> TaskEngine.start(c, obj.optString("goal"))\n',
    '                "connections_open" -> {\n'
    '                    c.startActivity(Intent(c, ConnectionsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))\n'
    '                    "Connections ka screen khol diya."\n'
    '                }\n',
    '                "tasks_open" -> {\n'
    '                    c.startActivity(Intent(c, TasksActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))\n'
    '                    "Tasks ka screen khol diya."\n'
    '                }\n',
]
removed = 0
for b in blocks:
    first = s.find(b)
    if first < 0:
        continue
    head, tail = s[:first + len(b)], s[first + len(b):]
    n = tail.count(b)
    if n:
        removed += n
        s = head + tail.replace(b, '')
open(p, 'w', encoding='utf-8').write(s)
print('Skills.kt duplicate branches removed:', removed)
