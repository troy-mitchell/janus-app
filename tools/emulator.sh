#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-only
#
# The Android emulator for the tests on a device, without a window.
#
#   tools/emulator.sh start [port]             make the virtual device if needed, start it, wait until it is up
#   tools/emulator.sh stop [port]              end it
#   tools/emulator.sh look DIRECTORY [port]    put what it shows and its log there, to find out why a test failed
#
# Needs ANDROID_HOME with what `tools/sdk.sh emulator` puts there, and /dev/kvm.
# ANDROID_AVD_HOME says where the virtual device lives. The port is even, 5554 if not given, and the
# device is then called emulator-<port>. Two emulators need two directories.
set -euo pipefail

image=$("$(dirname "$0")/sdk.sh" image)
name=janus
mode=${1:-}
if [ "$mode" = look ]; then to=${2:?look needs a directory}; shift; fi
port=${2:-5554}
device=emulator-$port
adb() { "$ANDROID_HOME/platform-tools/adb" -s "$device" "$@"; }
booted() { [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; }

case $mode in
start)
    if booted; then echo "$device runs already"; exit 0; fi
    export ANDROID_AVD_HOME=${ANDROID_AVD_HOME:-$HOME/.android/avd}
    mkdir -p "$ANDROID_AVD_HOME"
    [ -d "$ANDROID_AVD_HOME/$name.avd" ] ||
        "$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" create avd --name "$name" --package "$image" --device pixel_9 </dev/null
    log=$ANDROID_AVD_HOME/$name.log
    # swiftshader_indirect, the usual choice without a graphics card, crashes now and then in its own
    # generated code. This one has not
    setsid nohup "$ANDROID_HOME/emulator/emulator" -avd "$name" -port "$port" -gpu swangle_indirect \
        -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics >"$log" 2>&1 </dev/null &
    emulator=$! told=
    for second in $(seq 300); do
        # The first start asks much of four cores, and Android's own interface may stop answering during it.
        # The dialog that says so would then lie over the app, also over Android's questions, until somebody
        # presses it. So this comes as soon as there are settings, long before the start is over
        if [ -z "$told" ] && adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1; then told=1; fi
        if booted; then
            # Nothing moves while a test looks
            for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
                adb shell settings put global "$scale" 0
            done
            echo "$device is up after $second s"
            exit 0
        fi
        kill -0 "$emulator" 2>/dev/null || break
        sleep 1
    done
    echo "$device did not start" >&2
    tail -20 "$log" >&2
    exit 1
    ;;
stop)
    adb emu kill
    ;;
look)
    mkdir -p "$to"
    adb exec-out screencap -p >"$to/screen.png"
    adb logcat -d >"$to/log.txt"
    ;;
*)
    sed -n '4,14s/^# \{0,1\}//p' "$0"
    exit 2
    ;;
esac
