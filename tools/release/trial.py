#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: trial.py --version VERSION [--serial emulator-5554] [--hci PORT] [DIRECTORY]
#
# Uses the signed release in an emulator as somebody does who has just got it: DIRECTORY/janus-v<VERSION>.apk,
# out/release/dist by default. It is the only test of the code as it goes out, which is shrunk after all others.
# The debug build is installed beside it, the release finds and pairs a watch in software (tools/e2e/fakewatch.py),
# shows its history and every page, changes a setting, ends and starts again. Nothing may crash meanwhile.
# The release has no DebugProvider, so everything goes through the screen, by its English texts.
#
# It leaves pictures of the pages in trial/ beside DIRECTORY. Needs what tools/e2e/run.py needs.

import argparse
import pathlib
import re
import subprocess
import sys
import time

sys.path[:0] = [str(pathlib.Path(__file__).resolve().parent), str(pathlib.Path(__file__).resolve().parent.parent / 'e2e')]

import release
import run as e2e
from watch import Failed, check


def says(text, begins=False):
    """A node of the screen with this text or description."""
    def matches(node):
        said = (node.get('text', ''), node.get('content-desc', ''))
        return any(one.startswith(text) for one in said) if begins else text in said
    return matches


def allow(node):
    """The button of Android's own questions."""
    return node.get('resource-id', '').endswith(':id/permission_allow_button')


class Trial:
    """The steps, in the order they are written in. Each begins where the one before has ended."""

    def __init__(self, phone, watch, dist, version, pictures):
        self.phone, self.watch, self.version, self.pictures = phone, watch, version, pictures
        self.package, self.beside = (dist / release.package_name(version, debug) for debug in (False, True))

    def see(self, text, seconds=20, begins=False):
        node = self.phone.find(text, says(text, begins), seconds)
        check(node.get('package') == self.phone.app, f'"{text}" is of {node.get("package")}, not of the release')
        return node

    def tap(self, text):
        """Where it stays: what has just appeared may still move, and a slow machine draws that slowly."""
        node, before = self.see(text), None
        while node.get('bounds') != before:
            before = node.get('bounds')
            time.sleep(.5)
            node = self.see(text)
        self.phone.tap(node)

    def go(self, place):
        """To one of the three places. Its name may also be a title above: the bar is the lowest."""
        self.see(place)
        found = [node for node in self.phone.nodes() if says(place)(node)]
        self.phone.tap(max(found, key=lambda node: int(re.findall(r'\d+', node.get('bounds'))[1])))

    def reach(self, text):
        """Scroll to a row, and out from under the bar."""
        for _ in range(8):
            nodes = self.phone.nodes()
            if nodes:
                right, bottom = map(int, re.findall(r'\d+', nodes[0].get('bounds'))[2:])
                for node in filter(says(text), nodes):
                    if int(re.findall(r'\d+', node.get('bounds'))[3]) < bottom * .82:
                        return node
                middle = right // 2
                self.phone.shell(f'input swipe {middle} {bottom * 6 // 10} {middle} {bottom * 3 // 10} 400')
            time.sleep(1)
        raise Failed(f'not on the page: {text}')

    def page(self, row, there):
        """Into the page behind a row, and look at it."""
        self.phone.tap(self.reach(row))
        self.see(there)
        self.picture(row)

    def back(self):
        self.phone.shell('input keyevent KEYCODE_BACK')

    def picture(self, name):
        said = subprocess.run([*self.phone.adb, 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60, check=True)
        self.pictures.mkdir(parents=True, exist_ok=True)
        (self.pictures / f'{name.lower().replace(" ", "-")}.png').write_bytes(said.stdout)

    def steps(self):
        return f'{self.watch.facts()["today"]:,} steps'

    def step_install_beside_the_debug_build(self):
        for app in (release.APP, release.DEBUG_APP):
            self.phone.run('uninstall', app)
        self.phone.run('logcat', '-b', 'all', '-c')
        for package in (self.beside, self.package):
            said = self.phone.run('install', str(package), timeout=180)
            check('Success' in said, f'{package.name}: {said}')
        said = self.phone.shell(f'dumpsys package {release.APP}')
        check(f'versionName={self.version}\n' in said, f'the phone has {self.version}')
        check(f'versionCode={release.code(self.version)} ' in said, 'and its number')

    def step_the_first_start(self):
        self.phone.open_app()
        self.see('Your watch and your phone, side by side.', 40)
        self.picture('welcome')

    def step_android_asks(self):
        self.tap('Find my watch')
        self.phone.tap(self.phone.find('the question for nearby devices', allow))

    def step_pair(self):
        self.see(self.watch.name, 40)
        self.picture('find')
        self.tap(self.watch.name)
        shown = self.watch.expect('number', 30)['number']
        check(self.phone.pairing_dialog() == shown, 'both show the same number')
        self.watch.do('answer', yes=True)
        self.phone.answer_dialog(yes=True)
        self.watch.expect('hello', 40)
        # Its clock was wrong, and may have been in another day
        self.watch.expect('time')

    def step_the_day(self):
        self.watch.do('walk', steps=4321)
        steps, end = self.steps(), time.monotonic() + 60
        while not any(map(says(steps, begins=True), nodes := self.phone.nodes())):
            check(time.monotonic() < end, f'not on the screen: {steps}')
            # Android asks for the notifications only now, if at all
            for node in filter(allow, nodes):
                self.phone.tap(node)
            time.sleep(1)
        self.picture('today')

    def step_the_week(self):
        self.go('Activity')
        self.see('By the hour')
        self.picture('activity')

    def step_change_a_setting(self):
        self.go('Watch')
        self.page('Settings', 'Brightness')
        for on in (False, True):
            self.phone.tap(self.reach('Set time automatically'))
            end = time.monotonic() + 10
            while self.watch.facts()['automatic'] != on:
                check(time.monotonic() < end, f'the watch does not hear that it is {"on" if on else "off"}')
                time.sleep(1)
            time.sleep(1)
        self.back()

    def step_every_page(self):
        self.page('About this watch', 'Model')
        self.back()
        self.reach('Version')
        self.see(self.version)
        self.page('Privacy', 'What is kept')
        self.back()
        self.page('Licences', 'Instrument Sans')
        self.page('Kotlin', 'Licence, word for word')
        self.back()
        self.see('Instrument Sans')
        self.back()

    def step_start_again(self):
        self.phone.shell(f'am force-stop {self.phone.app}')
        self.watch.expect('disconnected')
        self.watch.quiet()
        self.phone.open_app()
        self.see(self.steps(), 40, begins=True)
        self.watch.expect('hello', 40)
        check(self.phone.service().startswith('true'), 'the service runs')

    def step_nothing_has_crashed(self):
        for buffer, what in (('crash', self.phone.app), ('events', f'am_(?:crash|anr).*{self.phone.app}')):
            said = self.phone.run('logcat', '-d', '-b', buffer)
            check(not re.search(what, said), f'the app has crashed:\n{said[-4000:]}')


def work():
    parser = argparse.ArgumentParser()
    parser.add_argument('--version', required=True)
    parser.add_argument('--serial', default='emulator-5554')
    parser.add_argument('--hci', default='tcp-client:127.0.0.1:6402', help="netsim's port for a controller")
    parser.add_argument('dist', nargs='?', type=pathlib.Path, default=release.OUT / 'dist')
    options = parser.parse_args()
    phone, watch = e2e.Phone(options.serial, release.APP), e2e.FakeWatch(options.hci)
    trial = Trial(phone, watch, options.dist, options.version, options.dist.parent / 'trial')
    if not e2e.walk(e2e.steps_of(trial), phone, watch):
        trial.picture('failed')
        raise release.Stop(f'{trial.package.name} does not do what it should. The last picture is in {trial.pictures}')


if __name__ == '__main__':
    release.main(work)
