#!/bin/bash
mkdir -p out
adb install -r app/build/outputs/apk/release/app-release.apk > out/install.txt 2>&1
adb logcat -c
adb shell am start -W -n com.tayyab.marketplace/.MainActivity > out/start.txt 2>&1
sleep 20
adb shell input tap 540 1700; sleep 3
adb shell pidof com.tayyab.marketplace > out/pid.txt
adb exec-out screencap -p > out/screen.png
adb logcat -d -v time > out/logcat_full.txt
grep -E "AndroidRuntime|FATAL|Process: com.tayyab|Caused by|at com.tayyab" out/logcat_full.txt | head -120 > out/crash.txt
if [ -s out/pid.txt ] && ! grep -q "FATAL EXCEPTION" out/crash.txt; then echo "ALIVE" > out/STATUS.txt; else echo "CRASHED" > out/STATUS.txt; fi
cat out/STATUS.txt out/crash.txt
grep -q ALIVE out/STATUS.txt || exit 1
./gradlew --no-daemon :app:connectedDebugAndroidTest > out/instrumented.txt 2>&1; R=$?
adb logcat -d -s M360_TEST:I > out/m360_test.txt
cp -r app/build/outputs/androidTest-results out/ 2>/dev/null || true
tail -40 out/instrumented.txt
# ---- screenshots of the main tabs (debug build, onboarding skipped) ----
./gradlew --no-daemon -q :app:installDebug > out/install_debug.txt 2>&1
P=com.tayyab.marketplace.debug
printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n<string name="json">{&quot;onboarded&quot;:true,&quot;businessName&quot;:&quot;Tayyab Store&quot;,&quot;phone&quot;:&quot;0300-1234567&quot;}</string>\n</map>\n' > prefs.xml
adb push prefs.xml /data/local/tmp/m360_settings.xml
adb shell run-as $P mkdir -p shared_prefs
adb shell run-as $P cp /data/local/tmp/m360_settings.xml shared_prefs/m360_settings.xml
adb shell am force-stop $P
adb logcat -c
adb shell am start -W -n $P/com.tayyab.marketplace.MainActivity
sleep 15
adb exec-out screencap -p > out/home.png
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
Y=$((H - H / 22))
adb shell input tap $((W * 3 / 8)) $Y; sleep 8; adb exec-out screencap -p > out/trends.png
adb shell input tap $((W * 5 / 8)) $Y; sleep 6; adb exec-out screencap -p > out/products.png
adb shell input tap $((W * 7 / 8)) $Y; sleep 6; adb exec-out screencap -p > out/orders.png
adb shell input tap $((W / 8)) $Y; sleep 4
adb logcat -d | grep -E "FATAL|AndroidRuntime" > out/ui_crash.txt || true
echo "screen $SIZE" >> out/STATUS.txt
if grep -q "FATAL EXCEPTION" out/ui_crash.txt; then echo "UI CRASH"; cat out/ui_crash.txt | head -40; exit 1; fi
exit $R
