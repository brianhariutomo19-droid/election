#!/bin/bash
# Jalankan Election di emulator, ambil screenshot, gagal kalau crash.
apk=$1
pkg=io.github.election
mkdir -p shots

shot() { adb exec-out screencap -p > "shots/$1.png"; }

# Cari elemen berdasarkan teks atau deskripsinya, cetak titik tengahnya.
find_text() {
  adb shell rm -f /sdcard/ui.xml
  for _ in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null && [ -s /tmp/ui.xml ] && break
    sleep 2
  done
  python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    nodes = list(ET.parse('/tmp/ui.xml').iter('node'))
except ET.ParseError:
    nodes = []
for n in nodes:
    want = sys.argv[1].lower()
    if want == n.get('content-desc', '').lower() or want in n.get('text', '').lower():
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
}

tap_text() {
  at=$(find_text "$1")
  if [ -z "$at" ]; then echo "tidak ketemu: $1" | tee -a shots/catatan.txt; return 1; fi
  adb shell input tap $at
}

# Layar mendatar 1612x720 (diatur lewat -skin), kerapatan sama dengan HP sasaran.
adb shell wm density 233
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell settings put secure immersive_mode_confirmations confirmed
adb install "$apk" || exit 1
adb logcat -c

adb shell am start -W -n $pkg/.MainActivity
sleep 45
adb shell wm size | tee -a shots/catatan.txt
shot 1-tab-baru
tap_text "Menu" && sleep 4 && shot 2-menu
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell am start -n $pkg/.MainActivity -a android.intent.action.VIEW -d https://example.com
sleep 25
shot 3-halaman
# Gulir ke bawah, cari warna tautan di layar, lalu tekan lama untuk menu klik kanan.
adb shell input swipe 806 650 806 150 200
sleep 1
adb shell input swipe 806 650 806 150 200
sleep 3
adb exec-out screencap > /tmp/screen.raw
link=$(python3 - <<'PY'
import struct
data = open('/tmp/screen.raw', 'rb').read()
w, h = struct.unpack('<II', data[:8])
start = len(data) - w * h * 4
hits = []
for y in range(130, h):
    for x in range(w):
        i = start + (y * w + x) * 4
        r, g, b = data[i], data[i + 1], data[i + 2]
        if b - r > 60 and b - g > 40 and r < 100:
            hits.append((x, y))
if len(hits) > 20:
    mid = hits[len(hits) // 2]
    print(mid[0], mid[1])
PY
)
if [ -n "$link" ]; then
  adb shell input swipe $link $link 1500
  sleep 4
  shot 4-klik-kanan
  adb shell input keyevent KEYCODE_BACK
  sleep 2
else
  shot 4-bawah-halaman
  echo "tautan tidak ketemu" >> shots/catatan.txt
fi
tap=$(find_text "Example Domain")
if [ -n "$tap" ]; then
  adb shell input swipe $tap $tap 1500
  sleep 3
  shot 4-menu-tab
  adb shell input keyevent KEYCODE_BACK
  sleep 2
fi
tap_text "Extensions" && sleep 4 && tap_text "Android extension store" && sleep 20 && shot 5-toko-ekstensi
tap_text "Close"
sleep 2
tap_text "Menu" && sleep 3 && tap_text "Settings" && sleep 3 && shot 6-pengaturan
tap_text "Close"
sleep 2
tap_text "Menu" && sleep 3 && tap_text "Theme & wallpaper" && sleep 4 && shot 7-tema
tap_text "Sunset" && sleep 3 && tap_text "Close" && sleep 2
tap_text "New tab" && sleep 4 && shot 8-wallpaper
tap_text "Theme & wallpaper" && sleep 4 && tap_text "Add photo" && sleep 6 && shot 9-pilih-foto
adb shell input keyevent KEYCODE_BACK
sleep 3
tabs() {
  echo "tab $1:" >> shots/catatan.txt
  adb shell run-as $pkg cat shared_prefs/MainActivity.xml >> shots/catatan.txt
}
tabs "sebelum ganti tema"
tap_text "Light" && sleep 30 && shot 10-tema-terang
tap_text "Close" && sleep 3 && shot 11-setelah-ganti-tema
adb shell input keyevent KEYCODE_HOME
sleep 3
tabs "setelah ganti tema"
adb shell am start -n $pkg/.MainActivity
sleep 5

adb logcat -d > /tmp/logcat.txt
grep -E "AndroidRuntime|FATAL|Fatal signal|io\.github\.election" /tmp/logcat.txt | tail -200 > shots/log.txt
if grep -qE "Process: $pkg|Fatal signal.*(github\.election)" /tmp/logcat.txt; then
  echo "CRASH" | tee -a shots/catatan.txt
  exit 1
fi
adb shell pidof $pkg > /dev/null || { echo "aplikasi tidak berjalan" | tee -a shots/catatan.txt; exit 1; }
