#!/usr/bin/env python3
"""Small, safe edits to the old HAYAT source (hayat-old).
Every edit can run again without doing anything twice. A missing text only prints a WARNING.
"""
import re

BASE = 'hayat-old/app/src/main/java/com/hayat/app/'


def rep(file, old, new):
    path = BASE + file
    s = open(path, encoding='utf-8').read()
    if new in s:
        print('skip (already done):', file, old[:40].strip())
        return
    if old not in s:
        print('WARNING text not found:', file, old[:60].strip())
        return
    open(path, 'w', encoding='utf-8').write(s.replace(old, new, 1))
    print('patched:', file, old[:40].strip())


def rex(file, pattern, new):
    path = BASE + file
    s = open(path, encoding='utf-8').read()
    if new in s:
        print('skip (already done):', file, new[:40].strip())
        return
    t, n = re.subn(pattern, new, s, count=1)
    if n == 0:
        print('WARNING pattern not found:', file, pattern[:60])
        return
    open(path, 'w', encoding='utf-8').write(t)
    print('patched (regex):', file, new[:40].strip())


# ---- Gemini: current model name first
rep('AiClient.kt',
    '        out.add("gemini-2.5-flash-lite")\n',
    '        out.add("gemini-3.5-flash-lite")\n        out.add("gemini-2.5-flash-lite")\n')

# ---- SPEED 1: voice. Do not wait 35 seconds for a downloaded sentence; after 8 seconds the phone voice speaks it.
rep('NeuralVoice.kt', 'it0.fut.get(35, TimeUnit.SECONDS)', 'it0.fut.get(8, TimeUnit.SECONDS)')
rep('NeuralVoice.kt', 'body, 30000) ?: continue', 'body, 15000) ?: continue')
rep('NeuralVoice.kt', 'val b = http(url, null, 30000) ?: return null', 'val b = http(url, null, 15000) ?: return null')
rep('NeuralVoice.kt', 'Executors.newFixedThreadPool(2)', 'Executors.newFixedThreadPool(3)')
rep('NeuralVoice.kt',
    'val order = (listOfNotNull(geminiModelOk) + geminiModels).distinct()',
    'val order = (listOfNotNull(geminiModelOk) + geminiModels).distinct().take(2)')

# ---- SPEED 2: AI. Do not wait long on a service that is slow; the next one is tried sooner.
rex('AiClient.kt', r'connectTimeout = 8000(\s+)readTimeout = 30000', r'connectTimeout = 6000\1readTimeout = 20000')
rex('AiClient.kt', r'connectTimeout = 15000(\s+)readTimeout = 45000', r'connectTimeout = 8000\1readTimeout = 25000')
