#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: notes.py --version VERSION [--certificate SHA256] [--out DIRECTORY]
#
# Writes what the page of the release says, DIRECTORY/notes.md in Markdown, out/release by default: which
# file to install, how to check it, and what has changed. The changes are the subjects of the commits since
# the last release's tag, by the module they begin with. A subject is a sentence for a reader for this
# reason too: correct it in the notes on GitHub if it is none, the files stay as they are.

import argparse
import pathlib
import re
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import prepare
import release

ELSE = 'Around the app'


def modules(root):
    """The last names of the modules, those that a user sees first."""
    found = re.findall(r'":(?:\w+:)*(\w+)"', (root / 'settings.gradle.kts').read_text(encoding='utf-8'))
    return found[::-1]


def changes(root, version):
    """The commits since the last release: the subjects under each module's name, and that release's tag."""
    last = next((tag for tag in prepare.releases(root) if tag != f'v{version}'), None)
    said = prepare.must(root, 'log', '--no-merges', '--reverse', '--format=%s', f'{last}..HEAD' if last else 'HEAD')
    known = modules(root)
    groups = {name: [] for name in [*known, ELSE]}
    for subject in said.splitlines():
        found = re.fullmatch(r'(\w+)(?:, \w+)*: (.+)', subject)
        group = found[1] if found and found[1] in known else ELSE
        text = found[2] if found else subject
        groups[group].append(text[0].upper() + text[1:])
    return {name: subjects for name, subjects in groups.items() if subjects}, last


def notes(root, dist, version, certificate=None):
    package, debug = (release.package_name(version, debug) for debug in (False, True))
    lines = [
        '## Install', '',
        f'Take `{package}` on a phone with Android 12 or newer and open it. Android asks once whether the '
        'browser or the file manager may install apps. It updates an older release and keeps its data.', '',
        '| File | What it is |', '| --- | --- |',
        f'| `{package}` | Janus |',
        f'| `{debug}` | Janus Debug, for those who work on the app: larger, slower and open to a debugger. '
        'It is an app of its own beside Janus, with its own data |', '',
        '## Check', '',
        f'`sha256sum --check {release.SUMS}` compares the files with these sums:', '',
        '```', (dist / release.SUMS).read_text(encoding='utf-8').rstrip(), '```', '']
    if certificate:
        lines += [f'`{package}` is signed with the certificate whose SHA-256 is below. Android takes an update '
                  'only from the same one.', '', '```', release.fingerprint(certificate), '```', '']
    groups, last = changes(root, version)
    lines += [f'## Since {last}' if last else '## In this first release', '']
    for name, subjects in groups.items():
        lines += [f'### {name[0].upper() + name[1:]}', '', *(f'- {subject}' for subject in subjects), '']
    return '\n'.join(lines)


def work():
    parser = argparse.ArgumentParser()
    parser.add_argument('--version', required=True)
    parser.add_argument('--certificate')
    parser.add_argument('--out', type=pathlib.Path, default=release.OUT)
    options = parser.parse_args()
    text = notes(release.ROOT, options.out / 'dist', options.version, options.certificate)
    (options.out / 'notes.md').write_text(text, encoding='utf-8')
    print(text)


if __name__ == '__main__':
    release.main(work)
