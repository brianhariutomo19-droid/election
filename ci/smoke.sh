#!/bin/bash
# Jalankan Election di emulator, ambil screenshot, gagal kalau crash.
apk=$1
pkg=io.github.election
mkdir -p shots

shot() { adb exec-out screencap -p > "shots/$1.png"; }

# Ketuk elemen berdasarkan teks atau deskripsinya.
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb shell cat /sdcard/ui.xml > /tmp/ui.xml
  at=$(python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').iter('node'):
    if sys.argv[1] in (n.get('text'), n.get('content-desc')) or sys.argv[1] in n.get('text', ''):
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
  if [ -z "$at" ]; then echo "tidak ketemu: $1" | tee -a shots/catatan.txt; return 1; fi
  adb shell input tap $at
}

# Layar 720x1612 mendatar, kerapatan sama dengan HP sasaran.
adb shell wm size 720x1612
adb shell wm density 233
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb install "$apk" || exit 1
adb logcat -c

adb shell am start -W -n $pkg/.MainActivity
sleep 45
shot 1-tab-baru
tap_text "Menu" && sleep 4 && shot 2-menu
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell am start -n $pkg/.MainActivity -a android.intent.action.VIEW -d https://example.com
sleep 25
shot 3-halaman
adb shell input swipe 800 450 800 450 1500
sleep 4
shot 4-tekan-lama
adb shell input keyevent KEYCODE_BACK
sleep 2
tap_text "Extensions" && sleep 3 && tap_text "Android extension store" && sleep 15 && shot 5-toko-ekstensi
tap_text "Close"
sleep 2
tap_text "Menu" && sleep 3 && tap_text "Settings" && sleep 3 && shot 6-pengaturan

adb logcat -d > /tmp/logcat.txt
grep -E "AndroidRuntime|FATAL|Fatal signal|io\.github\.election" /tmp/logcat.txt | tail -200 > shots/log.txt
if grep -qE "Process: $pkg|Fatal signal.*(github\.election)" /tmp/logcat.txt; then
  echo "CRASH" | tee -a shots/catatan.txt
  exit 1
fi
adb shell pidof $pkg > /dev/null || { echo "aplikasi tidak berjalan" | tee -a shots/catatan.txt; exit 1; }
