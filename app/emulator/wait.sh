#!/bin/sh
# Waits until the virtual phone has booted, also after "adb reboot", and switches animations off.
set -eu
adb="$ANDROID_HOME/platform-tools/adb"
end=$(($(date +%s) + 600))
until [ "$(timeout 10 "$adb" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] &&
    timeout 10 "$adb" shell pm path android > /dev/null 2>&1; do
  if [ "$(date +%s)" -gt $end ]; then echo "The emulator did not boot"; exit 1; fi
  sleep 2
done
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
  "$adb" shell settings put global $scale 0
done
# A locked screen would keep activities from showing.
"$adb" shell input keyevent KEYCODE_WAKEUP
"$adb" shell wm dismiss-keyguard
