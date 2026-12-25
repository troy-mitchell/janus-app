#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: verify.py --version VERSION [--certificate SHA256] [--sums SHA256] [DIRECTORY]
#
# Whether the packages in DIRECTORY, out/release/dist by default, may go out as VERSION. They are read
# with the SDK's own tools, and all that is wrong is said at once. It stops, exit status 1, unless
#   - there are the release, the debug build and SHA256SUMS, and nothing else;
#   - SHA256SUMS has the sum of both, and is itself the file of --sums, if that is given;
#   - the release is signed, by the certificate registered and by no other;
#   - the debug build is signed with app/debug.keystore, and the release is not;
#   - each has the id, name, version and number it should have, and only the debug build lets a debugger in;
#   - each asks for the permissions of app/permissions.txt, no more and no less, and never for the network.
#
# The certificate registered is --certificate, or $JANUS_ANDROID_CERT_SHA256. It is public.

import argparse
import dataclasses
import os
import pathlib
import re
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import key
import release
from release import Stop

# Not even with an entry in app/permissions.txt: the app's promise is that nothing leaves the phone
NEVER = {'android.permission.INTERNET'}


@dataclasses.dataclass
class Package:
    """What a package says of itself, read with aapt2."""
    app: str
    code: int
    version: str
    label: str
    permissions: set
    debuggable: bool
    test_only: bool


def read(path):
    said = release.tool('aapt2', 'dump', 'badging', path)
    head = re.search(r"^package: name='([^']*)' versionCode='(\d*)' versionName='([^']*)'", said, re.M)
    if not head:
        raise Stop(f'{path.name} is no package of an app')
    label = re.search(r"^application: label='([^']*)'", said, re.M)
    return Package(
        head[1], int(head[2] or 0), head[3], label[1] if label else '',
        set(re.findall(r"^uses-permission(?:-sdk-23)?: name='([^']*)'", said, re.M)),
        re.search(r'^application-debuggable', said, re.M) is not None,
        re.search(r"^testOnly='-1'", said, re.M) is not None)


def permitted(app, path=release.ROOT / 'app' / 'permissions.txt'):
    lines = path.read_text(encoding='utf-8').splitlines()
    return {line.replace('${applicationId}', app) for line in lines if line and not line.startswith('#')}


def content(path, version, debug=False):
    """What is wrong with a package, whoever has signed it."""
    package = read(path)
    app = release.DEBUG_APP if debug else release.APP
    wrong = [f'{what} is {has}, not {wants}' for what, has, wants in (
        ('the id', package.app, app),
        ('the version', package.version, version),
        ('the versionCode', package.code, release.code(version)),
        ('the name', package.label, 'Janus Debug' if debug else 'Janus'),
    ) if has != wants]
    if package.debuggable != debug:
        wrong.append('it lets no debugger in' if debug else 'it is debuggable: anybody with the phone could read its data')
    if package.test_only:
        wrong.append('it is for tests only, and a phone would not install it')
    # The id may be wrong as well, and then one of the permissions has it in its name
    listed = permitted(package.app)
    wrong += [f'it asks for the network: {name}' for name in sorted(package.permissions & NEVER)]
    wrong += [f'it asks for {name}, which app/permissions.txt does not have'
              for name in sorted(package.permissions - listed - NEVER)]
    wrong += [f'it does not ask for {name}' for name in sorted(listed - package.permissions - NEVER)]
    return [f'{path.name}: {what}' for what in wrong]


def signers(path):
    """The certificates a package is signed with, or Stop without a good signature."""
    said = release.tool('apksigner', 'verify', '--print-certs', path)
    return set(re.findall(r'certificate SHA-256 digest: ([0-9a-f]{64})', said))


def signature(path, wants, whose):
    try:
        has = signers(path)
    except Stop as stop:
        return [f'{path.name} has no good signature: {str(stop).splitlines()[0]}']
    if has != {wants}:
        return [f'{path.name} is signed with {", ".join(sorted(has)) or "nothing"}, and {whose} is {wants}']
    return []


def sums(dist, wants=None):
    """What is wrong with the files as such."""
    path = dist / release.SUMS
    if not path.exists():
        return [f'there is no {release.SUMS}']
    wrong = []
    if wants and release.sha256(path) != wants:
        wrong.append(f'{release.SUMS} is not the one that was made: another job of this run had {wants}')
    listed = {name: total for total, name in re.findall(r'^([0-9a-f]{64})  (.+)$', path.read_text(encoding='utf-8'), re.M)}
    there = {file.name for file in dist.iterdir()} - {release.SUMS}
    wrong += [f'{name} is in {release.SUMS} and not there' for name in sorted(listed.keys() - there)]
    wrong += [f'{name} is there and not in {release.SUMS}' for name in sorted(there - listed.keys())]
    wrong += [f'{name} is not the file {release.SUMS} has the sum of' for name in sorted(there & listed.keys())
              if release.sha256(dist / name) != listed[name]]
    return wrong


def verify(dist, version, certificate, made=None, say=print):
    """Stop with every reason why these files may not go out."""
    if not certificate:
        raise Stop(f'no certificate is registered: {key.CERTIFICATE} is empty (docs/release.md)')
    registered, public = release.fingerprint(certificate), key.debug_certificate()
    if registered == public:
        raise Stop('the certificate registered is the one of app/debug.keystore, with which anybody can sign')
    wrong = sums(dist, made)
    names = {release.package_name(version, debug): debug for debug in (False, True)}
    there = {path.name for path in dist.glob('*.apk')}
    wrong += [f'{name} is missing' for name in sorted(names.keys() - there)]
    wrong += [f'{name} does not belong to {version}' for name in sorted(there - names.keys())]
    for name in sorted(names.keys() & there):
        path, debug = dist / name, names[name]
        wrong += signature(path, public if debug else registered,
                           'the certificate of app/debug.keystore' if debug else 'the certificate registered')
        try:
            wrong += content(path, version, debug)
        except Stop as stop:
            wrong.append(str(stop))
    if wrong:
        raise Stop('not to be given out:\n  - ' + '\n  - '.join(wrong))
    say(f'{", ".join(sorted(names))}: version {version}, versionCode {release.code(version)}, signed with {registered}')


def work():
    parser = argparse.ArgumentParser()
    parser.add_argument('--version', required=True)
    parser.add_argument('--certificate', default=os.environ.get(key.CERTIFICATE))
    parser.add_argument('--sums')
    parser.add_argument('dist', nargs='?', type=pathlib.Path, default=release.OUT / 'dist')
    options = parser.parse_args()
    verify(options.dist, options.version, options.certificate, options.sums)


if __name__ == '__main__':
    release.main(work)
