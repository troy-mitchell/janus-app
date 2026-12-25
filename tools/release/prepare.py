#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: prepare.py [--tag TAG] [--main REF] [--github FILE]
#
# Whether this tree can be released, looked at before anything is built. It changes nothing.
#
# With --tag, the release of that tag. It stops, exit status 1, unless
#   - the tag is v and three numbers, the ones that gradle.properties has for the next release;
#   - the tag is on the commit checked out, and no file differs from that;
#   - the number is higher than that of every other release's tag;
#   - the commit is on REF, origin/main by default.
# Without it, a rehearsal of the next release. The same is looked at as far as it is there, and a commit
# that is not on REF is only said, so that a branch can be rehearsed.
#
# --github FILE adds to FILE, a workflow's $GITHUB_OUTPUT: version, and release, true or false.

import argparse
import pathlib
import subprocess
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import release
from release import Stop


def git(root, *arguments):
    done = subprocess.run(['git', '-C', str(root), *arguments], capture_output=True, text=True, check=False)
    return done.returncode, done.stdout.strip(), done.stderr.strip()


def must(root, *arguments):
    status, said, wrong = git(root, *arguments)
    if status:
        raise Stop(f'git {" ".join(arguments)}: {wrong or status}')
    return said


def releases(root):
    """The tags of all releases, the last one first."""
    found = {tag: release.parts(tag[1:]) for tag in must(root, 'tag', '--list', 'v*').split()}
    return sorted((tag for tag in found if found[tag]), key=found.get, reverse=True)


def prepare(root, tag=None, main='origin/main', say=print):
    """The version of the release, or Stop with every reason against it."""
    number = release.next_number(root)
    head = must(root, 'rev-parse', 'HEAD')
    wrong = []
    if tag is not None:
        if not tag.startswith('v') or not release.parts(tag[1:]):
            raise Stop(f'the tag {tag} is not of the form v0.0.1')
        if tag[1:] != number:
            wrong.append(f'the tag is {tag}, and janus.version.next in gradle.properties {number}')
        status, at, _ = git(root, 'rev-parse', '--verify', '--quiet', f'refs/tags/{tag}^{{commit}}')
        if status:
            wrong.append(f'there is no tag {tag} here')
        elif at != head:
            wrong.append(f'the tag {tag} is on {at[:7]}, and {head[:7]} is checked out')
        number = tag[1:]
    changed = must(root, 'status', '--porcelain')
    if changed:
        wrong.append('the tree differs from its commit:\n    ' + changed.replace('\n', '\n    '))
    last = next((other for other in releases(root) if other != tag), None)
    if last and release.parts(last[1:]) >= release.parts(number):
        wrong.append(f'{number} is not higher than the last release, {last}')
    status, _, why = git(root, 'merge-base', '--is-ancestor', head, main)
    if status:
        absent = f'the commit {head[:7]} is not on {main}{": " + why if why else ""}'
        if tag is not None:
            wrong.append(absent)
        else:
            say(f'note: {absent}, and a release has to be')
    if wrong:
        raise Stop('no release of this tree:\n  - ' + '\n  - '.join(wrong))
    say(f'{"release " + tag if tag else "rehearsal"}: version {number}, versionCode {release.code(number)}, '
        f'commit {head[:7]}, the last release {last or "none"}')
    return number


def work():
    parser = argparse.ArgumentParser()
    parser.add_argument('--tag')
    parser.add_argument('--main', default='origin/main')
    parser.add_argument('--github')
    options = parser.parse_args()
    version = prepare(release.ROOT, options.tag, options.main)
    if options.github:
        with open(options.github, 'a', encoding='utf-8') as file:
            file.write(f'version={version}\nrelease={"true" if options.tag else "false"}\n')


if __name__ == '__main__':
    release.main(work)
