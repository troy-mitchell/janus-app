# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# What the scripts of this directory share: the two packages, their names and numbers, and what the
# tools of the Android SDK say of a package. Python's own library only.

import hashlib
import os
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
# Where the scripts leave what they make, unless told otherwise. dist/ in it is what is given out
OUT = ROOT / 'out' / 'release'

APP = 'io.github.troymitchell.janus'
DEBUG_APP = APP + '.debug'
SUMS = 'SHA256SUMS'
NUMBER = re.compile(r'(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})')


class Stop(Exception):
    """What a release stops at, said as it is printed."""


def parts(number):
    """0.0.1 as three numbers, or None if it is no version of a release."""
    found = NUMBER.fullmatch(number)
    three = tuple(map(int, found.groups())) if found else None
    return three if three and three[0] < 200 and any(three) else None


def code(version):
    """The versionCode of a package, as app/build.gradle.kts makes it: a release ends in 9, and a
    development build of the same number, 0.0.1-<commit>, in 0."""
    number, dash, _ = version.partition('-')
    three = parts(number)
    if not three:
        raise Stop(f'{version} is not a version such as 0.0.1')
    major, minor, patch = three
    return ((major * 1000 + minor) * 1000 + patch) * 10 + (0 if dash else 9)


def next_number(root=ROOT):
    """The number of the next release. It is written in gradle.properties and nowhere else."""
    text = (root / 'gradle.properties').read_text(encoding='utf-8')
    found = re.search(r'^janus\.version\.next=(.*)$', text, re.M)
    if not found or not parts(found[1]):
        raise Stop('gradle.properties has no janus.version.next such as 0.0.1')
    return found[1]


def package_name(version, debug=False):
    return f'janus-v{version}{"-debug" if debug else ""}.apk'


def sha256(path):
    with open(path, 'rb') as file:
        return hashlib.file_digest(file, 'sha256').hexdigest()


def write_sums(dist):
    names = sorted(path.name for path in dist.iterdir() if path.name != SUMS)
    text = ''.join(f'{sha256(dist / name)}  {name}\n' for name in names)
    (dist / SUMS).write_text(text, encoding='utf-8')


def fingerprint(text):
    """The SHA-256 of a certificate as the tools print it or as somebody has copied it."""
    plain = re.sub(r'[:\s]', '', text or '').lower()
    if not re.fullmatch('[0-9a-f]{64}', plain):
        raise Stop('the SHA-256 of a certificate has 64 hexadecimal digits')
    return plain


def sdk():
    """Where the Android SDK is: as Gradle finds it."""
    if os.environ.get('ANDROID_HOME'):
        return pathlib.Path(os.environ['ANDROID_HOME'])
    local = ROOT / 'local.properties'
    found = re.search(r'^sdk\.dir=(.*)$', local.read_text(encoding='utf-8'), re.M) if local.exists() else None
    if not found:
        raise Stop('ANDROID_HOME does not say where the Android SDK is')
    return pathlib.Path(found[1])


def run(*command, env=None):
    """What a command prints, or Stop with what it complains of. Its arguments can be seen by every
    user of the machine and in a log, so no secret may be among them."""
    done = subprocess.run([str(part) for part in command], capture_output=True, text=True, check=False,
                          env={**os.environ, **env} if env else None, stdin=subprocess.DEVNULL)
    if done.returncode:
        raise Stop(f'{pathlib.Path(command[0]).name}: {(done.stderr + done.stdout).strip()}')
    return done.stdout


def tool(name, *arguments, env=None):
    """One of the SDK's build tools, of the version that tools/sdk.sh fetches."""
    version = run(ROOT / 'tools' / 'sdk.sh', 'version').strip()
    path = sdk() / 'build-tools' / version / name
    if not path.exists():
        raise Stop(f'no {path}: tools/sdk.sh tools fetches it')
    return run(path, *arguments, env=env)


def main(work):
    """The end of a script: 0, or 1 with what it stopped at on standard error."""
    try:
        work()
    except Stop as stop:
        print(f'{pathlib.Path(sys.argv[0]).name}: {stop}', file=sys.stderr)
        sys.exit(1)
