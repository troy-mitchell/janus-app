#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-only
#
# The parts of the Android SDK that this project needs, put into ANDROID_HOME.
#
#   tools/sdk.sh build       to build and check
#   tools/sdk.sh emulator    also for the tests on a device
#   tools/sdk.sh device      only for those, with packages that are built already
#   tools/sdk.sh tools       only to sign and read packages (tools/release)
#   tools/sdk.sh image       only say which system image the emulator runs
#   tools/sdk.sh version     only say which version the build tools have
#   tools/sdk.sh programs    only say where sdkmanager and avdmanager are
#
# It fetches Google's installer, this version of it whatever else the SDK has, and accepts the licences in your name:
# https://developer.android.com/studio/terms
set -euo pipefail

# As compileSdk in build.gradle.kts, and what the Android plugin asks for
version=36.0.0
building=('platforms;android-37.2' "build-tools;$version" platform-tools)
image='system-images;android-36;google_apis;x86_64'
# The last one that does the work itself. Later ones fetch another program for it, which nobody has pinned and
# which reports to Google how it is used. An SDK that is there already may have any other: GitHub's machines
# have 12.0, which does not know the phone that the emulator is. So this one has a place of its own beside it
installer_version=20.0
installer=commandlinetools-linux-14742923_latest.zip
installer_sha256=04453066b540409d975c676d781da1477479dde3761310f1a7eb92a1dfb15af7

case ${1:-} in
build) packages=("${building[@]}") ;;
emulator) packages=("${building[@]}" emulator "$image") ;;
device) packages=("build-tools;$version" platform-tools emulator "$image") ;;
tools) packages=("build-tools;$version") ;;
image)
    echo "$image"
    exit 0
    ;;
version)
    echo "$version"
    exit 0
    ;;
programs)
    echo "${ANDROID_HOME:?says where the SDK is}/cmdline-tools/$installer_version/bin"
    exit 0
    ;;
*)
    sed -n '4,16s/^# \{0,1\}//p' "$0"
    exit 2
    ;;
esac

tools=${ANDROID_HOME:?says where the SDK is, or shall be}/cmdline-tools
sdkmanager=$tools/$installer_version/bin/sdkmanager
if [ ! -x "$sdkmanager" ]; then
    mkdir -p "$tools"
    fresh=$(mktemp -d "$tools/new.XXXXXX")
    trap 'rm -rf "$fresh"' EXIT
    curl --fail --silent --show-error --location --retry 3 --output "$fresh/installer.zip" \
        "https://dl.google.com/android/repository/$installer"
    echo "$installer_sha256  $fresh/installer.zip" | sha256sum --check --quiet
    unzip -q "$fresh/installer.zip" -d "$fresh"
    mv "$fresh/cmdline-tools" "$tools/$installer_version"
fi

# yes ends with an error when nobody reads it any more
{ yes || true; } | "$sdkmanager" --sdk_root="$ANDROID_HOME" --licenses >/dev/null
# The progress bar is thousands of lines in a log
"$sdkmanager" --sdk_root="$ANDROID_HOME" --install "${packages[@]}" |
    tr '\r' '\n' | { grep -v -e '%' -e '^ *$' || true; }
