#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: sign.py [--key FILE | --throw-away] [--debug APK] [--out DIRECTORY] [--github FILE] RELEASE.apk
#
# Signs the release after it was built and tested, and nothing else of it changes. RELEASE.apk is
# app-release-unsigned.apk, or a package that is signed already and shall have another key. The result is
# DIRECTORY/dist, out/release/dist by default: janus-v<version>.apk, with --debug that build under its own
# name, and SHA256SUMS of both.
#
# The key is in the environment, under the names of the secrets on GitHub:
#   JANUS_ANDROID_KEYSTORE_BASE64     the key store, in base64
#   JANUS_ANDROID_KEYSTORE_PASSWORD   its password
#   JANUS_ANDROID_KEY_ALIAS           the name of the key in it
#   JANUS_ANDROID_KEY_PASSWORD        the key's password, which in a PKCS #12 file is the same
# or in lines NAME=value of the file of --key, which nobody else may read. --throw-away makes one for a
# rehearsal and forgets it. Neither passwords nor the key are printed or passed as arguments.
#
# --github FILE adds to FILE, a workflow's $GITHUB_OUTPUT: certificate, the SHA-256 of the certificate used,
# and sums, the SHA-256 of SHA256SUMS, by which a later job knows that it has these very files.

import argparse
import base64
import binascii
import os
import pathlib
import shutil
import sys
import tempfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import key
import release
import verify
from release import Stop


def sign(package, to, with_key):
    """The certificate that the copy [to] of a package is signed with."""
    missing = [name for name in key.SECRETS if not with_key.get(name)]
    if missing:
        raise Stop(f'no key to sign with: {", ".join(missing)} not set (docs/release.md)')
    try:
        store = base64.b64decode(''.join(with_key[key.KEYSTORE].split()), validate=True)
    except binascii.Error:
        raise Stop(f'{key.KEYSTORE} is not base64') from None
    # The signature covers the file as it is: what has to begin at a multiple of 4 bytes, or of a page, does so before
    release.tool('zipalign', '-c', '-P', '16', '4', package)
    with tempfile.TemporaryDirectory(prefix='janus-sign-') as home:
        keystore = pathlib.Path(home) / 'keystore'
        key.private(keystore, store)
        signed = pathlib.Path(home) / 'signed.apk'
        release.tool('apksigner', 'sign', '--ks', keystore, '--ks-key-alias', with_key[key.ALIAS],
                     '--ks-pass', f'env:{key.PASSWORD}', '--key-pass', f'env:{key.KEY_PASSWORD}',
                     # The first scheme puts files into the package, and no Android that runs the app needs it. The
                     # fourth makes a file beside it, for a way of installing that a phone does not have
                     '--v1-signing-enabled', 'false', '--v4-signing-enabled', 'false', '--in', package, '--out', signed,
                     env={name: with_key[name] for name in (key.PASSWORD, key.KEY_PASSWORD)})
        signers = verify.signers(signed)
        if len(signers) != 1:
            raise Stop(f'{package.name} has {len(signers)} certificates after signing, not one')
        shutil.copyfile(signed, to)
    return signers.pop()


def make(package, with_key, debug=None, out=release.OUT, say=print):
    """out/dist with the packages signed, and the certificate of the release."""
    version = verify.read(package).version
    # The key signs nothing that could not go out
    wrong = verify.content(package, version)
    if wrong:
        raise Stop('not to be signed:\n  - ' + '\n  - '.join(wrong))
    names = {release.package_name(version): package}
    if debug:
        names[release.package_name(version, debug=True)] = debug
    dist = out / 'dist'
    dist.mkdir(parents=True, exist_ok=True)
    others = {path.name for path in dist.iterdir()} - {release.SUMS, *names}
    if others:
        raise Stop(f'{dist} has files of something else: {", ".join(sorted(others))}')
    name = release.package_name(version)
    certificate = sign(package, dist / name, with_key)
    if debug:
        shutil.copyfile(debug, dist / release.package_name(version, debug=True))
    release.write_sums(dist)
    say(f'{dist / name} is signed with the certificate {certificate}')
    return certificate


def work():
    parser = argparse.ArgumentParser()
    source = parser.add_mutually_exclusive_group()
    source.add_argument('--key')
    source.add_argument('--throw-away', action='store_true')
    parser.add_argument('--debug', type=pathlib.Path)
    parser.add_argument('--out', type=pathlib.Path, default=release.OUT)
    parser.add_argument('--github')
    parser.add_argument('package', type=pathlib.Path)
    options = parser.parse_args()
    with_key = key.throw_away() if options.throw_away else key.read(options.key) if options.key else os.environ
    certificate = make(options.package, with_key, options.debug, options.out)
    if options.github:
        with open(options.github, 'a', encoding='utf-8') as file:
            file.write(f'certificate={certificate}\nsums={release.sha256(options.out / "dist" / release.SUMS)}\n')


if __name__ == '__main__':
    release.main(work)
