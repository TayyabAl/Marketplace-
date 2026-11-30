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
exit $R
