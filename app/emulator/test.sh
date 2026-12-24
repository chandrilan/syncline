#!/bin/sh
# Runs the tests on the phone that is already there. Build first: ./gradlew assembleDebug assembleDebugAndroidTest
# Not through Gradle, which downloads more tools just for this step and then fails when a server says no.
set -eu
cd "$(dirname "$0")/.."
adb="$ANDROID_HOME/platform-tools/adb"
out=build/outputs
"$adb" install -r -t $out/apk/debug/app-debug.apk > /dev/null
"$adb" install -r -t $out/apk/androidTest/debug/app-debug-androidTest.apk > /dev/null
emulator/future.sh io.github.chandrilan.syncline.next
result=$("$adb" shell am instrument -w io.github.chandrilan.syncline.next.test/androidx.test.runner.AndroidJUnitRunner)
echo "$result"
# am itself always succeeds.
case $result in *FAILURES* | *"Process crashed"* | *INSTRUMENTATION_FAILED*) exit 1 ;; esac
echo "$result" | grep -q '^OK ('
