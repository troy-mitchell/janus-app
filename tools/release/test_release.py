#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: python3 -I tools/release/test_release.py
#
# The release scripts' own tests, a part of `./gradlew check`. prepare.py and notes.py are tried on small
# repositories with tags of their own; sign.py and verify.py on packages of a manifest and nothing else, made
# and signed here with the SDK's real tools: once as they are to be, then spoilt in each way that verify.py is
# there to stop at; publish.sh on a gh played by a script. trial.py needs an emulator and is not tested here.

import os
import pathlib
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile
from unittest import mock

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
# The scripts are read, not written beside: a check leaves the tree as it is
sys.dont_write_bytecode = True

import key
import notes
import prepare
import release
import sign
import verify
from release import Stop

HERE = pathlib.Path(__file__).resolve().parent
GIT = {**os.environ, 'GIT_CONFIG_GLOBAL': os.devnull, 'GIT_CONFIG_SYSTEM': os.devnull, 'GIT_AUTHOR_NAME': 'A',
       'GIT_AUTHOR_EMAIL': 'a@example.org', 'GIT_COMMITTER_NAME': 'A', 'GIT_COMMITTER_EMAIL': 'a@example.org'}
MANIFEST = '''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="%(app)s"
    android:versionCode="%(code)s" android:versionName="%(version)s">
    <uses-sdk android:minSdkVersion="31" android:targetSdkVersion="36" />
    %(permissions)s
    <application android:label="%(label)s" android:hasCode="false" %(more)s />
</manifest>'''


class Case(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix='janus-release-')
        self.addCleanup(temporary.cleanup)
        self.top = pathlib.Path(temporary.name)
        self.said = []

    def say(self, text):
        self.said.append(text)

    def stops(self, pattern, work, *arguments, **named):
        with self.assertRaises(Stop) as stopped:
            work(*arguments, **named)
        self.assertRegex(str(stopped.exception), pattern)
        return str(stopped.exception)


class Version(Case):
    def test_code(self):
        self.assertEqual(release.code('0.0.1'), 19)
        self.assertEqual(release.code('1.2.3'), 10020039)
        self.assertEqual(release.code('0.0.1-1a2b3c4-dirty'), 10)
        # As much as Android takes
        self.assertLess(release.code('199.999.999'), 2_100_000_000)

    def test_a_release_updates_every_build_before_it(self):
        order = ['0.0.1-dev', '0.0.1', '0.0.2-1a2b3c4', '0.0.2', '0.1.0-dev', '0.1.0', '1.0.0-dev', '1.0.0']
        codes = list(map(release.code, order))
        self.assertEqual(codes, sorted(set(codes)))

    def test_form(self):
        for wrong in ('', '1.0', 'v0.0.1', '0.0.0', '0.0.01', '200.0.0', '0.1000.0', '0.0.1000', '1.0.0.0', '1.0.x'):
            with self.subTest(wrong):
                self.assertIsNone(release.parts(wrong))
                self.stops('not a version', release.code, wrong)

    def test_the_next_one_of_this_tree(self):
        self.assertTrue(release.parts(release.next_number()))


class Tree(Case):
    """A repository with one commit on main, and a server that has it."""

    def setUp(self):
        super().setUp()
        self.git('init', '-q', '-b', 'main')
        (self.top / 'settings.gradle.kts').write_text('include(":core:model")\ninclude(":ui:screens")\n')
        self.number('0.0.1')
        self.commit('Start')
        self.served()

    def git(self, *arguments):
        return subprocess.run(['git', '-C', str(self.top), *arguments], env=GIT, check=True, capture_output=True,
                              text=True).stdout.strip()

    def number(self, number):
        (self.top / 'gradle.properties').write_text(f'a=b\njanus.version.next={number}\n')

    def commit(self, subject):
        self.git('add', '-A')
        self.git('commit', '-q', '--allow-empty', '-m', subject)

    def served(self):
        self.git('update-ref', 'refs/remotes/origin/main', 'HEAD')

    def release(self, number):
        self.number(number)
        self.commit(f'release {number}')
        self.git('tag', f'v{number}')


class Prepare(Tree):
    def prepare(self, *arguments):
        return prepare.prepare(self.top, *arguments, say=self.say)

    def test_a_release(self):
        self.git('tag', 'v0.0.1')
        self.assertEqual(self.prepare('v0.0.1'), '0.0.1')
        self.assertRegex(self.said[0], '^release v0.0.1: version 0.0.1, versionCode 19, .* the last release none$')

    def test_a_rehearsal(self):
        self.assertEqual(self.prepare(), '0.0.1')
        self.git('switch', '-q', '-c', 'branch')
        self.commit('more')
        self.assertEqual(self.prepare(), '0.0.1')
        self.assertRegex(self.said[1], 'note: the commit .* is not on origin/main')

    def test_the_form_of_the_tag(self):
        for tag in ('0.0.1', 'v0.1', 'v0.0.1-rc1', 'v0.0.01', 'release'):
            with self.subTest(tag):
                self.stops('not of the form', self.prepare, tag)

    def test_another_number_than_the_tree(self):
        self.git('tag', 'v0.1.0')
        self.stops('the tag is v0.1.0, and janus.version.next in gradle.properties 0.0.1', self.prepare, 'v0.1.0')

    def test_no_tag_or_on_another_commit(self):
        self.stops('there is no tag v0.0.1', self.prepare, 'v0.0.1')
        self.git('tag', 'v0.0.1')
        self.commit('more')
        self.served()
        self.stops('the tag v0.0.1 is on .* is checked out', self.prepare, 'v0.0.1')

    def test_not_higher_than_the_last(self):
        # 0.0.10 is higher than 0.0.9, though not in the order of the letters. Other tags do not count
        for number in ('0.0.9', '0.0.10'):
            self.release(number)
        self.git('tag', 'v9-of-something-else')
        self.release('0.0.2')
        self.served()
        self.stops('0.0.2 is not higher than the last release, v0.0.10', self.prepare, 'v0.0.2')
        self.stops('0.0.2 is not higher than the last release, v0.0.10', self.prepare)
        self.release('0.0.11')
        self.served()
        self.assertEqual(self.prepare('v0.0.11'), '0.0.11')

    def test_after_a_release_the_number_goes_up(self):
        self.git('tag', 'v0.0.1')
        self.commit('more')
        self.stops('0.0.1 is not higher than the last release, v0.0.1', self.prepare)

    def test_not_on_main(self):
        self.commit('mine alone')
        self.git('tag', 'v0.0.1')
        self.stops('is not on origin/main', self.prepare, 'v0.0.1')

    def test_a_changed_tree_and_all_reasons_at_once(self):
        self.commit('mine alone')
        (self.top / 'new').write_text('')
        said = self.stops('there is no tag', self.prepare, 'v0.0.1')
        self.assertIn('?? new', said)
        self.assertIn('is not on origin/main', said)


class Notes(Tree):
    def test_by_module_since_the_last_release(self):
        self.commit('screens: what is old')
        self.release('0.0.1')
        self.commit('screens, model: show the week')
        self.commit('model: count')
        self.commit('tools: look closer')
        self.commit('Write it down')
        self.commit('screens: say why')
        dist = self.top / 'dist'
        dist.mkdir()
        (dist / release.SUMS).write_text('0123  janus-v0.0.2.apk\n')
        text = notes.notes(self.top, dist, '0.0.2', 'AB:' * 31 + 'AB')
        self.assertIn('## Since v0.0.1\n\n### Screens\n\n- Show the week\n- Say why\n\n### Model\n\n- Count\n\n'
                      '### Around the app\n\n- Look closer\n- Write it down\n', text)
        self.assertNotIn('hat is old', text)
        self.assertIn('0123  janus-v0.0.2.apk', text)
        self.assertIn('ab' * 32, text)
        self.assertIn('`janus-v0.0.2-debug.apk`', text)

    def test_the_first_release(self):
        dist = self.top
        (dist / release.SUMS).write_text('')
        self.git('tag', 'v0.0.1')
        self.assertIn('## In this first release\n\n### Around the app\n\n- Start\n', notes.notes(self.top, dist, '0.0.1'))


class Packages(Case):
    """Packages like ours, and a key to sign them with."""

    # What every test begins with is made once: the tools take a second for each package
    ready = None

    @classmethod
    def setUpClass(cls):
        if Packages.ready:
            return
        found = sorted((release.sdk() / 'platforms').glob('android-*/android.jar'))
        if not found:
            raise Stop('no platform: tools/sdk.sh build fetches it')
        Packages.platform = found[-1]
        Packages.key, Packages.other = key.throw_away(), key.throw_away()
        temporary = tempfile.TemporaryDirectory(prefix='janus-release-')
        unittest.addModuleCleanup(temporary.cleanup)
        maker = Packages()
        maker.top, maker.said = pathlib.Path(temporary.name), []
        Packages.plain, Packages.debug = maker.package('plain.apk'), maker.debug_build()
        Packages.ready, _ = maker.signed()

    def package(self, name='package.apk', debug=False, asks=(), drops=(), more='', **changes):
        """A package that is right but for the changes, not signed."""
        app = release.DEBUG_APP if debug else release.APP
        about = {'app': app, 'version': '0.0.1', 'code': 19, 'label': 'Janus Debug' if debug else 'Janus', **changes}
        permissions = (verify.permitted(about['app']) | set(asks)) - set(drops)
        about['permissions'] = ''.join(f'<uses-permission android:name="{one}" />' for one in sorted(permissions))
        about['more'] = more + (' android:debuggable="true"' if debug else '')
        manifest, raw, path = self.top / 'AndroidManifest.xml', self.top / 'raw.apk', self.top / name
        manifest.write_text(MANIFEST % about)
        release.tool('aapt2', 'link', '-I', self.platform, '--manifest', manifest, '-o', raw)
        release.tool('zipalign', '-f', '-P', '16', '4', raw, path)
        return path

    def debug_build(self, **changes):
        """As Gradle makes it: signed with the key that is in the repository."""
        path = self.package('app-debug.apk', debug=True, **changes)
        release.tool('apksigner', 'sign', '--ks', release.ROOT / 'app' / 'debug.keystore', '--ks-pass', 'pass:android',
                     '--v4-signing-enabled', 'false', path)
        return path

    def signed(self, package=None, with_key=None):
        """The directory that goes out, and the certificate in it."""
        if self.ready and not package and not with_key:
            return pathlib.Path(shutil.copytree(self.ready, self.top / 'dist')), self.key[key.CERTIFICATE]
        certificate = sign.make(package or self.plain, with_key or self.key, self.debug, self.top, self.say)
        return self.top / 'dist', certificate

    def verify(self, dist, certificate=None, made=None, version='0.0.1'):
        verify.verify(dist, version, certificate or self.key[key.CERTIFICATE], made, self.say)

    def put(self, dist, package, debug=False):
        """A package that did not come through sign.py, with a sum that fits."""
        shutil.copyfile(package, dist / release.package_name('0.0.1', debug))
        release.write_sums(dist)

    def sign_anyway(self, package):
        """What sign.py would not: anybody can call apksigner."""
        to = self.top / 'anyway.apk'
        sign.sign(package, to, self.key)
        return to


class Sign(Packages):
    def test_signed_and_verified(self):
        dist, certificate = self.signed()
        self.assertEqual(certificate, self.key[key.CERTIFICATE])
        self.assertEqual({path.name for path in dist.iterdir()},
                         {'janus-v0.0.1.apk', 'janus-v0.0.1-debug.apk', 'SHA256SUMS'})
        self.verify(dist, made=release.sha256(dist / release.SUMS))
        # As keytool prints it, which is what the owner copies
        self.verify(dist, ':'.join(certificate[at:at + 2] for at in range(0, 64, 2)).upper())

    def test_nothing_else_of_it_changes(self):
        dist, _ = self.signed()
        with (zipfile.ZipFile(self.plain) as before, zipfile.ZipFile(dist / 'janus-v0.0.1.apk') as after):
            self.assertEqual(before.namelist(), after.namelist())
            for name in before.namelist():
                self.assertEqual(before.read(name), after.read(name))

    def test_signed_again_with_another_key(self):
        dist, _ = self.signed()
        again = self.top / 'again'
        certificate = sign.make(dist / 'janus-v0.0.1.apk', self.other, out=again, say=self.say)
        self.assertEqual(certificate, self.other[key.CERTIFICATE])
        self.assertEqual(verify.signers(again / 'dist' / 'janus-v0.0.1.apk'), {certificate})

    def test_the_key_signs_nothing_that_could_not_go_out(self):
        self.stops('it is debuggable', self.signed, self.package(more='android:debuggable="true"'))
        self.stops('it asks for the network', self.signed, self.package(asks=['android.permission.INTERNET']))
        self.assertFalse((self.top / 'dist').exists())

    def test_no_or_half_a_key(self):
        self.stops('no key to sign with: .*_BASE64, .*_KEYSTORE_PASSWORD, .*_ALIAS, .*_KEY_PASSWORD not set',
                   self.signed, with_key={'PATH': 'x'})
        self.stops('is not base64', self.signed, with_key={**self.key, key.KEYSTORE: '%%%'})
        said = self.stops('apksigner', self.signed, with_key={**self.key, key.PASSWORD: 'not-this-one'})
        self.assertNotIn('not-this-one', said)

    def test_files_of_something_else_in_the_way(self):
        (self.top / 'dist').mkdir()
        (self.top / 'dist' / 'janus-v0.0.0.apk').write_text('')
        self.stops('files of something else: janus-v0.0.0.apk', self.signed, self.plain)

    def test_passwords_are_in_no_command(self):
        real, seen = subprocess.run, []

        def run(command, **about):
            seen.extend(command)
            return real(command, **about)

        with mock.patch.object(subprocess, 'run', run):
            made = key.throw_away()
            self.signed(with_key=made)
        self.assertIn('sign', seen)
        for name in key.SECRETS:
            if name != key.ALIAS:
                self.assertFalse(any(made[name] in part for part in seen), name)
                self.assertFalse(any(made[name] in text for text in self.said), name)

    def test_a_key_in_a_file(self):
        file = self.top / 'key'
        made = subprocess.run([sys.executable, '-I', str(HERE / 'key.py'), str(file)], capture_output=True, text=True,
                              check=True)
        read = key.read(file)
        self.assertEqual(set(read), {*key.SECRETS, key.CERTIFICATE})
        self.assertIn(read[key.CERTIFICATE], made.stdout)
        self.assertNotIn(read[key.PASSWORD], made.stdout + made.stderr)
        self.assertEqual(file.stat().st_mode & 0o777, 0o600)
        self.signed(with_key=read)
        file.chmod(0o640)
        self.stops('others may read it', key.read, file)


class Verify(Packages):
    def test_not_signed(self):
        dist, _ = self.signed()
        self.put(dist, self.plain)
        self.stops(r'janus-v0.0.1.apk has no good signature', self.verify, dist)

    def test_changed_after_it_was_signed(self):
        dist, _ = self.signed()
        package = dist / 'janus-v0.0.1.apk'
        content = bytearray(package.read_bytes())
        content[60] ^= 1
        self.put(dist, self.write(content))
        self.stops('janus-v0.0.1.apk has no good signature', self.verify, dist)

    def write(self, content):
        path = self.top / 'changed'
        path.write_bytes(content)
        return path

    def test_another_key(self):
        dist, certificate = self.signed(with_key=self.other)
        self.stops(f'is signed with {certificate}, and the certificate registered is {self.key[key.CERTIFICATE]}',
                   self.verify, dist)

    def test_none_registered(self):
        dist, _ = self.signed()
        with mock.patch.dict(os.environ, {key.CERTIFICATE: ''}):
            self.stops('no certificate is registered', verify.verify, dist, '0.0.1', '')
        self.stops('64 hexadecimal digits', self.verify, dist, 'AB:CD')

    def test_the_debug_key_on_the_release(self):
        public = key.debug_certificate()
        dist, _ = self.signed()
        release.tool('apksigner', 'sign', '--ks', release.ROOT / 'app' / 'debug.keystore', '--ks-pass', 'pass:android',
                     '--v4-signing-enabled', 'false', dist / 'janus-v0.0.1.apk')
        release.write_sums(dist)
        self.stops(f'is signed with {public}', self.verify, dist)
        self.stops('with which anybody can sign', self.verify, dist, public)

    def test_the_debug_build_signed_with_something_else(self):
        dist, _ = self.signed()
        self.put(dist, self.sign_anyway(self.package(debug=True)), debug=True)
        self.stops('janus-v0.0.1-debug.apk is signed with .* the certificate of app/debug.keystore', self.verify, dist)

    def test_what_is_in_it(self):
        spoilt = {
            'the id is org.example, not io.github.troymitchell.janus': {'app': 'org.example'},
            'the version is 0.0.2, not 0.0.1': {'version': '0.0.2'},
            'the versionCode is 10, not 19': {'code': 10},
            'the name is Janus Debug, not Janus': {'label': 'Janus Debug'},
            'it is debuggable': {'more': 'android:debuggable="true"'},
            'it is for tests only': {'more': 'android:testOnly="true"'},
            'it asks for the network: android.permission.INTERNET': {'asks': ['android.permission.INTERNET']},
            'it asks for android.permission.CAMERA, which app/permissions.txt does not have':
                {'asks': ['android.permission.CAMERA']},
            'it does not ask for android.permission.VIBRATE': {'drops': ['android.permission.VIBRATE']},
        }
        dist, _ = self.signed()
        for reason, changes in spoilt.items():
            with self.subTest(reason):
                self.put(dist, self.sign_anyway(self.package(**changes)))
                said = self.stops(reason, self.verify, dist)
                self.assertEqual(said.count('\n  - '), 1, said)

    def test_the_debug_build(self):
        dist, _ = self.signed()
        self.put(dist, self.debug_build(asks=['android.permission.INTERNET']), debug=True)
        self.stops('janus-v0.0.1-debug.apk: it asks for the network', self.verify, dist)
        self.put(dist, self.debug_build(app=release.APP), debug=True)
        self.stops('janus-v0.0.1-debug.apk: the id is io.github.troymitchell.janus, not', self.verify, dist)

    def test_the_network_not_even_from_the_list(self):
        listed = self.top / 'permissions.txt'
        listed.write_text('# No\nandroid.permission.INTERNET\n${applicationId}.OWN\n')
        self.assertEqual(verify.permitted('a.b', listed), {'android.permission.INTERNET', 'a.b.OWN'})
        dist, _ = self.signed()
        allowed = verify.permitted(release.APP) | {'android.permission.INTERNET'}
        self.put(dist, self.sign_anyway(self.package(asks=['android.permission.INTERNET'])))
        with mock.patch.object(verify, 'permitted', lambda app: allowed):
            self.stops('it asks for the network', self.verify, dist)

    def test_the_sums(self):
        dist, _ = self.signed()
        made = release.sha256(dist / release.SUMS)
        with open(dist / 'janus-v0.0.1-debug.apk', 'ab') as file:
            file.write(b'x')
        self.stops('janus-v0.0.1-debug.apk is not the file SHA256SUMS has the sum of', self.verify, dist, made=made)
        # Whoever changes a file may well change the list too
        self.put(dist, self.debug, debug=True)
        (dist / release.SUMS).write_text((dist / release.SUMS).read_text() + '# more\n')
        self.stops('SHA256SUMS is not the one that was made', self.verify, dist, made=made)

    def test_files_missing_or_too_many(self):
        dist, _ = self.signed()
        (dist / 'more.txt').write_text('')
        self.stops('more.txt is there and not in SHA256SUMS', self.verify, dist)
        (dist / 'more.txt').unlink()
        (dist / 'janus-v0.0.1-debug.apk').unlink()
        said = self.stops('janus-v0.0.1-debug.apk is in SHA256SUMS and not there', self.verify, dist)
        self.assertIn('janus-v0.0.1-debug.apk is missing', said)
        (dist / release.SUMS).unlink()
        self.stops('there is no SHA256SUMS', self.verify, dist)

    def test_another_version_than_the_tag(self):
        dist, _ = self.signed()
        self.stops('janus-v0.0.1.apk does not belong to 0.0.2', self.verify, dist, version='0.0.2')


GH = r'''#!/usr/bin/env bash
# gh release view|create|delete|edit, as far as publish.sh asks. $FAKE/state is "true" for a draft
set -eu
echo "$1 $2 $3" >> "$FAKE/log"
case "$1 $2" in
"release view")
    [[ -e $FAKE/state ]] || exit 1
    case $* in
    *isDraft*) cat "$FAKE/state" ;;
    *assets*) for f in "$FAKE"/up/*; do
        echo "sha256:$(sha256sum < "$f" | cut -d' ' -f1)  $(basename "$f")"
    done ;;
    *) echo https://example.org/release ;;
    esac ;;
"release create")
    mkdir "$FAKE/up"
    for f in "$@"; do [[ ! -f $f || $f == *notes.md ]] || cp "$f" "$FAKE/up"; done
    [[ ! -e $FAKE/spoil ]] || echo x >> "$FAKE/up/janus-v0.0.1.apk"
    echo true > "$FAKE/state" ;;
"release delete") rm -r "$FAKE/up" "$FAKE/state" ;;
"release edit") [[ $* == *--draft=false* ]] && echo false > "$FAKE/state" ;;
esac
'''


class Publish(Case):
    def setUp(self):
        super().setUp()
        self.dist = self.top / 'out' / 'dist'
        self.dist.mkdir(parents=True)
        for name in ('janus-v0.0.1.apk', 'janus-v0.0.1-debug.apk'):
            (self.dist / name).write_text(name)
        release.write_sums(self.dist)
        self.sums = release.sha256(self.dist / release.SUMS)
        (self.top / 'out' / 'notes.md').write_text('What is new')
        self.fake = self.top / 'fake'
        self.fake.mkdir()
        (self.fake / 'gh').write_text(GH)
        (self.fake / 'gh').chmod(0o755)

    def publish(self, *before, sums=None):
        command = [str(HERE / 'publish.sh'), *before, '--sums', sums or self.sums, 'v0.0.1', str(self.top / 'out')]
        environment = {**os.environ, 'FAKE': str(self.fake), 'PATH': f'{self.fake}:{os.environ["PATH"]}'}
        return subprocess.run(command, env=environment, capture_output=True, text=True, check=False)

    def calls(self):
        log = self.fake / 'log'
        return log.read_text().splitlines() if log.exists() else []

    def state(self):
        return (self.fake / 'state').read_text().strip()

    def test_it_only_lists(self):
        done = self.publish('--list')
        self.assertEqual(done.returncode, 0, done.stderr)
        for part in ('janus-v0.0.1.apk\n', 'janus-v0.0.1-debug.apk\n', 'SHA256SUMS\n', 'What is new'):
            self.assertIn(part, done.stdout)
        self.assertEqual(self.calls(), [])

    def test_public_at_the_very_end(self):
        done = self.publish()
        self.assertEqual(done.returncode, 0, done.stderr)
        self.assertEqual(self.state(), 'false')
        self.assertEqual(self.calls(), ['release view v0.0.1', 'release create v0.0.1', 'release view v0.0.1',
                                        'release edit v0.0.1', 'release view v0.0.1'])
        self.assertEqual({path.name for path in (self.fake / 'up').iterdir()},
                         {'janus-v0.0.1.apk', 'janus-v0.0.1-debug.apk', 'SHA256SUMS'})

    def test_over_a_draft_that_was_left(self):
        (self.fake / 'state').write_text('true')
        (self.fake / 'up').mkdir()
        self.assertEqual(self.publish().returncode, 0)
        self.assertIn('release delete v0.0.1', self.calls())
        self.assertEqual(self.state(), 'false')

    def test_never_over_one_that_is_public(self):
        (self.fake / 'state').write_text('false')
        done = self.publish()
        self.assertEqual(done.returncode, 1)
        self.assertIn('is public already', done.stderr)
        self.assertEqual(self.calls(), ['release view v0.0.1'])

    def test_a_file_that_did_not_arrive_whole(self):
        (self.fake / 'spoil').write_text('')
        done = self.publish()
        self.assertEqual(done.returncode, 1)
        self.assertIn('stays a draft', done.stderr)
        self.assertEqual(self.state(), 'true')

    def test_changed_since_they_were_tried(self):
        (self.dist / 'janus-v0.0.1.apk').write_text('another')
        self.assertEqual(self.publish().returncode, 1)
        # And with sums that fit it
        release.write_sums(self.dist)
        self.assertIn('not the files that were tried', self.publish().stderr)
        self.assertEqual(self.calls(), [])

    def test_a_file_that_nobody_tried(self):
        (self.dist / 'more').write_text('')
        self.assertIn('not those that SHA256SUMS names', self.publish().stderr)
        self.assertEqual(self.calls(), [])


if __name__ == '__main__':
    unittest.main()
