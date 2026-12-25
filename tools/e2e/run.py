#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
#
# The app on an Android emulator against a watch, over the emulator's virtual radio: docs/testing.md,
# "End to end". It drives the app through the debug build's DebugProvider, the system's dialogs through
# uiautomator, and the watch through the class Watch: a made-up one, or JanusOS itself in QEMU.
#
#   tools/e2e/run.py --serial emulator-5554 --apk app/build/outputs/apk/debug/app-debug.apk
#   tools/e2e/run.py ... --janusos ../JanusOS/build/phone
#
# Needs adb, and Bumble with grpcio-tools in the Python that runs it (requirements.txt).
import argparse
import json
import pathlib
import queue
import random
import re
import subprocess
import sys
import tempfile
import threading
import time
import xml.etree.ElementTree as ElementTree

from watch import Failed, Watch, check

HERE = pathlib.Path(__file__).resolve().parent
# The id of the debug build, which is also the authority of its DebugProvider. The release has another one, but
# the classes of both have the same names
APP = 'io.github.troymitchell.janus.debug'
CODE = 'io.github.troymitchell.janus'
# What the phone speaks. The texts that a step looks for are in English
ENGLISH = 'en-US'


class Phone:
    """The emulator, over adb, and one app on it by its id."""

    def __init__(self, serial, app=APP):
        self.app = app
        self.adb = ['adb', '-s', serial]
        self.release = int(self.shell('getprop ro.build.version.sdk') or 0)

    def run(self, *command, timeout=60):
        done = subprocess.run([*self.adb, *command], capture_output=True, text=True, timeout=timeout, check=False,
                              stdin=subprocess.DEVNULL)
        return done.stdout + done.stderr

    def shell(self, command, timeout=60):
        return self.run('shell', command, timeout=timeout)

    def call(self, method, argument=None):
        """Ask the app: see DebugProvider."""
        extra = f" --arg '{argument}'" if argument is not None else ''
        said = self.shell(f'content call --uri content://{self.app} --method {method}{extra}')
        found = re.search(r'Bundle\[\{json=(.*)\}\]', said)
        check(found, f'the app does not answer to {method}: {said.strip()[:300]}')
        return json.loads(found.group(1))

    def until(self, what, condition, seconds=30):
        """Wait for a state of the app, and return it."""
        end = time.monotonic() + seconds
        while True:
            state = self.call('state')
            if condition(state):
                return state
            if time.monotonic() > end:
                raise Failed(f'not in {seconds} s: {what}. The app says {json.dumps(state)}')
            time.sleep(0.4)

    def link(self, name, seconds=30, problem=None):
        def there(state):
            watch = state.get('watch')
            return watch and watch['link'] == name and watch.get('problem') == problem
        return self.until(f'link {name}', there, seconds)['watch']

    def told(self, method, argument=None, outcome='DONE', seconds=15):
        """Ask the app for something that the watch has to answer."""
        self.call(method, argument)
        self.until(f'{method} is {outcome}', lambda state: state.get('outcome') == outcome, seconds)

    def steps(self):
        """All steps that the phone has."""
        self.call('history')
        state = self.until('the history', lambda state: 'days' in state)
        time.sleep(0.5)
        state = self.call('state')
        return sum(day['steps'] for day in state['days'])

    def nodes(self):
        said = self.run('exec-out', 'uiautomator', 'dump', '/dev/tty')
        end = said.rfind('</hierarchy>')
        if end < 0:
            return []
        return list(ElementTree.fromstring(said[said.index('<'):end + len('</hierarchy>')]).iter('node'))

    def find(self, what, matches, seconds=15):
        end = time.monotonic() + seconds
        while time.monotonic() < end:
            for node in self.nodes():
                if matches(node):
                    return node
            time.sleep(0.5)
        raise Failed(f'not on the screen in {seconds} s: {what}')

    def tap(self, node):
        left, top, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
        self.shell(f'input tap {(left + right) // 2} {(top + bottom) // 2}')

    def pairing_dialog(self):
        """The number in the system's dialog."""
        node = self.find('the pairing dialog', lambda node: node.get('resource-id', '').endswith(':id/pairing_subhead'))
        return node.get('text')

    def answer_dialog(self, yes):
        button = 'android:id/button1' if yes else 'android:id/button2'
        self.tap(self.find(button, lambda node: node.get('resource-id') == button))

    def association_dialog(self, name):
        """Android 16 and newer: let the app manage this watch, so that it may drop the old key."""
        self.tap(self.find('the watch in the list', lambda node: node.get('text') == name))

    def bonded(self, name):
        said = self.shell('dumpsys bluetooth_manager')
        bonds = said[said.index('Bonded devices:'):].split('\n\n')[0]
        return name in bonds

    def lose_keys(self):
        """All of them. The app may only drop a key after asking the user, so this goes behind its back."""
        self.shell('cmd bluetooth_manager disable; cmd bluetooth_manager wait-for-state:STATE_OFF')
        said = self.shell('su 0 sh -c "rm -f /data/misc/bluedroid/bt_config.*" && echo gone')
        self.shell('cmd bluetooth_manager enable; cmd bluetooth_manager wait-for-state:STATE_ON')
        check('gone' in said, f'the old keys: {said}')

    def speak(self, tag):
        """Give the whole phone another language, such as en-US, at once and without a restart. No command of
        Android does that, so the debug build has a program for the shell: SystemLanguage."""
        said = self.shell(f'CLASSPATH=$(pm path {self.app} | cut -d: -f2) app_process / {CODE}.SystemLanguage {tag}')
        # config: mcc310-mnc260-en-rUS-ldltr-..., and without the first two until the phone has its network
        now = self.shell('cmd activity get-config').split('\n')[0]
        check(re.search(f'[ -]{tag.replace("-", "-r")}-', now), f'the phone speaks {tag}: {now} {said[-1000:]}')

    def dialog_is_open(self):
        return any(node.get('resource-id', '').endswith(':id/pairing_subhead') for node in self.nodes())

    def halve(self, on):
        """The same screen in a quarter of the pixels. An emulator that draws by software takes about
        a second for a whole one, and then uiautomator often finds nothing on it."""
        if not on:
            self.shell('wm size reset; wm density reset')
            return
        width, height = map(int, re.search(r'Physical size: (\d+)x(\d+)', self.shell('wm size')).groups())
        density = int(re.search(r'Physical density: (\d+)', self.shell('wm density'))[1])
        self.shell(f'wm size {width // 2}x{height // 2}; wm density {density // 2}')

    def open_app(self):
        self.shell(f'am start -W -n {self.app}/{CODE}.MainActivity')

    def service(self):
        """How the service runs, or an empty text."""
        said = self.shell(f'dumpsys activity services {self.app}/{CODE}.WatchService')
        found = re.search(r'isForeground=(\w+).*?types=(\w+)', said, re.DOTALL)
        return ' '.join(found.groups()) if found else ''


class FakeWatch(Watch):
    """fakewatch.py, on a virtual controller of its own."""

    def __init__(self, hci):
        # A new address for each run: the phone still has the keys of the last one
        tail = [random.randrange(256) for _ in range(5)]
        self.address = ':'.join(f'{byte:02X}' for byte in [0xC4, *tail])
        self.name = f'Janus {tail[3]:02X}{tail[4]:02X}'
        self.hci = hci
        self.events, self.log = queue.Queue(), []

    def start(self):
        self.home = tempfile.TemporaryDirectory(prefix='janus-e2e-')
        self.process = subprocess.Popen(
            [sys.executable, '-B', HERE / 'fakewatch.py', '--hci', self.hci, '--name', self.name,
             '--address', self.address, '--keys', f'{self.home.name}/keys.json'],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        threading.Thread(target=self.read, daemon=True).start()
        self.expect('ready')

    def read(self):
        for line in self.process.stdout:
            self.log.append(f'{time.strftime("%H:%M:%S")} {line.rstrip()}')
            if line.startswith('{'):
                self.events.put(json.loads(line))

    def stop(self):
        self.process.stdin.close()
        try:
            self.process.wait(5)
        except subprocess.TimeoutExpired:
            self.process.kill()
        self.home.cleanup()

    def do(self, command, **about):
        self.process.stdin.write(json.dumps({'do': command, **about}) + '\n')
        self.process.stdin.flush()

    def expect(self, event, seconds=15, **about):
        end = time.monotonic() + seconds
        while (left := end - time.monotonic()) > 0:
            try:
                found = self.events.get(timeout=left)
            except queue.Empty:
                break
            if found['event'] == event and all(found.get(key) == value for key, value in about.items()):
                return found
        raise Failed(f'the watch did not say in {seconds} s: {event} {about or ""}')

    def facts(self):
        self.do('facts')
        return self.expect('facts')

    def quiet(self):
        while not self.events.empty():
            self.events.get_nowait()


class Test:
    """The steps, in the order they are written in. Each begins where the one before has ended."""

    def __init__(self, phone, watch, apk):
        self.phone, self.watch, self.apk = phone, watch, apk

    def pair(self):
        self.watch.quiet()
        self.phone.call('look')
        self.phone.until('the watch is nearby', lambda state: any(
            found['id'] == self.watch.address for found in state['nearby']))
        self.phone.call('pair', self.watch.address)

    def compare_and_confirm(self):
        shown = self.watch.expect('number', 30)['number']
        check(self.phone.pairing_dialog() == shown, 'both show the same number')
        self.watch.do('answer', yes=True)
        self.phone.answer_dialog(yes=True)

    def paired(self):
        self.phone.until('paired', lambda state: state.get('pairing') == 'Paired', 40)
        self.phone.call('look', 'off')
        self.phone.link('Connected')

    def same_history(self):
        total = self.watch.facts()['steps']
        end = time.monotonic() + 20
        while (has := self.phone.steps()) != total:
            check(time.monotonic() < end, f'the phone has {has} steps, the watch {total}')

    def step_install(self):
        said = self.phone.run('install', '-r', '-t', str(self.apk), timeout=180)
        check('Success' in said, said)
        # A run that was killed may have left another language
        self.phone.speak(ENGLISH)
        self.phone.shell(f'pm clear {self.phone.app}')
        if self.watch.known:
            self.phone.lose_keys()
        for permission in ('BLUETOOTH_SCAN', 'BLUETOOTH_CONNECT', 'POST_NOTIFICATIONS'):
            self.phone.shell(f'pm grant {self.phone.app} android.permission.{permission}')
        self.phone.open_app()
        state = self.phone.until('Bluetooth', lambda state: state['radio'] == 'READY')
        check('watch' not in state, 'no watch is known')
        check(self.phone.service() == '', 'without a watch there is no service')

    def step_find_the_watch(self):
        self.phone.call('look')
        state = self.phone.until('the watch is nearby', lambda state: any(
            found['id'] == self.watch.address for found in state['nearby']))
        found = next(found for found in state['nearby'] if found['id'] == self.watch.address)
        check(found['name'] == self.watch.name, 'its name')

    def step_refuse_on_the_phone(self):
        self.pair()
        self.watch.expect('number', 30)
        self.phone.pairing_dialog()
        self.phone.answer_dialog(yes=False)
        self.watch.do('answer', yes=False)
        self.phone.until('refused', lambda state: state.get('pairing') == 'PAIRING_REFUSED')

    def step_try_again_at_once(self):
        # The watch rests for 3 s after a pairing. The app knows and waits, the user need not
        self.phone.call('pair', self.watch.address)
        self.compare_and_confirm()
        self.paired()
        self.watch.expect('hello', 1)
        # core.proto, Platform
        check(self.watch.facts()['platform'] == 1, 'an Android phone is there')

    def step_the_first_exchange(self):
        # Its clock was wrong. JanusOS says the time by the minute, and an emulator's clock is not this machine's
        facts = self.watch.facts()
        behind = facts['behind'] - (time.time() - int(self.phone.shell('date +%s')))
        check(-5 < behind < 65, f'the time, {behind:.0f} s behind the phone')
        watch = self.phone.until('settings', lambda state: 'brightness' in state['watch'])['watch']
        for name in ('battery', 'brightness'):
            check(watch[name] == facts[name], f'{name}: {watch[name]} on the phone, {facts[name]} on the watch')
        self.same_history()

    def step_the_phone_travels(self):
        before = self.phone.shell('getprop persist.sys.timezone').strip()
        self.watch.quiet()
        try:
            self.phone.shell('cmd alarm set-timezone Asia/Tokyo')
            self.watch.expect('time')
            check(self.watch.facts()['offset'] == 540, 'the zone on the watch')
        finally:
            self.watch.quiet()
            self.phone.shell(f'cmd alarm set-timezone {before}')
        self.watch.expect('time')

    def step_the_user_sets_the_clock(self):
        """While the switch is off, turned on either side, the phone travels and does not even ask. The time
        comes at once when it is on again."""
        first = self.watch.facts()
        if first['automatic'] is None:
            return
        home = self.phone.shell('getprop persist.sys.timezone').strip()
        travels = (
            ('Asia/Tokyo', 540, lambda on: self.phone.told('automatic-time', 'on' if on else 'off')),
            (home, first['offset'], lambda on: self.watch.do('automatic', on=on)),
        )
        try:
            for zone, offset, turn in travels:
                turn(False)
                self.phone.until('the switch is off', lambda state: state['watch']['automaticTime'] is False, 5)
                before = self.watch.facts()
                check(before['automatic'] is False, 'both say so')
                self.phone.shell(f'cmd alarm set-timezone {zone}')
                time.sleep(4)
                after = self.watch.facts()
                check(after['offset'] == before['offset'], f'the zone is {after["offset"]}, and was {before["offset"]}')
                check(after['refused'] == before['refused'], 'the phone asks all the same')
                self.watch.quiet()
                turn(True)
                self.watch.expect('time', 5)
                self.phone.until('the switch is on', lambda state: state['watch']['automaticTime'], 5)
                check(self.watch.facts()['offset'] == offset, 'the zone on the watch')
        finally:
            self.phone.shell(f'cmd alarm set-timezone {home}')

    def speaks(self, language, automatic=True):
        """Wait until the watch does, and says to the phone whose language that is."""
        wanted = (language, automatic)
        self.phone.until(f'the watch speaks {language}, automatic {automatic}',
                         lambda state: (state['watch']['language'], state['watch']['automaticLanguage']) == wanted)
        facts = self.watch.facts()
        check((facts['language'], facts['automatic_language']) == wanted, f'both say so: {facts}')

    def step_the_watch_speaks_the_phones_language(self):
        """And English where it does not have that. One that its user has chosen stays, and the phone does not
        even ask, until the user goes back to the phone's."""
        if self.watch.facts()['automatic_language'] is None:
            return
        self.speaks('en')
        try:
            self.phone.speak('zh-CN')
            self.speaks('zh')
            self.phone.speak('fr-FR')
            self.speaks('en')
            self.watch.do('language', code='zh')
            self.speaks('zh', automatic=False)
            before = self.watch.facts()
            self.phone.speak(ENGLISH)
            time.sleep(4)
            self.speaks('zh', automatic=False)
            check(self.watch.facts()['refused'] == before['refused'], 'the phone asks all the same')
            self.phone.told('language', 'phone')
            self.speaks('en')
        finally:
            self.phone.speak(ENGLISH)

    def step_the_service_runs(self):
        # 0x10 is FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        service = self.phone.service()
        check(service in ('true 00000010', 'true 0x00000010', 'true 10'), f'service: {service}')

    def step_steps_arrive_by_themselves(self):
        before = self.phone.call('state')['watch']['steps']
        self.watch.do('walk', steps=250)
        self.phone.until('250 steps more', lambda state: state['watch']['steps'] == before + 250)

    def step_change_a_setting(self):
        self.phone.told('brightness', 35)
        self.phone.until('brightness', lambda state: state['watch']['brightness'] == 35)
        check(self.watch.facts()['brightness'] == 35, 'the watch has it')
        self.phone.told('brightness', 60)

    def step_find_the_watch_by_its_buzz(self):
        self.phone.told('locate')
        check(self.watch.expect('located')['seconds'] > 0, 'it buzzes')
        self.phone.until('the app says so', lambda state: state['watch']['locating'], 5)
        self.phone.told('locate', 'off')
        check(self.watch.expect('located')['seconds'] == 0, 'it stops')
        self.phone.until('the app says so', lambda state: not state['watch']['locating'], 5)

    def step_the_watch_is_found(self):
        """Who finds the watch touches it. The app hears of it long before the time is up, in the
        background too, where it asks for rare events."""
        for place in ('open', 'closed'):
            if place == 'closed':
                self.phone.shell('input keyevent KEYCODE_HOME')
                time.sleep(2)
            self.watch.quiet()
            self.phone.told('locate')
            check(self.watch.expect('located')['seconds'] > 0, f'it buzzes, the app {place}')
            self.phone.until('the app says so', lambda state: state['watch']['locating'], 5)
            self.watch.do('find')
            check(self.watch.expect('located')['seconds'] == 0, 'found')
            self.phone.until('the app knows', lambda state: not state['watch']['locating'], 5)
        self.phone.open_app()

    def step_find_the_phone(self):
        """With the app closed the notification has the button."""
        self.phone.shell('input keyevent KEYCODE_HOME')
        self.watch.quiet()
        self.watch.do('ring', seconds=30)
        self.watch.expect('answered', status='OK')
        self.phone.until('ringing', lambda state: state['ringing'])
        self.phone.shell('cmd statusbar expand-notifications')
        self.phone.tap(self.phone.find('the button in the notification', lambda node: node.get('text') == 'Found it'))
        self.phone.until('quiet', lambda state: not state['ringing'], 5)
        self.phone.shell('cmd statusbar collapse')

    def step_find_the_phone_with_the_app_open(self):
        """The app's own screen has it, and no notification covers that."""
        self.phone.open_app()
        self.watch.quiet()
        self.watch.do('ring', seconds=30)
        self.watch.expect('answered', status='OK')
        self.phone.until('ringing', lambda state: state['ringing'])
        found = self.phone.find('the button in the app', lambda node: node.get('text') == 'Found it')
        check(found.get('package') == self.phone.app, f'the button is of {found.get("package")}')
        self.phone.tap(found)
        self.phone.until('quiet', lambda state: not state['ringing'], 5)

    def step_no_sound_when_the_phone_shall_be_quiet(self):
        self.phone.shell('cmd notification set_dnd none')
        try:
            self.watch.do('ring', seconds=20)
            self.watch.expect('answered', status='DENIED')
            check(not self.phone.call('state')['ringing'], 'it is quiet')
        finally:
            self.phone.shell('cmd notification set_dnd off')

    def step_the_connection_breaks(self):
        self.watch.quiet()
        self.watch.do('drop')
        self.watch.expect('disconnected')
        self.watch.expect('hello', 40)
        self.phone.link('Connected')
        check(not self.phone.dialog_is_open(), 'the key is still good')

    def step_away_for_a_while(self):
        self.watch.do('hide')
        self.phone.link('Searching')
        self.phone.shell('input keyevent KEYCODE_HOME')
        self.watch.do('walk', steps=333)
        time.sleep(8)
        self.watch.do('show')
        self.phone.link('Connected', 60)
        self.same_history()
        self.phone.open_app()

    def step_bluetooth_off_and_on(self):
        self.phone.shell('cmd bluetooth_manager disable')
        try:
            self.phone.until('off', lambda state: state['radio'] == 'OFF')
            self.phone.link('Searching')
            check(self.phone.service().startswith('true'), 'the service waits')
        finally:
            self.phone.shell('cmd bluetooth_manager enable')
        self.phone.link('Connected', 60)

    def step_the_app_is_ended(self):
        before = self.phone.steps()
        self.phone.shell(f'am force-stop {self.phone.app}')
        self.watch.expect('disconnected')
        self.phone.open_app()
        self.phone.link('Connected', 40)
        check(self.phone.steps() == before, 'the history is still there')
        check(not self.phone.dialog_is_open(), 'the key is still good')

    def step_the_app_is_updated(self):
        self.phone.shell('input keyevent KEYCODE_HOME')
        self.watch.quiet()
        said = self.phone.run('install', '-r', '-t', str(self.apk), timeout=180)
        check('Success' in said, said)
        # Nobody opens it
        self.watch.expect('hello', 60)
        check(self.phone.service().startswith('true'), 'the service runs again')
        self.phone.open_app()

    def step_the_user_disconnects(self):
        self.watch.quiet()
        self.phone.call('keep', 'off')
        self.watch.expect('closed', by='phone', reason='DONE')
        self.watch.expect('disconnected')
        self.phone.link('Off')
        self.phone.until('the service has ended', lambda _: self.phone.service() == '', 10)
        time.sleep(5)
        self.phone.link('Off', 1)
        self.phone.call('keep')
        self.phone.link('Connected', 40)

    def step_the_watch_restarts(self):
        if not self.watch.restarts:
            return
        self.watch.quiet()
        self.watch.do('restart')
        self.watch.expect('hello', 60)
        self.phone.link('Connected')
        self.same_history()

    def step_the_watch_has_lost_its_keys(self):
        before = self.phone.steps()
        self.watch.do('lose_keys')
        self.phone.link('Blocked', 60, problem='KEY_REFUSED')
        check(self.phone.steps() == before, 'the history stays')

    def step_the_user_does_not_let_the_app_replace_the_key(self):
        if self.phone.release < 36:
            return
        self.pair()
        self.phone.find('the list of watches', lambda node: node.get('text') == self.watch.name)
        self.phone.shell('input keyevent KEYCODE_BACK')
        self.phone.until('refused', lambda state: state.get('pairing') == 'KEY_REFUSED')

    def step_pair_again(self):
        self.pair()
        if self.phone.release >= 36:
            self.phone.association_dialog(self.watch.name)
        self.compare_and_confirm()
        self.paired()
        self.same_history()

    def step_the_watch_forgets_the_phone(self):
        self.watch.do('forget')
        self.phone.link('Blocked', 30, problem='KEY_REFUSED')
        # The app may drop the key now, and nobody is asked a second time
        self.pair()
        self.compare_and_confirm()
        self.paired()

    def step_unpair(self):
        before = self.phone.steps()
        self.watch.quiet()
        self.phone.told('forget', seconds=20)
        self.watch.expect('closed', by='watch', reason='FORGOTTEN')
        check('watch' not in self.phone.call('state'), 'no watch is known')
        check(self.phone.steps() == before, 'the history stays')
        check(not self.phone.bonded(self.watch.name), 'the phone has no key any more')

    def step_pair_by_hand(self):
        """Once through the app's own screens, as a user does."""
        self.watch.quiet()
        self.phone.open_app()
        for text in ('Find my watch', self.watch.name):
            self.phone.tap(self.phone.find(text, lambda node, text=text: node.get('text') == text))
        self.compare_and_confirm()
        self.phone.link('Connected', 40)
        self.same_history()
        steps = f'{self.phone.call("state")["watch"]["steps"]:,} steps'
        self.phone.find(steps, lambda node: node.get('content-desc', '').startswith(steps))


def steps_of(test):
    """The methods step_* with their names, in the order they are written in."""
    return [(name[5:].replace('_', ' '), getattr(test, name)) for name in vars(type(test)) if name.startswith('step_')]


def walk(steps, phone, watch):
    """Take the steps one after the other and say how each went, and whether all went well."""
    try:
        phone.halve(True)
        watch.start()
        for name, step in steps:
            begun = time.monotonic()
            print(f'{name} ...', end=' ', flush=True)
            step()
            print(f'ok, {time.monotonic() - begun:.0f} s', flush=True)
    except (Failed, subprocess.TimeoutExpired) as failure:
        print(f'FAILED: {failure}\n\nThe watch:', *watch.log[-40:], '\nThe phone:', sep='\n')
        print(phone.run('logcat', '-d', '-s', 'Janus', 'AndroidRuntime:E')[-3000:])
        return False
    finally:
        watch.stop()
        phone.halve(False)
    print(f'{len(steps)} steps, all good')
    return True


def reboot(test):
    """The phone starts, and nobody opens the app."""
    test.phone.run('reboot')
    test.watch.expect('disconnected', 60)
    test.phone.run('wait-for-device', timeout=180)
    test.watch.expect('hello', 240)


def main():
    parser = argparse.ArgumentParser(description='The app against a watch, end to end')
    parser.add_argument('--serial', default='emulator-5554', help='of the emulator, for adb')
    parser.add_argument('--apk', type=pathlib.Path, required=True, help='the debug build')
    parser.add_argument('--hci', default='tcp-client:127.0.0.1:6402', help="netsim's port for a controller")
    parser.add_argument('--janusos', type=pathlib.Path, metavar='BUILD',
                        help='a build of JanusOS for QEMU with a radio, in place of the made-up watch')
    parser.add_argument('--reboot', action='store_true', help='restart the phone at the end, which takes minutes')
    options = parser.parse_args()
    if options.janusos:
        # Only this one needs QEMU
        from qemuwatch import QemuWatch
        watch = QemuWatch(options.janusos, options.hci.removeprefix('tcp-client:'))
    else:
        watch = FakeWatch(options.hci)
    phone = Phone(options.serial)
    test = Test(phone, watch, options.apk)
    steps = steps_of(test)
    if options.reboot:
        steps.append(('the phone restarts', lambda: reboot(test)))
    return 0 if walk(steps, phone, watch) else 1


if __name__ == '__main__':
    sys.exit(main())
