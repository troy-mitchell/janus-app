#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: tools/spec.py check          spec/ is as it was copied
#        tools/spec.py pull JANUSOS   copy the protocol's specification from a JanusOS tree
#
# spec/ is a copy: the specification, the schemas and the conformance vectors of the Janus Companion
# Protocol belong to JanusOS. spec/SHA256SUMS has the checksum of each file and the commit they
# came from, so that an edit here, or half a copy, fails the build. Only spec/AGENTS.md is ours.

import hashlib
import pathlib
import shutil
import subprocess
import sys

SPEC = pathlib.Path(__file__).resolve().parent.parent / 'spec'
SUMS = SPEC / 'SHA256SUMS'
# Written here, not copied
OURS = {SUMS, SPEC / 'AGENTS.md'}
PARTS = {
    'docs/architecture/companion-protocol.md': 'protocol.md',
    'companion/proto': 'proto',
    'companion/vectors': 'vectors',
}
# What only the firmware builds its schemas with
NOT_OURS = shutil.ignore_patterns('*.options', 'CMakeLists.txt')


def sums():
    files = sorted(p for p in SPEC.rglob('*') if p.is_file() and p not in OURS)
    return [f'{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.relative_to(SPEC).as_posix()}'
            for p in files]


def check():
    lines = SUMS.read_text(encoding='utf-8').splitlines() if SUMS.exists() else []
    want = [x for x in lines if not x.startswith('#')]
    have = sums()
    for line in sorted(set(want) ^ set(have)):
        print(f'spec/{line[66:]}: not as copied. Change it in JanusOS, then tools/spec.py pull')
    return 0 if want == have else 1


def pull(tree):
    commit = subprocess.run(['git', '-C', tree, 'rev-parse', 'HEAD'], check=True,
                            capture_output=True, text=True).stdout.strip()
    dirty = subprocess.run(['git', '-C', tree, 'status', '--porcelain', '--', *PARTS], check=True,
                           capture_output=True, text=True).stdout.strip()
    if dirty:
        print('the specification in that tree has changes that are not committed')
        return 1
    for source, name in PARTS.items():
        source, target = pathlib.Path(tree) / source, SPEC / name
        if target.is_dir():
            shutil.rmtree(target)
        if source.is_dir():
            shutil.copytree(source, target, ignore=NOT_OURS)
        else:
            SPEC.mkdir(exist_ok=True)
            shutil.copyfile(source, target)
    SUMS.write_text('\n'.join([f'# JanusOS {commit}', *sums()]) + '\n', encoding='utf-8')
    return 0


if __name__ == '__main__':
    if sys.argv[1:] == ['check']:
        sys.exit(check())
    if len(sys.argv) == 3 and sys.argv[1] == 'pull':
        sys.exit(pull(sys.argv[2]))
    sys.exit('usage: tools/spec.py check | pull JANUSOS')
