#!/bin/bash
# Essai de l'appli sur un Android 8.1 virtuel réglé comme le cadre (1280 x 800, 1 Go).
set -x
cd "$(dirname "$0")"; S=../../captures; mkdir -p $S; P=fr.famille.cadre
photo() { adb exec-out screencap -p > $S/$1.png; }
code() { sleep 5; toucher_champ; sleep 3; adb shell dumpsys window windows | grep mCurrentFocus | tee -a $S/focus.txt; adb shell input text "$1"; sleep 2; photo 0_clavier_$1; adb shell input keyevent 4; sleep 2; toucher "Afficher les photos"; }
toucher_champ() { adb shell uiautomator dump /sdcard/u.xml; adb shell cat /sdcard/u.xml | python3 -c "
import re,sys
t=sys.stdin.read(); m=re.search(r'EditText\".*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',t)
a,b,c,d=map(int,m.groups());print((a+c)//2,(b+d)//2)" | xargs adb shell input tap; }
toucher() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | python3 -c "
import re,sys
m=re.search(r'text=\"'+re.escape(sys.argv[1])+r'[^\"]*\".*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',sys.stdin.read())
a,b,c,d=map(int,m.groups());print((a+c)//2,(b+d)//2)" "$1" | xargs adb shell input tap; }
adb shell getprop ro.build.version.release
adb shell wm density 160; adb shell settings put system accelerometer_rotation 0; sleep 5; adb shell wm size
adb logcat -c

echo "== 1. Appli publiée, vrai script Google, code faux"
adb install -r ../../cadre.apk; adb shell am start -n $P/.Diaporama; sleep 5; photo 1_code; for i in 1 2 3 4 5 6; do adb shell dumpsys window windows | grep -E 'mCurrentFocus|mFocusedApp'; adb shell uptime; sleep 5; done | tee $S/focus.txt; photo 1_code_35s
code FAUXCODE1; sleep 25; photo 2_code_refuse
adb logcat -d -s Cadre:* | tee $S/reel.txt
adb uninstall $P

echo "== 2. Même code, album d'essai"
node serveur.js & sleep 1
adb install -r /tmp/essai.apk; adb shell am start -n $P/.Diaporama; sleep 4
code CADRE12345; sleep 12
for i in 1 2 3 4 5; do photo 3_photo_$i; adb shell input swipe 900 400 200 400 150; sleep 4; done
adb shell input tap 640 400; sleep 3; photo 4_menu; toucher "Durée de chaque"; sleep 2; photo 4_duree; toucher "30 secondes"; sleep 1
adb shell input tap 640 400; sleep 3; toucher "Bureau"; sleep 2; photo 4_bureau; adb shell input keyevent 4
adb shell dumpsys meminfo $P | grep -E "TOTAL|Java Heap|Graphics" | tee $S/memoire.txt
adb shell dumpsys cpuinfo | grep -i famille | tee -a $S/memoire.txt
adb logcat -d | grep -E "Cadre|FATAL|AndroidRuntime.*$P" | tail -40 | tee $S/journal.txt

echo "== 3. Redémarrage sans réseau"
kill %1
adb reboot; adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 2; done; sleep 60
adb shell dumpsys activity activities | grep -E "mResumedActivity|ResumedActivity" | tee $S/apres_redemarrage.txt
photo 5_apres_redemarrage
true
