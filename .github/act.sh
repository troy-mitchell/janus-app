#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: .github/act.sh [-C TREE] [-w WORK] ci|release [TAG] [act's options]
#
# Runs a workflow on this machine with act (https://nektosact.com) and docker, in containers of Ubuntu 24.04 as
# GitHub's: ci.yml as a push to main does, release.yml as a push of TAG, or without one as started by hand, a
# rehearsal. Nothing is published, whatever the workflow. It needs /dev/kvm for the emulator.
#
# TREE is a clone of the repository, the current directory by default. Make one for a release: it is to have the
# tag, which the repository itself gets only when the release is meant (docs/release.md). A release is signed
# with a key that is made for the run and forgotten, which needs keytool, or with that of the file KEY in the
# environment (tools/release/key.py). WORK, build/act in TREE by default, keeps what is fetched from one run to the
# next, some 1 GB, and what the jobs hand over, in WORK/handover, one run's at a time.
#
# In the environment, to fetch less: SDK, an Android SDK to use in place of a new one for each job, which gets
# what it lacks; LIBRARIES, a copy of modules-2 of Gradle's cache without the *.lock files, in a directory. CPUS,
# 4 by default as GitHub's machines have, is for each job.

set -euo pipefail

tree=$PWD work=
while getopts C:w: option; do
    case $option in
    C) tree=$(cd "$OPTARG" && pwd) ;;
    w) work=$OPTARG ;;
    *) exit 2 ;;
    esac
done
shift $((OPTIND - 1))
workflow=${1:?usage: act.sh [-C TREE] [-w WORK] ci|release [TAG] [act options]}
shift
tag=
if [[ $workflow == release && ${1:-} == v* ]]; then
    tag=$1
    shift
fi
work=${work:-$tree/build/act}
mkdir -p "$work"
work=$(cd "$work" && pwd)
rm -rf "$work/handover"
mkdir -p "$work/handover"

event=push secrets=()
case $workflow,$tag in
ci,) ref=refs/heads/main ;;
release,?*)
    ref=refs/tags/$tag
    if [[ -z ${KEY:-} ]]; then
        KEY=$work/key
        rm -f "$KEY"
        trap 'rm -f "$KEY"' EXIT
        python3 -I "$(dirname "$0")/../tools/release/key.py" "$KEY"
    fi
    # The certificate is the last line of the file and no secret: act takes it as GitHub does, as a variable
    secrets=(--secret-file "$KEY" --var "$(grep '^JANUS_ANDROID_CERT_SHA256=' "$KEY")")
    ;;
release,)
    event=workflow_dispatch
    ref=refs/heads/$(git -C "$tree" rev-parse --abbrev-ref HEAD)
    ;;
*)
    echo "act.sh: $workflow is ci or release" >&2
    exit 2
    ;;
esac
printf '{"ref": "%s", "after": "%s", "repository": {"default_branch": "main"}}\n' \
    "$ref" "$(git -C "$tree" rev-parse HEAD)" > "$work/event.json"

container="--device /dev/kvm --cpus ${CPUS:-4} -v $work/handover:/handover:z"
given=()
if [[ -n ${SDK:-} ]]; then
    container+=" -v $SDK:/android-sdk:z"
    given+=(--env ANDROID_HOME=/android-sdk)
fi
if [[ -n ${LIBRARIES:-} ]]; then
    container+=" -v $LIBRARIES:/libraries:ro,z"
    given+=(--env GRADLE_RO_DEP_CACHE=/libraries)
fi

# A network of its own: in that of the machine an emulator's adb and radio would meet those that run there
# already. No way to the machine's docker, and no image pulled in passing. An action is fetched once, as the hash
# it is pinned to is of one content
act "$event" -C "$tree" -W ".github/workflows/$workflow.yml" -e "$work/event.json" \
    -P ubuntu-24.04=ghcr.io/catthehacker/ubuntu:act-24.04 --pull=false --rm \
    --network bridge --container-daemon-socket - --container-options "$container" \
    --env JANUS_HANDOVER=/handover "${given[@]}" "${secrets[@]}" \
    --use-new-action-cache --action-offline-mode --action-cache-path "$work/actions" \
    --cache-server-path "$work/cache" "$@"
