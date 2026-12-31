#!/bin/sh
# The finishing test of stage 3 in docs/PLAN.md, on the phone that is already there, against a real Nextcloud:
# a planned two-way run is killed in the middle, the phone restarts, and afterwards both sides are equal.
# Then: a run that Android stops is continued, and a run without network is made up for.
#
# Usage: scenario.sh <rclone for this computer> <rclone.conf of the test servers>
# Build first (./gradlew assembleDebug) and start the servers (engine/src/integrationTest/servers/start.sh).
set -eu
rclone=$(realpath "$1")
conf=$(realpath "$2")
here=$(realpath "$(dirname "$0")")
adb="$ANDROID_HOME/platform-tools/adb"
pkg=io.github.chandrilan.syncline.next
folder=/sdcard/SynclineScenario
remote=scenario-$$
# New files on each side for the planned run. The nightly run uses many, for a long one in the background.
files=${SCENARIO_FILES:-700}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

say() { echo "== $(date +%T) $*"; }
# What rclone remembers, and what is there now. Shows why it took something for changed.
explain() {
  echo "-- times on the phone"
  "$adb" shell "ls -l --full-time $folder | head -30"
  echo "-- times on the server"
  cloud lsl "nextcloud:$remote" | head -30
  echo "-- last common state"
  "$adb" shell run-as $pkg sh -c "'for f in files/sync-state/*/bisync/*; do echo \"-- \$f\"; head -30 \"\$f\"; done'"
}
fail() {
  say "FAILED: $*"
  explain || true
  "$adb" logcat -d | grep -iE "syncline|WM-WorkerWrapper" | tail -40
  exit 1
}
app() {
  timeout 60 "$adb" shell am broadcast -n $pkg/io.github.chandrilan.syncline.DebugReceiver "$@" |
    sed -n 's/.*data="\(.*\)"$/\1/p'
}
# Android on the phone reaches the Nextcloud on this computer as if it were on the phone itself.
connect() { "$adb" reverse tcp:8080 tcp:8080 > /dev/null; }
cloud() { "$rclone" --config "$conf" "$@"; }

# Waits until the latest run of the task matches the pattern. The fields: id trigger state reason attempt transfers.
await() {
  end=$(($(date +%s) + $2))
  while :; do
    line=$(app --es cmd latest --el id "$task" || true)
    if echo "$line" | grep -qE "$1"; then say "$line"; return; fi
    if [ "$(date +%s)" -gt $end ]; then fail "waited for '$1', latest run: $line"; fi
    sleep "${3:-3}"
  done
}

# Ends the app and rclone like Android does when it needs the memory, and makes sure that they are gone. Up to Android 13
# "run-as" may not do that, there it takes the root access of the virtual phone.
kill_app() {
  pids=$("$adb" shell pidof librclone.so $pkg | tr -d '\r')
  [ -n "$pids" ] || fail "neither the app nor rclone is running"
  "$adb" shell run-as $pkg kill -9 $pids 2> /dev/null || "$adb" shell su 0 kill -9 $pids || true
  sleep 1
  for pid in $pids; do
    if "$adb" shell "[ -d /proc/$pid ]"; then fail "process $pid of the app is still there"; fi
  done
}

# What Android says about the jobs of the app: what they wait for, how much time they have left.
why_waiting() {
  "$adb" shell dumpsys jobscheduler $pkg > "$work/jobs.log" || true
  echo "-- jobs, $(grep -c "$pkg" "$work/jobs.log") lines name the app"
  grep -nE -A24 "(JOB|Job|job).*$pkg" "$work/jobs.log" | grep -vE "expirationTime|QuotaTracker" | cut -c1-200 | head -150
  grep -nEi "alarm in|Next (delay|deadline)|Slot #|(START|STOP).*$pkg" "$work/jobs.log" | cut -c1-200 | tail -40
  "$adb" shell dumpsys alarm | grep -E -A3 "(ELAPSED|RTC).*($pkg|JobScheduler|android\\})" | grep -E -A3 "$pkg|job" | head -30 || true
}

# Waits until the run has brought everything to the server. Only looks at the folders: a question to the app
# wakes it, WorkManager then starts the run on its own, and Android 15 takes the network away from an app that is
# awake for no reason of Android's. $1 seconds, $2 how the run then looks, see await.
await_files() {
  end=$(($(date +%s) + $1))
  while :; do
    here_now=$("$adb" shell ls $folder | wc -l)
    there_now=$(cloud lsf --files-only "nextcloud:$remote" | wc -l)
    if [ "$there_now" -ge "$here_now" ]; then break; fi
    if [ "$(date +%s)" -gt $end ]; then
      why_waiting
      fail "only $there_now of $here_now files are on the server"
    fi
    sleep 20
  done
  await "$2" 300 15
}

# Both sides hold the same files with the same content.
same() {
  rm -rf "$work/pulled"
  "$adb" pull $folder "$work/pulled" > /dev/null 2>&1 || return 1
  cloud check "$work/pulled" "nextcloud:$remote" --download > "$work/check.log" 2>&1
}

# $1 prefix, $2 number of files. Random content, so a mixed up file would show.
make_files() {
  mkdir -p "$work/$1"
  i=0
  while [ $i -lt "$2" ]; do
    head -c 20000 /dev/urandom > "$work/$1/$1-$i.bin"
    i=$((i + 1))
  done
}

say "Install"
"$adb" uninstall $pkg > /dev/null 2>&1 || true
"$adb" install -t "$here/../build/outputs/apk/debug/app-debug.apk" > /dev/null
"$here/future.sh" $pkg
"$adb" shell appops set --uid $pkg MANAGE_EXTERNAL_STORAGE allow
"$adb" shell pm grant $pkg android.permission.POST_NOTIFICATIONS
"$adb" shell am start -W -n $pkg/io.github.chandrilan.syncline.MainActivity > /dev/null
"$adb" shell run-as $pkg sh -c "'cat > files/rclone.conf'" < "$conf"
connect
"$adb" shell rm -rf $folder /sdcard/.syncline-backup
"$adb" shell mkdir -p $folder

say "First sync"
make_files old 20
"$adb" push "$work/old/." $folder > /dev/null
task=$(app --es cmd add --es local /storage/emulated/0/SynclineScenario --es remote nextcloud --es path "$remote")
preview=$(app --es cmd preview --el id "$task")
await "^$preview Manual Succeeded" 180
app --es cmd approve --el id "$preview" > /dev/null
app --es cmd run --el id "$task" > /dev/null
await "Manual Succeeded" 180
same || fail "not equal after the first sync: $(cat "$work/check.log")"

# Android freezes an app that nobody uses after about a minute. Only Android itself can start the run then.
say "A planned run while nobody looks"
make_files unseen 5
"$adb" push "$work/unseen/." $folder > /dev/null
now=$("$adb" shell date +%H:%M | tr -d '\r')
minute=$(echo "$now" | awk -F: '{ print ($1 * 60 + $2 + 4) % 1440 }')
app --es cmd daily --el id "$task" --ei minute "$minute" > /dev/null
started=$(date +%s)
"$adb" shell input keyevent KEYCODE_HOME
await_files 1200 "Schedule Succeeded"
echo "MEASURED finished $(($(date +%s) - started)) s after it was planned for 4 minutes later"
same || fail "not equal after the planned run: $(tail -20 "$work/check.log")"
say "PASSED: a planned run started while nobody looked"

# Some builds of Android lose the job of a planned run. Then only the alarm of the app is left.
say "Android forgets a planned run"
make_files forgotten 5
"$adb" push "$work/forgotten/." $folder > /dev/null
now=$("$adb" shell date +%H:%M | tr -d '\r')
minute=$(echo "$now" | awk -F: '{ print ($1 * 60 + $2 + 2) % 1440 }')
app --es cmd daily --el id "$task" --ei minute "$minute" > /dev/null
started=$(date +%s)
"$adb" shell input keyevent KEYCODE_HOME
kill_app
"$adb" shell cmd jobscheduler cancel $pkg
if "$adb" shell dumpsys jobscheduler $pkg | grep -E "^ *JOB .*$pkg"; then fail "Android still knows jobs of the app, so this proves nothing"; fi
"$adb" logcat -c
await_files 1200 "Schedule Succeeded"
"$adb" logcat -d | grep -m1 "Start proc.*GuardReceiver" || fail "something else than the alarm woke the app, so this proves nothing"
echo "MEASURED finished $(($(date +%s) - started)) s after it was planned for 2 minutes later"
same || fail "not equal after the forgotten run: $(tail -20 "$work/check.log")"
say "PASSED: a forgotten run was made up for"

say "The self-test of the app"
"$adb" shell am start -W -n $pkg/io.github.chandrilan.syncline.MainActivity > /dev/null
app --es cmd selftest --es remote nextcloud > /dev/null
# $1 what the report has to hold, $2 seconds. Reads the file, as a question to the app would wake it.
await_report() {
  end=$(($(date +%s) + $2))
  while :; do
    report=$("$adb" shell run-as $pkg cat files/self-test.json 2> /dev/null || true)
    if echo "$report" | grep -qE "$1"; then return; fi
    if [ "$(date +%s)" -gt $end ]; then why_waiting; fail "waited for '$1' in the self-test: $report"; fi
    sleep 5
  done
}
await_report '"done":[0-9]' 300
if echo "$report" | grep -q '"verdict":"Failed"'; then fail "the self-test found: $report"; fi
# Its last part has to start by itself, two minutes after the app was put away.
"$adb" shell input keyevent KEYCODE_HOME
await_report '"background":\{[^}]*"verdict"' 900
echo "$report" | grep -qE '"background":\{[^}]*"verdict":"Passed"' || fail "the self-test in the background: $report"
echo "MEASURED self-test: $(echo "$report" | grep -oE '"check":"[A-Za-z]+","verdict":"[A-Za-z]+"' | cut -d'"' -f4,8 | tr '"\n' '= ')"
say "PASSED: the self-test, also in the background"

# Android ends apps whenever it needs their memory. No restart of the phone comes to help here.
say "Android ends the app in the middle of a run"
round=1
while [ $round -le "${SCENARIO_KILLS:-1}" ]; do
  make_files "killed$round" 300
  "$adb" push "$work/killed$round/." $folder > /dev/null
  "$adb" shell input keyevent KEYCODE_HOME
  run=$(app --es cmd run --el id "$task")
  await "^$run Manual Running null [0-9]+ [1-9][0-9]+$" 180 2
  kill_app
  started=$(date +%s)
  sleep 3
  if [ -n "${SCENARIO_SHORT:-}" ]; then why_waiting; fi
  await_files 900 "^$run Manual Succeeded"
  echo "MEASURED finished $(($(date +%s) - started)) s after the app was killed"
  same || fail "not equal after the app was killed: $(tail -20 "$work/check.log")"
  round=$((round + 1))
done
say "PASSED: a killed app went on by itself"
if [ -n "${SCENARIO_SHORT:-}" ]; then exit 0; fi

say "Changes on both sides, then a planned run"
make_files phone "$files"
make_files cloud "$files"
"$adb" push "$work/phone/." $folder > /dev/null
cloud copy "$work/cloud" "nextcloud:$remote"
"$adb" shell rm $folder/old-1.bin
cloud deletefile "nextcloud:$remote/old-2.bin"
now=$("$adb" shell date +%H:%M | tr -d '\r')
minute=$(echo "$now" | awk -F: '{ print ($1 * 60 + $2 + 2) % 1440 }')
app --es cmd daily --el id "$task" --ei minute "$minute" > /dev/null
# Like a user who is not looking.
"$adb" shell input keyevent KEYCODE_HOME

say "Waiting for the planned run to be in the middle"
await "Schedule Running null [0-9]+ ([5-9][0-9]|[0-9]{3,})$" 420 2
memory=$("$adb" shell 'grep -E "VmHWM|VmRSS" /proc/$(pidof librclone.so)/status' | tr -s '\n\t\r ' ' ' || true)
echo "MEASURED rclone memory during the run: $memory"

restart() {
  before=$("$adb" shell cat /proc/sys/kernel/random/boot_id)
  "$adb" shell svc power reboot || true
  end=$(($(date +%s) + 180))
  while [ "$(timeout 10 "$adb" shell cat /proc/sys/kernel/random/boot_id 2> /dev/null || echo "$before")" = "$before" ]; do
    [ "$(date +%s)" -le $end ] || fail "the phone did not restart"
    sleep 2
  done
  "$here/wait.sh"
  connect
}

say "Kill and restart"
# Android runs the jobs of an app more rarely the less it is used, so this belongs to every result.
bucket() { "$adb" shell am get-standby-bucket $pkg | tr -d '\r'; }
echo "MEASURED standby bucket before the restart: $(bucket)"
kill_app
# Like the menu of the phone. "adb reboot" cuts it off instead, see the last step.
restart
echo "MEASURED standby bucket after the restart: $(bucket)"
if same; then fail "nothing was left to do, the run was not cut off in the middle"; fi

say "Waiting for the app to finish the run by itself"
# Without asking the app, which would wake it: only the folders tell.
started=$(date +%s)
end=$((started + 900 + files))
peak=0
until same; do
  if [ "$(date +%s)" -gt $end ]; then why_waiting
    echo "standby bucket: $(bucket), latest run: $(app --es cmd latest --el id "$task")"
    fail "still not equal: $(tail -20 "$work/check.log")"; fi
  # The highest memory that the running rclone has used so far, in KB.
  now=$("$adb" shell 'grep VmHWM /proc/$(pidof librclone.so)/status' 2> /dev/null | awk '{ print $2 }')
  if [ "${now:-0}" -gt "$peak" ]; then peak=$now; fi
  sleep 30
done
stops=$("$adb" logcat -d | grep -c "WM-SystemJobService: onStopJob" || true)
echo "MEASURED $((files * 2)) files finished in $(($(date +%s) - started)) s after the restart, rclone used up to $peak KB, Android stopped a job $stops times"
await "Schedule Succeeded" 120
count=$(cloud lsf -R --files-only "nextcloud:$remote" | wc -l)
# 20 old, 5 unseen, 5 forgotten, 300 for each time the app was killed, the new ones from each side, one deleted on each side.
expected=$((28 + 300 * ${SCENARIO_KILLS:-1} + 2 * files))
[ "$count" -eq "$expected" ] || fail "$count files instead of $expected"
say "PASSED: a killed run was made up for after a restart"
"$adb" shell 'find /sdcard/.syncline-backup -name old-2.bin' | grep -q old-2 || fail "deleted on the server, but no copy kept on the phone"
cloud lsf -R nextcloud: | grep -qE '(Syncline-Backup|\.syncline)/.*old-1' || fail "deleted on the phone, but no copy kept on the server"
say "PASSED: what was deleted is in the backup folders"

# $1 enable or disable. Flight mode too, as some images have more than Wi-Fi and mobile data.
network() {
  if [ "$1" = disable ]; then flight=enable; else flight=disable; fi
  "$adb" shell svc wifi "$1"
  "$adb" shell svc data "$1"
  "$adb" shell cmd connectivity airplane-mode $flight
  if [ "$1" = disable ]; then
    sleep 5
    "$adb" shell dumpsys connectivity | grep -m1 "Active default network"
    "$adb" shell dumpsys connectivity | grep -qm1 "Active default network: none" || fail "the phone is not offline"
  fi
}

# Plans a run of the schedule kind in a minute, with the app visible, so that it gets a foreground service.
# $1 whether only Wi-Fi is allowed, $2 whether only while charging.
plan_visible() {
  "$adb" shell am start -W -n $pkg/io.github.chandrilan.syncline.MainActivity > /dev/null
  now=$("$adb" shell date +%H:%M | tr -d '\r')
  minute=$(echo "$now" | awk -F: '{ print ($1 * 60 + $2 + 1) % 1440 }')
  app --es cmd daily --el id "$task" --ei minute "$minute" --ez wifi "$1" --ez charging "${2:-false}" > /dev/null
  # Android may start it late. This part is about what stops a run, so it goes on, but notes what Android waited for.
  # The alarm of the app makes up for a forgotten run after 15 minutes at the latest.
  running="Schedule Running null [0-9]+ [1-9][0-9]+$"
  planned=$(date +%s)
  until app --es cmd latest --el id "$task" | grep -qE "$running"; do
    if [ $(($(date +%s) - planned)) -gt 180 ]; then why_waiting; break; fi
    sleep 2
  done
  await "$running" 900 2
  echo "MEASURED running $(($(date +%s) - planned)) s after it was planned for the next minute"
  "$adb" shell input keyevent KEYCODE_HOME
}

say "A run that loses the server is made up for"
make_files lost 900
"$adb" push "$work/lost/." $folder > /dev/null
run=$(app --es cmd run --el id "$task")
await "^$run Manual Running null [0-9]+ [1-9][0-9]+$" 180 2
"$adb" reverse --remove-all
network disable
await "^$run Manual (Waiting|Interrupted)" 300 3
network enable
connect
await_files 900 "^$run Manual Succeeded"
same || fail "not equal after losing the server: $(tail -20 "$work/check.log")"
say "PASSED: a lost connection was made up for"

say "A run for Wi-Fi only stops when only mobile data is left"
make_files metered 900
"$adb" push "$work/metered/." $folder > /dev/null
plan_visible true
"$adb" shell svc data enable
"$adb" shell cmd wifi set-wifi-enabled disabled
await "Schedule (Interrupted|Waiting)" 120 3
"$adb" shell cmd wifi set-wifi-enabled enabled
await_files 900 "Schedule Succeeded"
same || fail "not equal after the run without Wi-Fi: $(tail -20 "$work/check.log")"
say "PASSED: Wi-Fi only holds during a run"

say "A run for charging only stops when the charger is pulled"
make_files charger 900
"$adb" push "$work/charger/." $folder > /dev/null
plan_visible false true
# Unplugging alone leaves the state at "charging", which no real phone does.
"$adb" shell dumpsys battery set status 3
"$adb" shell dumpsys battery unplug
await "Schedule (Interrupted|Waiting)" 120 3
"$adb" shell dumpsys battery reset
# Android reports charging only once the level rises or the battery is full.
"$adb" shell dumpsys battery set status 5
"$adb" shell dumpsys battery set level 100
await_files 900 "Schedule Succeeded"
"$adb" shell dumpsys battery reset
same || fail "not equal after the run without charger: $(tail -20 "$work/check.log")"
say "PASSED: charging only holds during a run"

sdk=$("$adb" shell getprop ro.build.version.sdk | tr -d '\r')

# From Android 15 on, background work of this kind ends after six hours a day. Here after 20 seconds.
if [ "$sdk" -ge 35 ]; then
  say "A planned run that reaches the time limit of Android is continued"
  "$adb" shell device_config put activity_manager data_sync_fgs_timeout_duration 20000
  make_files limit 700
  "$adb" push "$work/limit/." $folder > /dev/null
  "$adb" logcat -c
  plan_visible false
  await_files 900 "Schedule Succeeded"
  "$adb" logcat -d > "$work/limit.log"
  grep -m1 "FGS (dataSync) timed out" "$work/limit.log" || fail "the time limit was never reached, so this proves nothing"
  same || fail "not equal after the time limit: $(tail -20 "$work/check.log")"
  "$adb" shell device_config delete activity_manager data_sync_fgs_timeout_duration > /dev/null
  say "PASSED: the time limit did not lose anything"
fi

# Android 17 limits the memory of an app and of what it starts. Over the limit it first swaps and slows the app down,
# and only kills it if that is not enough. Either way the run has to be finished.
if [ "$sdk" -ge 37 ]; then
  say "The app over its memory limit"
  "$adb" shell am memory-limiter status || true
  make_files memory 900
  "$adb" push "$work/memory/." $folder > /dev/null
  "$adb" logcat -c
  run=$(app --es cmd run --el id "$task")
  await "^$run Manual Running null [0-9]+ [1-9][0-9]+$" 180 2
  # SELinux forbids kill -0, even through run-as.
  alive() { if [ -n "$("$adb" shell ps -p "$1" -o PID= | tr -d ' \r')" ]; then echo yes; else echo no; fi; }
  main=$("$adb" shell pidof $pkg | tr -d '\r')
  child=$("$adb" shell pidof librclone.so | tr -d '\r')
  [ "$(alive "$main") $(alive "$child")" = "yes yes" ] || fail "app $main and rclone $child should both be at work"
  uid=$("$adb" shell stat -c %u "/proc/$main" | tr -d '\r')
  # For app and rclone together, which not every build of Android 17 knows, and for the app alone.
  echo "limit for both: $("$adb" shell am memory-limiter manual -u "$uid" 100MB 2>&1 | head -1)"
  echo "limit for the app: $("$adb" shell am memory-limiter manual "$main" 8 2>&1 | head -1)"
  sleep 10
  echo "MEASURED 10 s after the limits: app alive $(alive "$main"), rclone alive $(alive "$child")"
  # Android notes it, unless the kernel is quicker and ends the app at the limit itself.
  "$adb" logcat -d | grep -E "(MemoryLimiter: onLimitExceeded|oom-kill: *constraint=CONSTRAINT_MEMCG).*uid=$uid\b" || fail "the app never went over the limit, so this proves nothing"
  await_files 900 "^$run Manual Succeeded"
  same || fail "not equal after the memory limit: $(tail -20 "$work/check.log")"
  "$adb" shell am memory-limiter manual -u "$uid" none > /dev/null 2>&1 || true
  say "PASSED: a memory limit did not lose anything"

  say "The home network with and without permission"
  # 10.0.2.2 is this computer as the emulator sees it, a private address like that of a Nextcloud at home.
  lib="$("$adb" shell pm path $pkg | head -1 | tr -d '\r' | sed 's/^package://; s,/[^/]*$,,')/lib/x86_64/librclone.so"
  # $1 the address. Any answer of the server, also a refusal, means that it was reached.
  lan() {
    "$adb" shell run-as $pkg sh -c "'TMPDIR=cache $lib lsd :webdav: --webdav-url http://$1:8080/remote.php/dav \
      --config /dev/null --retries 1 --low-level-retries 1 --contimeout 10s'" 2>&1 | grep -oE '([45][0-9][0-9] [A-Z][a-z]+|dial tcp.*)' | tail -1 | grep . || echo "no answer"
  }
  for change in revoke grant; do
    "$adb" shell pm $change $pkg android.permission.ACCESS_LOCAL_NETWORK || true
    # Without a job, Android takes the network from an app that is not visible. Revoking also ends the app.
    "$adb" shell am start -W -n $pkg/io.github.chandrilan.syncline.MainActivity > /dev/null
    echo "MEASURED after $change: home network: $(lan 10.0.2.2), the phone itself: $(lan 127.0.0.1)"
  done
  "$adb" shell input keyevent KEYCODE_HOME
fi

say "Without network the run waits"
network disable
echo "offline" > "$work/offline.txt"
"$adb" push "$work/offline.txt" $folder > /dev/null
run=$(app --es cmd run --el id "$task")
sleep 30
await "^$run Manual Waiting" 1
network enable
connect
await_files 600 "^$run Manual Succeeded"
same || fail "not equal after being offline: $(tail -20 "$work/check.log")"
say "PASSED: a run without network was made up for"

say "The tile in the quick settings"
tile=$pkg/io.github.chandrilan.syncline.outside.SyncTile
make_files tile 5
"$adb" push "$work/tile/." $folder > /dev/null
"$adb" shell cmd statusbar add-tile $tile
"$adb" shell cmd statusbar expand-settings
sleep 5
"$adb" shell cmd statusbar click-tile $tile
await_files 180 "Manual Succeeded"
"$adb" shell cmd statusbar collapse
same || fail "not equal after the tile: $(tail -20 "$work/check.log")"
say "PASSED: the tile started the syncs"

say "Without the permission for notifications"
"$adb" shell pm revoke $pkg android.permission.POST_NOTIFICATIONS
make_files quiet 5
"$adb" push "$work/quiet/." $folder > /dev/null
run=$(app --es cmd run --el id "$task")
await "^$run Manual Succeeded" 180
same || fail "not equal without notifications: $(tail -20 "$work/check.log")"
"$adb" shell pm grant $pkg android.permission.POST_NOTIFICATIONS
say "PASSED: it also works without notifications"

say "A planned run while the phone sleeps deeply"
make_files doze 5
"$adb" push "$work/doze/." $folder > /dev/null
now=$("$adb" shell date +%H:%M | tr -d '\r')
minute=$(echo "$now" | awk -F: '{ print ($1 * 60 + $2 + 2) % 1440 }')
app --es cmd daily --el id "$task" --ei minute "$minute" > /dev/null
"$adb" shell dumpsys battery unplug
"$adb" shell input keyevent KEYCODE_SLEEP
# Deep sleep is switched off on phones without a sensor for motion, and on these images.
"$adb" shell dumpsys deviceidle enable deep
"$adb" shell dumpsys deviceidle force-idle
sleep 180
asleep=$("$adb" shell dumpsys deviceidle get deep | tr -d '\r')
[ "$asleep" = IDLE ] || [ "$asleep" = IDLE_MAINTENANCE ] || fail "the phone does not sleep, so this proves nothing: $asleep"
echo "MEASURED files that came to the server while the phone slept: $(cloud lsf "nextcloud:$remote" | grep -c '^doze' || true) of 5"
"$adb" shell dumpsys deviceidle unforce
"$adb" shell dumpsys deviceidle disable deep
"$adb" shell dumpsys battery reset
"$adb" shell input keyevent KEYCODE_WAKEUP
await_files 900 "Schedule Succeeded"
same || fail "not equal after deep sleep: $(tail -20 "$work/check.log")"
say "PASSED: a run was made up for after deep sleep"

# Android notes only now and then how much an app is used. If the phone loses power before, an app installed that day
# counts as never used, and its jobs wait until it is opened. Seen after "adb reboot" on the images with Google's apps.
say "An app that counts as never used"
"$adb" shell am set-standby-bucket $pkg never || true
echo "MEASURED standby bucket: $(bucket)"
"$adb" shell cmd deviceidle whitelist +$pkg
sleep 2
echo "MEASURED standby bucket with the exemption from battery saving: $(bucket)"
