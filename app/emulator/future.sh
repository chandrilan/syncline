#!/bin/sh
# Makes the next version of Android treat an installed app as if it were already built for it, see section 5 of
# docs/ANDROID-API-MATRIX.md. Call it after every installation. Does nothing without SCENARIO_FUTURE.
#
# Usage: SCENARIO_FUTURE=38 future.sh <package>
set -eu
[ -n "${SCENARIO_FUTURE:-}" ] || exit 0
adb="$ANDROID_HOME/platform-tools/adb"
# A change that is not final yet has the number 10000 instead of the one of its version.
for level in "$SCENARIO_FUTURE" 10000; do "$adb" shell am compat enable-all "$level" "$1" || true; done
changes=$("$adb" shell dumpsys platform_compat | grep -E "enableSinceTargetSdk=($SCENARIO_FUTURE|10000)[;)]" || true)
on=$(echo "$changes" | grep -c "$1=true" || true)
echo "MEASURED $on of $(echo "$changes" | grep -c ChangeId || true) changes of Android $SCENARIO_FUTURE are forced for $1"
echo "$changes" | cut -c1-250
if [ "$on" -eq 0 ]; then echo "FAILED: nothing is forced, so this proves nothing"; exit 1; fi
