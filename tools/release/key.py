#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: key.py FILE
#
# Makes a throw-away key to rehearse with and writes it to FILE, which only you can read, in the
# lines NAME=value that sign.py --key takes. Never publish what it has signed: nobody could update it.
# docs/release.md says how to make the key that counts.

import base64
import os
import pathlib
import secrets
import sys
import tempfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import release
from release import Stop

# How the key comes to sign.py, in the environment or in a file. The names are those of the secrets on GitHub
KEYSTORE = 'JANUS_ANDROID_KEYSTORE_BASE64'
PASSWORD = 'JANUS_ANDROID_KEYSTORE_PASSWORD'
ALIAS = 'JANUS_ANDROID_KEY_ALIAS'
KEY_PASSWORD = 'JANUS_ANDROID_KEY_PASSWORD'
SECRETS = (KEYSTORE, PASSWORD, ALIAS, KEY_PASSWORD)
# The SHA-256 of its certificate, which is in every package signed with it and is no secret
CERTIFICATE = 'JANUS_ANDROID_CERT_SHA256'


def private(path, content):
    """Write a file that nobody else could read at any moment."""
    with os.fdopen(os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), 'wb') as file:
        file.write(content)


def keytool(*arguments, password):
    return release.run('keytool', '-J-Duser.language=en', *arguments, '-storepass:env', PASSWORD, env={PASSWORD: password})


def certificate(keystore, alias, password):
    """The SHA-256 of a key's certificate."""
    listed = keytool('-list', '-v', '-keystore', keystore, '-alias', alias, password=password)
    found = [line.split(':', 1)[1] for line in listed.splitlines() if line.strip().startswith('SHA256:')]
    if not found:
        raise Stop(f'{keystore} has no certificate of {alias}')
    return release.fingerprint(found[0])


def debug_certificate():
    return certificate(release.ROOT / 'app' / 'debug.keystore', 'androiddebugkey', 'android')


def throw_away():
    """A new key, by the names above."""
    password = secrets.token_urlsafe(24)
    with tempfile.TemporaryDirectory(prefix='janus-key-') as home:
        keystore = pathlib.Path(home) / 'key.p12'
        # A PKCS #12 file has one password, for itself and for the key
        keytool('-genkeypair', '-keystore', keystore, '-storetype', 'PKCS12', '-alias', 'rehearsal', '-keyalg', 'RSA',
                '-keysize', '2048', '-validity', '2', '-dname', 'CN=Janus rehearsal', password=password)
        return {
            KEYSTORE: base64.b64encode(keystore.read_bytes()).decode(),
            PASSWORD: password,
            ALIAS: 'rehearsal',
            KEY_PASSWORD: password,
            CERTIFICATE: certificate(keystore, 'rehearsal', password),
        }


def read(path):
    """The key in a file, which has to be the owner's alone."""
    try:
        if os.name == 'posix' and os.stat(path).st_mode & 0o077:
            raise Stop(f'{path} has passwords in it and others may read it: chmod 600')
        lines = pathlib.Path(path).read_text(encoding='utf-8').splitlines()
    except OSError as error:
        raise Stop(f'{path}: {error.strerror}') from None
    return dict(line.split('=', 1) for line in lines if '=' in line and not line.startswith('#'))


def work():
    if len(sys.argv) != 2:
        raise Stop('usage: key.py FILE')
    made = throw_away()
    try:
        private(sys.argv[1], ''.join(f'{name}={value}\n' for name, value in made.items()).encode())
    except FileExistsError:
        raise Stop(f'{sys.argv[1]} is there already') from None
    print(f'a throw-away key, whose certificate has the SHA-256 {made[CERTIFICATE]}')


if __name__ == '__main__':
    release.main(work)
