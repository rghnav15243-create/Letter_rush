#!/bin/bash
# Installs the app on an emulator, opens it, taps through it and keeps screenshots and the log.
mkdir -p shots; P=com.letterrush.game
shot(){ adb exec-out screencap -p > shots/$1.png; }
adb install -r app/build/outputs/apk/debug/app-debug.apk | tee shots/install.txt
adb logcat -c
adb shell am start -W -n $P/.MainActivity | tee shots/start.txt; sleep 14; shot 1-home
read W H < <(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr x ' ')
adb shell input tap $((W*88/100)) $((H*8/100)); sleep 7; shot 2-coins
adb shell input keyevent 4; sleep 5; shot 3-back
adb shell input tap $((W*9/100)) $((H*8/100)); sleep 3; shot 4-settings
adb shell input keyevent 4; sleep 2
adb shell am start -W -a android.intent.action.VIEW -d "https://letter-rush.run.place/" >/dev/null 2>&1; sleep 2
adb shell am start -n $P/.MainActivity >/dev/null; sleep 3; shot 5-again
adb shell pidof $P > shots/pid.txt
adb logcat -d > /tmp/log.txt; grep -E "AndroidRuntime|FATAL|chromium|Billing|$P" /tmp/log.txt | tail -200 > shots/log.txt
exit 0
