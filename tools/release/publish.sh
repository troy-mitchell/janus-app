#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: publish.sh [--list] --sums SHA256 TAG [DIRECTORY]
#
# Gives out the files that were tried: those of DIRECTORY/dist with the text of DIRECTORY/notes.md, out/release
# by default, as the GitHub release of TAG. SHA256 is the sum of the SHA256SUMS they had then. The release is a
# draft, which only the repository's own people see, until every file is up and has the sum it had here. Then it
# becomes public. Run again after a failure it starts over with a new draft. One that is public already is left
# as it is, and that is an error: what was given out does not change.
#
# --list only says what would go out. Otherwise it needs gh, with $GH_TOKEN for this repository.

set -euo pipefail

usage() {
    sed -n 's/^# Usage: /usage: /p' "$0" >&2
    exit 2
}

list=
[[ ${1:-} != --list ]] || { list=1; shift; }
[[ ${1:-} == --sums && -n ${2:-} && -n ${3:-} ]] || usage
sums=$2 tag=$3 from=${4:-out/release}

cd "$from/dist"
[[ $(sha256sum < SHA256SUMS) == "$sums  -" ]] || {
    echo "publish.sh: these are not the files that were tried: SHA256SUMS is another one" >&2
    exit 1
}
sha256sum --check --quiet --strict SHA256SUMS
# Nothing beside them either
diff <(cut -c67- SHA256SUMS | sort) <(printf '%s\n' * | grep -vx SHA256SUMS | sort) || {
    echo "publish.sh: the files are not those that SHA256SUMS names" >&2
    exit 1
}
if [[ -n $list ]]; then
    echo "The release $tag would have these files:"
    for file in *; do printf '%12d  %s\n' "$(stat -c %s "$file")" "$file"; done
    printf '\nand this text:\n\n'
    cat ../notes.md
    exit
fi

draft=$(gh release view "$tag" --json isDraft --jq .isDraft 2>/dev/null || echo none)
case $draft in
none) ;;
true) gh release delete "$tag" --yes ;;
*)
    echo "publish.sh: $tag is public already" >&2
    exit 1
    ;;
esac
gh release create "$tag" --draft --verify-tag --title "Janus ${tag#v}" --notes-file ../notes.md -- *
# GitHub's own sums of what it holds
held=$(gh release view "$tag" --json assets --jq '.assets[] | .digest + "  " + .name' | sed 's/^sha256://' | sort -k2)
[[ $held == "$(sha256sum -- * | sort -k2)" ]] || {
    echo "publish.sh: what is on GitHub is not what was tried: $tag stays a draft" >&2
    exit 1
}
gh release edit "$tag" --draft=false
gh release view "$tag" --json url --jq .url
