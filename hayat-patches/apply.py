#!/usr/bin/env python3
"""Small, safe edits to the old HAYAT source (hayat-old).
Every edit can run again without doing anything twice. A missing text only prints a WARNING.
"""
import colorsys
import glob
import os
import re

BASE = 'hayat-old/app/src/main/java/com/hayat/app/'
MAIN = 'hayat-old/app/src/main/'


def edit(path, old, new, regex=False):
    s = open(path, encoding='utf-8').read()
    if new in s:
        print('skip (already done):', os.path.basename(path), new[:40].strip())
        return
    if regex:
        t, n = re.subn(old, new, s, count=1)
        ok = n > 0
    else:
        ok = old in s
        t = s.replace(old, new, 1) if ok else s
    if not ok:
        print('WARNING text not found:', os.path.basename(path), old[:60].strip())
        return
    open(path, 'w', encoding='utf-8').write(t)
    print('patched:', os.path.basename(path), new[:40].strip())


def rep(file, old, new):
    edit(BASE + file, old, new)


def rex(file, pattern, new):
    edit(BASE + file, pattern, new, regex=True)


# ---- Gemini: current model name first
rep('AiClient.kt',
    '        out.add("gemini-2.5-flash-lite")\n',
    '        out.add("gemini-3.5-flash-lite")\n        out.add("gemini-2.5-flash-lite")\n')

# ---- SPEED: voice and AI waits
rep('NeuralVoice.kt', 'it0.fut.get(35, TimeUnit.SECONDS)', 'it0.fut.get(8, TimeUnit.SECONDS)')
rep('NeuralVoice.kt', 'body, 30000) ?: continue', 'body, 15000) ?: continue')
rep('NeuralVoice.kt', 'val b = http(url, null, 30000) ?: return null', 'val b = http(url, null, 15000) ?: return null')
rep('NeuralVoice.kt', 'Executors.newFixedThreadPool(2)', 'Executors.newFixedThreadPool(3)')
rep('NeuralVoice.kt',
    'val order = (listOfNotNull(geminiModelOk) + geminiModels).distinct()',
    'val order = (listOfNotNull(geminiModelOk) + geminiModels).distinct().take(2)')
rex('AiClient.kt', r'connectTimeout = 8000(\s+)readTimeout = 30000', r'connectTimeout = 6000\1readTimeout = 20000')
rex('AiClient.kt', r'connectTimeout = 15000(\s+)readTimeout = 45000', r'connectTimeout = 8000\1readTimeout = 25000')

# ---- NEW SYSTEMS: skills and live preview of pages the AI writes
ai_path = BASE + 'AiClient.kt'
ai = open(ai_path, encoding='utf-8').read()
if 'Skills.promptText(' in ai:
    print('skip (already done): skills in AI instructions')
else:
    ai2, n = re.subn(r'Memory\.promptText\((\w+)\)', r'Memory.promptText(\1) + Skills.promptText(\1)', ai, count=1)
    if n:
        open(ai_path, 'w', encoding='utf-8').write(ai2)
        print('patched: skills added to AI instructions')
    else:
        print('WARNING: Memory.promptText not found in AiClient.kt')

rep('AiClient.kt',
    '[[ACTION {"type":"remember","note":"short preference the user asked you to remember"}]]',
    '[[ACTION {"type":"remember","note":"short preference the user asked you to remember"}]]\n'
    '[[ACTION {"type":"skill_add","url":"https://github.com/owner/repo"}]]   (installs a text skill from a GitHub link; a skill only changes how you answer)\n'
    '[[ACTION {"type":"skill_remove","name":"skill name"}]]\n'
    '[[ACTION {"type":"skill_list"}]]\n'
    '[[ACTION {"type":"preview_html"}]]   (first write the whole page in ONE html code block in the same reply; the app then runs it so the user can test it and download it. Use this for websites, games and small tools)')
rep('Actions.kt',
    '        return text.replace(tag, "").trim() to obj\n',
    '        val mine = if (obj != null) NewActions.tryRun(text, obj) else null\n'
    '        if (mine != null) return (text.replace(tag, "").trim() + "\\n\\n" + mine).trim() to null\n'
    '        return text.replace(tag, "").trim() to obj\n')
edit(MAIN + 'AndroidManifest.xml', '</application>',
     '<activity android:name=".HtmlPreview" android:exported="false" />\n    </application>')


# ---- NEW LOOK: purple / neon colours -> gold and silver (logo colours)
def remap(rgb):
    r, g, b = (int(rgb[i:i + 2], 16) / 255 for i in (0, 2, 4))
    h, l, s = colorsys.rgb_to_hls(r, g, b)
    deg = h * 360
    if s <= 0.25 or not (170 <= deg <= 340):
        return rgb
    if deg < 250:
        h2, s2 = h, 0.08            # cyan / blue -> silver
    else:
        h2, s2 = 42 / 360, min(max(s, 0.5), 0.88)   # purple / magenta -> gold
    r2, g2, b2 = colorsys.hls_to_rgb(h2, l, s2)
    return '%02X%02X%02X' % (round(r2 * 255), round(g2 * 255), round(b2 * 255))


color_kt = [re.compile(r'(Color\(0x)([0-9A-Fa-f]{2})([0-9A-Fa-f]{6})(L?\))'),
            re.compile(r'(0x)([0-9A-Fa-f]{2})([0-9A-Fa-f]{6})(\.toInt\(\))')]
changed = 0
for f in glob.glob(BASE + '*.kt'):
    s = open(f, encoding='utf-8').read()
    t = s
    for rx in color_kt:
        t = rx.sub(lambda m: m.group(1) + m.group(2) + remap(m.group(3)) + m.group(4), t)
    if t != s:
        open(f, 'w', encoding='utf-8').write(t)
        changed += 1
print('colour files changed:', changed)

xml_rx = re.compile(r'#([0-9A-Fa-f]{2})?([0-9A-Fa-f]{6})(?![0-9A-Fa-f])')
for f in glob.glob(MAIN + 'res/values/themes.xml') + glob.glob(MAIN + 'res/drawable/*.xml'):
    if 'ic_launcher' in f:
        continue
    s = open(f, encoding='utf-8').read()
    t = xml_rx.sub(lambda m: '#' + (m.group(1) or '') + remap(m.group(2)), s)
    if t != s:
        open(f, 'w', encoding='utf-8').write(t)
        print('colour xml changed:', os.path.basename(f))
