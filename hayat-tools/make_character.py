#!/usr/bin/env python3
"""Builds the character pack inside the GitHub build.
If an HTML file with the six HAYAT reaction videos (HAYAT_character_preview.html) is in the repo root, the videos are
taken out of it, named by mood and baked into the app as the default character. Nothing is saved back to the repo.
If no such file exists, nothing changes.
"""
import base64
import glob
import os
import re
import shutil
import subprocess
import sys

OUT = 'hayat-old/app/src/main/assets/characters/female'
TMP = '/tmp/charbuild'

src = None
for f in sorted(glob.glob('*.html')):
    s = open(f, encoding='utf-8', errors='replace').read()
    if 'id="talk"' in s and 'data:video/mp4;base64,' in s:
        src = s
        print('character source:', f)
        break
if src is None:
    print('no character HTML in the repo root, keeping the default character')
    sys.exit(0)

os.makedirs(TMP, exist_ok=True)
found = {}
for m in re.finditer(r'<video([^>]*?)src="data:video/mp4;base64,([A-Za-z0-9+/=]+)"', src):
    idm = re.search(r'id="([^"]+)"', m.group(1))
    if idm:
        p = f'{TMP}/{idm.group(1)}.mp4'
        open(p, 'wb').write(base64.b64decode(m.group(2)))
        found[idm.group(1)] = p
print('videos found:', sorted(found))
if 'idle' not in found or 'talk' not in found:
    print('idle/talk missing, keeping the default character')
    sys.exit(0)

shutil.rmtree(OUT, ignore_errors=True)
os.makedirs(OUT)


def ff(*args):
    subprocess.run(['ffmpeg', '-y', '-v', 'error', *args], check=True)


def plain(key, name):
    if key in found:
        ff('-i', found[key], '-c:v', 'copy', '-an', '-movflags', '+faststart', f'{OUT}/{name}')


def pingpong(key, name, start, length):
    if key in found:
        ff('-ss', str(start), '-t', str(length), '-i', found[key], '-an', '-filter_complex',
           '[0:v]split[a][b];[b]reverse[r];[a][r]concat=n=2:v=1[v]', '-map', '[v]',
           '-c:v', 'libx264', '-crf', '23', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', f'{OUT}/{name}')


plain('idle', 'idle_a_video.mp4')
plain('talk', 'talking_a_video.mp4')
plain('listen', 'listening_a_video.mp4')
plain('laugh', 'laughing_a_video.mp4')
if 'sad' in found:
    ff('-i', found['sad'], '-an', '-vf', 'scale=720:1280:force_original_aspect_ratio=increase,crop=720:1280',
       '-c:v', 'libx264', '-crf', '21', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', f'{OUT}/sad_a_video.mp4')
# the thinking clip holds a smile, a thoughtful look and a shy look
pingpong('think', 'thinking_a_video.mp4', 2.5, 5.5)
pingpong('think', 'happy_a_video.mp4', 0.0, 2.0)
pingpong('think', 'blushing_a_video.mp4', 4.0, 1.5)
ff('-ss', '2.0', '-i', found['idle'], '-frames:v', '1', '-q:v', '2', f'{OUT}/idle_main.jpg')
print('character files:', sorted(os.listdir(OUT)))

# the phone copies the built-in character once; make this new one replace the old copy (and any old import)
chp = 'hayat-old/app/src/main/java/com/hayat/app/Character.kt'
s = open(chp, encoding='utf-8').read()
s = s.replace('characters_default/.v5', 'characters_default/.v6')
if 'characters/female").deleteRecursively()' not in s:
    s = s.replace('            File(c.filesDir, "characters_default").deleteRecursively()\n',
                  '            File(c.filesDir, "characters_default").deleteRecursively()\n'
                  '            File(c.filesDir, "characters/female").deleteRecursively()\n', 1)
open(chp, 'w', encoding='utf-8').write(s)
print('Character.kt updated for the new default character')
