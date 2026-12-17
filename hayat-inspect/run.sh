#!/bin/bash
K=hayat-old/app/src/main/java/com/hayat/app
echo "=== CHARACTER LINES 40-130"; sed -n '40,130p' $K/Character.kt | cut -c1-190
echo "=== CHARACTER LINES 157-200"; sed -n '157,200p' $K/Character.kt | cut -c1-190
echo "=== HOW MOOD IS PICKED"; grep -n "Mood\." $K/Brain.kt | cut -c1-170 | head -40
echo "=== LIPSYNC LEVEL"; grep -n "level" $K/Character.kt | cut -c1-170 | head -30
