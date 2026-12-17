#!/bin/bash
S=hayat-old/app/src/main
K=$S/java/com/hayat/app
echo "=== MENU (Chat saaf karo)"; grep -n -B 14 -A 6 "Chat saaf karo" $K/MainActivity.kt | head -70
echo "=== ELEVEN"; grep -rni "eleven" $S --include=*.kt | cut -c1-200 | head -30
echo "=== TOKEN LIMITS"; grep -rn "max_tokens\|maxOutputTokens\|maxTokens" $K | cut -c1-180 | head -20
echo "=== STORE FUNS"; grep -n "fun " $K/Store.kt | cut -c1-150 | head -70
echo "=== CHARACTER FUNS"; grep -n "fun \|^class \|^object \|assets\|\.mp4\|R.raw" $K/Character.kt | cut -c1-170 | head -70
echo "=== ASSETS"; find $S/assets $S/res/raw -type f 2>/dev/null | head -60; du -sh $S/assets $S/res/raw 2>/dev/null
echo "=== VOICE NAMES"; grep -rn "Aoede\|Kore\|voiceName\|Aditi" $K | cut -c1-170 | head -20
echo "=== SETUP VOICE LIST"; grep -n "Awaaz chunein\|Hayat ki awaaz\|Hayat ki awaz" $K/MainActivity.kt | cut -c1-170 | head
