#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-only
#
# The tests of app/src/androidTest on a device, with packages that are built already: what
# `./gradlew :app:connectedDebugAndroidTest` does, without another build.
#
#   tools/device-tests.sh app-debug.apk app-debug-androidTest.apk
#
# The app is installed afresh, as QuestionsTest needs it, and removed at the end. adb finds the device, by
# ANDROID_SERIAL if there is more than one.
set -euo pipefail

app=io.github.troymitchell.janus.debug
if [ $# != 2 ]; then
    sed -n '4,10s/^# \{0,1\}//p' "$0"
    exit 2
fi

remove() {
    for package in "$app" "$app.test"; do adb uninstall "$package" >/dev/null 2>&1 || true; done
}
remove
trap remove EXIT
for package in "$@"; do adb install -t "$package"; done
# It ends with 0 also when a test has failed
said=$(adb shell am instrument -w "$app.test/androidx.test.runner.AndroidJUnitRunner" | tee /dev/stderr)
grep -q '^OK (' <<<"$said"
