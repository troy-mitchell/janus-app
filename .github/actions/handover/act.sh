#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# action.yml's part under act: PUT or GET, FILES and MISSING are its inputs. As the actions for
# artifacts do, a directory is put as what is in it, and files as they lie below the directory they
# have in common. What is put belongs to whoever ran act, not to the container's root: the next run
# removes it.

set -euo pipefail
shopt -s globstar nullglob dotglob

: "${JANUS_HANDOVER:?act needs --env JANUS_HANDOVER=DIR, a directory of the container outside it}"

if [[ -n $GET ]]; then
    found=("$JANUS_HANDOVER"/$GET/)
    ((${#found[@]} > 0)) || { echo "nothing of the name $GET was put"; exit 1; }
    mkdir -p "$FILES"
    for d in "${found[@]}"; do
        cp -r "$d". "$FILES"
    done
    exit
fi

to=$JANUS_HANDOVER/$PUT
trap '[[ ! -e $to ]] || chown -R --reference="$JANUS_HANDOVER" "$to"' EXIT
if [[ $FILES != *$'\n'* && -d $FILES ]]; then
    mkdir -p "$to"
    cp -r "$FILES"/. "$to"
    exit
fi
files=()
while read -r pattern; do
    # One that names no file is as if it were not there
    for found in $pattern; do [[ ! -e $found ]] || files+=("$found"); done
done <<<"$FILES"
if ((${#files[@]} == 0)); then
    echo "no files for $PUT"
    [[ $MISSING != error ]]
    exit
fi
mkdir -p "$to"
cp -r --parents "${files[@]}" "$to"
