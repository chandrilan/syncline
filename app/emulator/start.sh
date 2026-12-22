#!/bin/sh
# Starts a virtual phone without a window and returns when it is ready.
# Usage: start.sh <system image>, for example start.sh "android-33;default;x86_64"
# Needs ANDROID_HOME and, for a usable speed, /dev/kvm. The log of the emulator goes to emulator.log.
set -eu
image="system-images;$1"
log=${EMULATOR_LOG:-emulator.log}
# Or avdmanager and the emulator may look in different places.
export ANDROID_AVD_HOME="${ANDROID_AVD_HOME:-$HOME/.android/avd}"
mkdir -p "$ANDROID_AVD_HOME"
sdkmanager=$(ls -d "$ANDROID_HOME"/cmdline-tools/*/bin/sdkmanager | sort -V | tail -1)
avdmanager=$(dirname "$sdkmanager")/avdmanager

yes | "$sdkmanager" --licenses > /dev/null 2>&1 || true
"$sdkmanager" emulator platform-tools "$image" > /dev/null
echo no | "$avdmanager" create avd --force --name test --package "$image" --device pixel_6 > /dev/null

nohup "$ANDROID_HOME/emulator/emulator" -avd test -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 4096 -partition-size 6144 > "$log" 2>&1 &
"$(dirname "$0")/wait.sh" || { tail -50 "$log"; exit 1; }
