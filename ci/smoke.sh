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
# Ketuk penggeser pada persentase tertentu dari lebarnya.
slide() {
  adb shell rm -f /sdcard/ui.xml
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
  at=$(python3 - "$1" "$2" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    nodes = list(ET.parse('/tmp/ui.xml').iter('node'))
except ET.ParseError:
    nodes = []
for n in nodes:
    if n.get('content-desc') == sys.argv[1]:
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        print(int(x1 + 16 + (x2 - x1 - 32) * float(sys.argv[2])), (y1 + y2) // 2)
        break
PY
)
  if [ -z "$at" ]; then echo "tidak ketemu penggeser: $1" | tee -a shots/catatan.txt; return 1; fi
  adb shell input tap $at
  sleep 2
}

panel() {
  tap_text "Menu" && sleep 3 && tap_text "Theme & wallpaper" && sleep 4
}

# Gulir isi panel kanan ke bawah atau ke atas.
down() { adb shell input swipe 1450 600 1450 200 300; sleep 2; }
up() { adb shell input swipe 1450 200 1450 650 200; sleep 1; adb shell input swipe 1450 200 1450 650 200; sleep 2; }

# Pilih berkas di pemilih bawaan Android.
pick() {
  tap_text "Add" && sleep 8
  shot "pemilih-$1"
  if ! tap_text "$1"; then
    tap_text "Show roots" && sleep 3 && tap_text "Downloads" && sleep 5 && tap_text "$1"
  fi
  sleep 10
}

adb push ci/media/uji-foto.jpg /sdcard/Download/uji-foto.jpg
adb push ci/media/uji-video.mp4 /sdcard/Download/uji-video.mp4
for f in uji-foto.jpg uji-video.mp4; do
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/$f > /dev/null
done

tap_text "New tab" && sleep 4
tap_text "Menu" && sleep 3 && tap_text "History" && sleep 4 && shot 7-riwayat
tap_text "Close" && sleep 2
tap_text "Extensions" && sleep 4 && shot 7-ekstensi
tap_text "Close" && sleep 2
panel && shot 8-tema
pick uji-foto
shot 9-foto-panel
down && slide "Transparency" 0.55 && slide "Blur" 0.6 && shot 10-penggeser
tap_text "Close" && sleep 3 && shot 11-foto-kaca
panel && pick uji-video
shot 12-video-panel
tap_text "Close" && sleep 4 && shot 13-video
sleep 1
shot 14-video-lagi
panel && down && up && tap_text "Adjust crop" && sleep 5 && shot 15-potong
slide "Zoom" 0.3 && shot 16-potong-perbesar
tap_text "Save" && sleep 4
tap_text "Close" && sleep 4 && shot 17-video-terpotong
adb shell input keyevent KEYCODE_HOME
sleep 3
adb shell am start -n $pkg/.MainActivity
sleep 6
shot 18-kembali
tabs() {
  echo "tab $1:" >> shots/catatan.txt
  adb shell run-as $pkg cat shared_prefs/MainActivity.xml >> shots/catatan.txt
}
panel && tap_text "Light" && sleep 30 && shot 19-tema-terang
tap_text "Close" && sleep 3 && shot 20-terang-video
tabs "setelah ganti tema"

adb logcat -d > /tmp/logcat.txt
grep -E "AndroidRuntime|FATAL|Fatal signal|io\.github\.election" /tmp/logcat.txt | tail -200 > shots/log.txt
if grep -qE "Process: $pkg|Fatal signal.*(github\.election)" /tmp/logcat.txt; then
  echo "CRASH" | tee -a shots/catatan.txt
  exit 1
fi
adb shell pidof $pkg > /dev/null || { echo "aplikasi tidak berjalan" | tee -a shots/catatan.txt; exit 1; }
