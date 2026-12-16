#!/usr/bin/env python3
"""Task Engine hooks (safe to run again)."""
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


# BUG FIX: one read() could return only part of a long answer, so big GitHub replies could break. Read until the end.
edit(BASE + 'Tools.kt',
     '            val n = r.read(b)\n            if (n < 0) "" else String(b, 0, n)\n',
     '            var n = 0\n            while (n < b.size) {\n                val k = r.read(b, n, b.size - n)\n                if (k < 0) break\n                n += k\n            }\n            String(b, 0, n)\n')

# GitHub build status for the Tester agent
edit(BASE + 'Tools.kt',
     '        Fn("write_file", "repo,path,content,message,branch", true)\n    )',
     '        Fn("write_file", "repo,path,content,message,branch", true),\n        Fn("ci_status", "repo,branch")\n    )')
edit(BASE + 'Tools.kt',
     '            else -> "Ye function nahi hai: $fn"',
     '            "ci_status" -> CiTools.status(c, repo(c, a.optString("repo")), a.optString("branch"))\n            else -> "Ye function nahi hai: $fn"')

# unfinished tasks continue when the app starts
edit(BASE + 'Tools.kt', '        Shortcuts.ensure(c)\n', '        Shortcuts.ensure(c)\n        TaskEngine.boot(c)\n')
edit(BASE + 'Tools.kt',
     'mk("conn", "Connections", ConnectionsActivity::class.java))',
     'mk("conn", "Connections", ConnectionsActivity::class.java), mk("tasks", "Tasks", TasksActivity::class.java))')

# new AI actions
edit(BASE + 'Skills.kt',
     '"preview_html", "tool", "connections_open")',
     '"preview_html", "tool", "connections_open", "task_start", "tasks_open")')
edit(BASE + 'Skills.kt',
     '                "tool" -> ToolEngine.start(c, obj)\n',
     '                "task_start" -> TaskEngine.start(c, obj.optString("goal"))\n'
     '                "tasks_open" -> {\n'
     '                    c.startActivity(Intent(c, TasksActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))\n'
     '                    "Tasks ka screen khol diya."\n'
     '                }\n'
     '                "tool" -> ToolEngine.start(c, obj)\n')
edit(BASE + 'AiClient.kt',
     '[[ACTION {"type":"connections_open"}]]',
     '[[ACTION {"type":"connections_open"}]]\n'
     '[[ACTION {"type":"task_start","goal":"full description of the long job"}]]   (for big multi-step jobs like building or fixing an app: the app plans it, specialist agents do the steps with the connected tools, and the user follows it on the Tasks screen)\n'
     '[[ACTION {"type":"tasks_open"}]]')
edit(MAIN + 'AndroidManifest.xml',
     '<activity android:name=".ConnectionsActivity" android:exported="false" />',
     '<activity android:name=".ConnectionsActivity" android:exported="false" />\n        <activity android:name=".TasksActivity" android:exported="false" />')
