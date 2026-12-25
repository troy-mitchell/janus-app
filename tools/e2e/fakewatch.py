#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
#
# A watch for the end-to-end test: a real Bluetooth host (Bumble) in front of a virtual controller,
# with the companion service, numeric comparison, a bond that outlives the program, and answers to
# all of spec/protocol.md. What it knows is made up.
#
# Commands come as JSON lines on the standard input, and what happens goes out as JSON lines. The
# docstrings of Watch.do_* are the list. run.py is the other side of this.
import argparse
import asyncio
import datetime
import json
import math
import pathlib
import sys
import tempfile
import time

from bumble import att, gatt, hci, transport
from bumble.core import AdvertisingData
from bumble.device import Connection, Device, DeviceConfiguration
from bumble.keys import JsonKeyStore
from bumble.pairing import PairingConfig, PairingDelegate

import jcp

BASE = '4a43{:04x}-5a1e-4f7b-9d2c-6b0f3e8a71d5'
SPEC = pathlib.Path(__file__).resolve().parents[2] / 'spec' / 'proto'
BUCKET = 900
# What it can speak. The first one is its own
LANGUAGES = {'en': 'English', 'zh': '简体中文'}
# How long two people may compare, and how long the watch rests after a pairing, in seconds
COMPARING, REST = 29, 3
WINDOW, MAX_MESSAGE, MAX_REQUESTS = 8, 4096, 4


def load_schemas():
    """The Python classes of the schemas, made each time from the copy of the specification."""
    from grpc_tools import protoc
    out = tempfile.mkdtemp(prefix='janus-e2e-')
    names = ('core', 'device', 'time', 'activity', 'settings', 'phone')
    files = [f'janus/companion/v1/{name}.proto' for name in names]
    if protoc.main(['protoc', f'-I{SPEC}', f'--python_out={out}', *files]):
        sys.exit('the schemas do not compile')
    sys.path.insert(0, out)
    import importlib
    return {name: importlib.import_module(f'janus.companion.v1.{name}_pb2') for name in names}


pb = load_schemas()


def say(event, **about):
    print(json.dumps({'event': event, **about}), flush=True)


class Refused(Exception):
    def __init__(self, status):
        super().__init__(status.name)
        self.status = status


class Clock:
    """The watch's own clock, which is wrong until a phone sets it."""

    def __init__(self, error):
        self.error = error
        self.is_set = False
        self.zone, self.offset = '', 0

    def now(self):
        return time.time() + self.error


class State:
    """What outlives a connection."""

    def __init__(self, name, days):
        self.name = name
        self.clock = Clock(error=-5400)
        self.battery = 73
        self.platform = 0
        self.brightness, self.raise_to_wake, self.goal = 60, True, 8000
        # Whether the phone sets the clock, and whether the language is the phone's
        self.automatic, self.automatic_language = True, True
        self.language = next(iter(LANGUAGES))
        # How often the phone wanted to set one of the two while it may not
        self.refused = 0
        self.search_ends = 0
        self.history_id = 4711
        self.buckets = {}
        # A walk every full hour from 8 to 20, UTC, on each day before this one
        midnight = int(time.time()) // 86400 * 86400
        for day in range(1, days + 1):
            for hour in range(8, 21):
                self.buckets[midnight - day * 86400 + hour * 3600] = 100 * day + hour

    def walk(self, steps):
        start = int(self.clock.now()) // BUCKET * BUCKET
        self.buckets[start] = self.buckets.get(start, 0) + steps

    def today(self):
        """The watch's local day."""
        local = int(self.clock.now()) + self.clock.offset * 60
        midnight = local // 86400 * 86400 - self.clock.offset * 60
        day = datetime.datetime.fromtimestamp(local, datetime.timezone.utc)
        steps = sum(n for start, n in self.buckets.items() if midnight <= start)
        return pb['activity'].Today(
            day=day.year * 10000 + day.month * 100 + day.day, steps=steps, step_goal=self.goal,
            distance_m=steps * 7 // 10)

    def settings(self):
        found = pb['settings'].Settings()
        found.display.brightness, found.display.raise_to_wake = self.brightness, self.raise_to_wake
        found.locale.language, found.locale.hour12 = self.language, False
        found.locale.automatic = self.automatic_language
        found.device.name, found.goals.steps = self.name, self.goal
        found.time.automatic = self.automatic
        return found

    def charge(self):
        return pb['device'].Battery(percent=self.battery, state=1, external_power=False)

    def locating(self):
        return pb['device'].Locating(remaining_s=max(0, math.ceil(self.search_ends - time.monotonic())))


class Session:
    """From the subscription to its end."""

    def __init__(self, watch, connection):
        self.watch, self.state, self.connection = watch, watch.state, connection
        self.endpoint = jcp.Endpoint(connection.att_mtu - 3, WINDOW, MAX_MESSAGE)
        self.greeted, self.listening = False, set()
        self.requests = 0
        self.search = None
        self.out = asyncio.Queue()
        self.sender = asyncio.create_task(self.send())

    async def send(self):
        while (packet := await self.out.get()) is not None:
            await self.watch.device.notify_subscriber(self.connection, self.watch.outbox, packet)

    def flush(self):
        for packet in self.endpoint.out.packets():
            self.out.put_nowait(packet)

    def receive(self, packet):
        try:
            whole = self.endpoint.receive(packet)
            if whole:
                self.message(whole[0], jcp.decode_message(whole[1]))
            if credit := self.endpoint.into.credit():
                self.out.put_nowait(credit)
            self.flush()
        except jcp.Close as close:
            if close.received:
                say('closed', reason=close.reason.name, by='phone')
            else:
                self.close(close.reason)

    def close(self, reason, then=None):
        say('closed', reason=reason.name, by='watch')
        self.out.put_nowait(jcp.close_packet(reason))
        self.out.put_nowait(None)
        self.watch.hang_up_after(self.sender, then)

    def forgotten(self):
        """Either user wanted it. The phone hears of it before the key goes."""
        self.close(jcp.Reason.FORGOTTEN, then=self.watch.lose_phone)

    def end(self):
        self.sender.cancel()
        if self.search:
            self.search.cancel()

    def message(self, channel, message):
        if message.kind == jcp.Kind.RESPONSE:
            say('answered', status=jcp.Status(message.status).name)
            return
        if message.kind != jcp.Kind.REQUEST:
            return
        answer, status = b'', jcp.Status.OK
        try:
            answer = self.serve(message).SerializeToString()
        except Refused as refused:
            status = refused.status
        self.endpoint.out.queue(jcp.encode_message(jcp.Message(
            jcp.Kind.RESPONSE, status, message.service, message.method, message.id, answer)), channel)
        self.flush()
        if message.service == jcp.Service.CORE and message.method == 1 and status == jcp.Status.OK:
            # From the first message after this one
            self.endpoint.limits(self.window, self.max_message)
        if message.service == jcp.Service.CORE and message.method == 4 and status == jcp.Status.OK:
            self.forgotten()

    def serve(self, message):
        method = self.METHODS.get((message.service, message.method))
        # Each is answered at once: none can have the number of one that waits
        if message.id == 0:
            raise Refused(jcp.Status.INVALID)
        if not self.greeted and method is not Session.hello:
            raise Refused(jcp.Status.NOT_READY)
        if method is None:
            raise Refused(jcp.Status.UNKNOWN)
        say('asked', what=method.__name__)
        return method(self, message.payload)

    def hello(self, payload):
        request = pb['core'].HelloRequest.FromString(payload)
        if self.greeted:
            raise Refused(jcp.Status.INVALID)
        self.greeted, self.state.platform = True, request.phone.platform
        self.window, self.max_message = request.limits.window, request.limits.max_message
        say('hello', phone=request.phone.name, app=request.phone.app, version=request.phone.app_version)
        answer = pb['core'].HelloResponse(major=jcp.MAJOR, minor=jcp.MINOR)
        answer.limits.CopyFrom(pb['core'].Limits(
            max_message=MAX_MESSAGE, window=WINDOW, max_requests=MAX_REQUESTS))
        answer.device.CopyFrom(pb['device'].DeviceInfo(
            model='Fake watch', firmware='0.0.1-e2e', name=self.state.name))
        for service in ('DEVICE', 'TIME', 'ACTIVITY', 'SETTINGS'):
            answer.services.add(id=jcp.Service[service], version=1, features=int(service == 'DEVICE'))
        return answer

    def subscribe(self, payload):
        request = pb['core'].SubscribeRequest.FromString(payload)
        before, self.listening = self.listening, {entry.service for entry in request.subscriptions}
        for service in sorted(self.listening - before):
            asyncio.get_running_loop().call_soon(self.tell, service)
        return pb['core'].SubscribeResponse(subscriptions=request.subscriptions)

    def tell(self, service):
        """The events of the service's states."""
        states = {jcp.Service.DEVICE: (self.state.charge, self.state.locating),
                  jcp.Service.ACTIVITY: (self.state.today,), jcp.Service.SETTINGS: (self.state.settings,)}
        if service not in self.listening:
            return
        for event, state in enumerate(states.get(service, ()), 0x8001):
            self.endpoint.out.queue(jcp.encode_message(jcp.Message(
                jcp.Kind.EVENT, 0, service, event, 0, state().SerializeToString())))
        self.flush()

    def ping(self, payload):
        return pb['core'].Ping.FromString(payload)

    def forget(self, _payload):
        return pb['core'].Ping()

    def battery(self, _payload):
        return self.state.charge()

    def locate(self, payload):
        self.draw_attention(pb['device'].LocateRequest.FromString(payload).duration_s)
        return pb['core'].Ping()

    def draw_attention(self, seconds):
        """For so many seconds, 0 to stop, and tell the phone after the answer."""
        if self.search:
            self.search.cancel()
        loop = asyncio.get_running_loop()
        self.search = loop.call_later(seconds, self.draw_attention, 0) if seconds else None
        self.state.search_ends = time.monotonic() + seconds
        say('located', seconds=seconds)
        loop.call_soon(self.tell, jcp.Service.DEVICE)

    def set_time(self, payload):
        if not self.state.automatic:
            self.state.refused += 1
            raise Refused(jcp.Status.DENIED)
        request, clock = pb['time'].SetTimeRequest.FromString(payload), self.state.clock
        correction = request.unix_ms / 1000 - clock.now()
        clock.error += correction
        clock.is_set = True
        clock.zone, clock.offset = request.zone, request.utc_offset_min
        say('time', zone=clock.zone, offset=clock.offset, moved=round(correction))
        return pb['time'].SetTimeResponse(correction_ms=round(correction * 1000), zone_known=True)

    def today(self, _payload):
        return self.state.today()

    def history(self, payload):
        request = pb['activity'].ReadHistoryRequest.FromString(payload)
        if not self.state.clock.is_set:
            raise Refused(jcp.Status.NOT_READY)
        counting = int(self.state.clock.now()) // BUCKET * BUCKET
        found = sorted(start for start in self.state.buckets if getattr(request, 'from') <= start <= counting)
        # Few, so that more than one page is needed
        page = found[:min(request.limit or 20, 20)]
        more = len(page) < len(found)
        answer = pb['activity'].ReadHistoryResponse(
            history_id=self.state.history_id, bucket_s=BUCKET, more=more,
            covered_until=page[-1] + BUCKET if more else counting,
            next=page[-1] + BUCKET if more else counting)
        for start in page:
            answer.buckets.add(start=start, steps=self.state.buckets[start], utc_offset_min=self.state.clock.offset)
        return answer

    def get_settings(self, _payload):
        answer = pb['settings'].GetSettingsResponse(settings=self.state.settings())
        for code, name in LANGUAGES.items():
            answer.languages.add(code=code, name=name)
        return answer

    def set_settings(self, payload):
        request = pb['settings'].Settings.FromString(payload)
        locale = request.locale
        # All of it first: what is refused changes nothing
        if request.display.HasField('brightness') and not 1 <= request.display.brightness <= 100:
            raise Refused(jcp.Status.INVALID)
        if locale.HasField('language'):
            if locale.language not in LANGUAGES:
                raise Refused(jcp.Status.INVALID)
            # Alone it is the phone's
            if not locale.HasField('automatic') and not self.state.automatic_language:
                self.state.refused += 1
                raise Refused(jcp.Status.DENIED)
            self.state.language = locale.language
        if locale.HasField('automatic'):
            self.state.automatic_language = locale.automatic
        if request.display.HasField('brightness'):
            self.state.brightness = request.display.brightness
        if request.goals.HasField('steps'):
            self.state.goal = request.goals.steps
        if request.time.HasField('automatic'):
            self.state.automatic = request.time.automatic
        asyncio.get_running_loop().call_soon(self.tell, jcp.Service.SETTINGS)
        return self.state.settings()

    METHODS = {
        (jcp.Service.CORE, 1): hello, (jcp.Service.CORE, 2): subscribe,
        (jcp.Service.CORE, 3): ping, (jcp.Service.CORE, 4): forget,
        (jcp.Service.DEVICE, 1): battery, (jcp.Service.DEVICE, 2): locate,
        (jcp.Service.TIME, 1): set_time,
        (jcp.Service.ACTIVITY, 1): today, (jcp.Service.ACTIVITY, 2): history,
        (jcp.Service.SETTINGS, 1): get_settings, (jcp.Service.SETTINGS, 2): set_settings,
    }

    def ring(self, seconds):
        self.requests += 1
        self.endpoint.out.queue(jcp.encode_message(jcp.Message(
            jcp.Kind.REQUEST, 0, jcp.Service.PHONE, 1, self.requests,
            pb['phone'].RingRequest(duration_s=seconds).SerializeToString())))
        self.flush()


class Compare(PairingDelegate):
    """The watch's screen: it shows the number and waits for its user."""

    def __init__(self):
        super().__init__(PairingDelegate.DISPLAY_OUTPUT_AND_YES_NO_INPUT)
        self.answer = None
        self.ended = -REST

    async def accept(self):
        rested = time.monotonic() - self.ended
        if rested < REST:
            say('resting', since=round(rested, 1))
        return rested >= REST

    async def compare_numbers(self, number, digits):
        self.answer = asyncio.get_running_loop().create_future()
        say('number', number=f'{number:0{digits}}', rested=round(time.monotonic() - self.ended, 1))
        try:
            return await asyncio.wait_for(self.answer, COMPARING)
        except asyncio.TimeoutError:
            return False

    def end(self):
        """The pairing is over, however it went."""
        if self.answer:
            self.answer, self.ended = None, time.monotonic()


class Watch(Connection.Listener):
    def __init__(self, args):
        self.state = State(args.name, args.days)
        self.session, self.connection = None, None
        self.hidden = False
        self.compare = Compare()
        config = DeviceConfiguration(
            name=args.name, address=hci.Address(args.address), keystore=None)
        # The same key for the same address, so that the phone knows this watch after a restart
        config.irk = (bytes(config.address) * 3)[:16]
        self.args, self.config = args, config

    async def start(self):
        hci_transport = await transport.open_transport(self.args.hci)
        self.device = Device.from_config_with_hci(self.config, hci_transport.source, hci_transport.sink)
        self.device.keystore = JsonKeyStore('watch', self.args.keys)
        self.device.pairing_config_factory = lambda _connection: PairingConfig(
            sc=True, mitm=True, bonding=True, delegate=self.compare,
            # The one it advertises with. Bumble would name the controller's own, and the phone would
            # look for that one from then on
            identity_address_type=PairingConfig.AddressType.RANDOM)
        self.device.add_service(self.service())
        self.device.on('connection', self.on_connection)
        await self.device.power_on()
        await self.do_show()
        say('ready', address=str(self.device.random_address).split('/')[0], name=self.state.name)

    def service(self):
        needs_pairing = gatt.Characteristic.WRITEABLE | gatt.Characteristic.WRITE_REQUIRES_AUTHENTICATION
        # Major, minor, flags. Bit 0 would say that it knows a phone
        info = gatt.Characteristic(
            BASE.format(2), gatt.Characteristic.Properties.READ, gatt.Characteristic.READABLE,
            bytes((self.args.major, 0, 0, 0)))
        inbox = gatt.Characteristic(
            BASE.format(3),
            gatt.Characteristic.Properties.WRITE | gatt.Characteristic.Properties.WRITE_WITHOUT_RESPONSE,
            needs_pairing, gatt.CharacteristicValue(write=self.on_packet))
        # Bumble's own would let anybody subscribe
        subscription = gatt.Descriptor(
            gatt.GATT_CLIENT_CHARACTERISTIC_CONFIGURATION_DESCRIPTOR,
            gatt.Characteristic.READABLE | needs_pairing,
            att.AttributeValueV2(
                lambda bearer: self.device.gatt_server.read_cccd(bearer, self.outbox), write=self.on_subscribe))
        self.outbox = gatt.Characteristic(
            BASE.format(4), gatt.Characteristic.Properties.NOTIFY, gatt.Characteristic.READABLE, b'',
            [subscription])
        return gatt.Service(BASE.format(1), [info, inbox, self.outbox])

    def on_subscribe(self, bearer, value):
        self.device.gatt_server.write_cccd(bearer, self.outbox, value)
        if value and value[0] & 1 and not self.session:
            self.session = Session(self, self.connection)
            say('subscribed', packet=self.session.endpoint.out.packet_size)

    def on_packet(self, _connection, value):
        if self.session:
            self.session.receive(value)

    def on_connection(self, connection):
        self.connection = connection
        connection.listener = self
        say('connected')
        connection.on('connection_encryption_change', lambda: say('encrypted'))
        connection.on('pairing', self.on_paired)
        connection.on('pairing_failure', self.on_not_paired)

    def on_paired(self, _keys):
        say('paired')
        self.compare.end()

    def on_not_paired(self, reason):
        say('not-paired', reason=str(reason))
        self.compare.end()

    def on_disconnection(self, reason):
        say('disconnected', reason=hci.HCI_ErrorCode(reason).name)
        self.compare.end()
        if self.session:
            self.session.end()
        self.session = self.connection = None
        if not self.hidden:
            asyncio.create_task(self.do_show())

    def hang_up_after(self, sender, then=None):
        async def wait():
            await sender
            # The last packet needs a moment on the air
            await asyncio.sleep(0.2)
            if then:
                await then()
            await self.do_drop()
        asyncio.create_task(wait())

    async def lose_phone(self):
        """The next one begins with both on. The language goes with the phone that it came from."""
        await self.device.keystore.delete_all()
        if self.state.automatic_language:
            self.state.language = next(iter(LANGUAGES))
        self.state.automatic = self.state.automatic_language = True

    # The commands

    async def do_answer(self, yes=True):
        """The watch's user has compared the number."""
        if self.compare.answer and not self.compare.answer.done():
            self.compare.answer.set_result(yes)

    async def do_drop(self):
        """The connection breaks. It advertises again at once, unless hidden."""
        if self.connection:
            await self.connection.disconnect()

    async def do_hide(self):
        """Out of range."""
        self.hidden = True
        await self.do_drop()
        if self.device.is_advertising:
            await self.device.stop_advertising()

    async def do_show(self):
        """In range, and ready for a phone."""
        self.hidden = False
        if self.connection or self.device.is_advertising:
            return
        await self.device.start_advertising(
            advertising_data=bytes(AdvertisingData([(AdvertisingData.FLAGS, bytes([6]))])),
            scan_response_data=bytes(AdvertisingData([
                (AdvertisingData.COMPLETE_LIST_OF_128_BIT_SERVICE_CLASS_UUIDS, bytes(gatt.UUID(BASE.format(1)))),
                (AdvertisingData.COMPLETE_LOCAL_NAME, self.state.name.encode()[:11])])),
            advertising_interval_min=100, advertising_interval_max=100)

    async def do_walk(self, steps):
        """The wearer walks now."""
        self.state.walk(steps)
        if self.session:
            self.session.tell(jcp.Service.ACTIVITY)

    async def do_find(self):
        """Somebody has found the watch and touches it."""
        self.session.draw_attention(0)

    async def do_automatic(self, on):
        """The wearer lets the phone set the clock, or does it alone."""
        self.state.automatic = on
        if self.session:
            self.session.tell(jcp.Service.SETTINGS)

    async def do_language(self, code):
        """The wearer chooses a language."""
        self.state.language, self.state.automatic_language = code, False
        if self.session:
            self.session.tell(jcp.Service.SETTINGS)

    async def do_ring(self, seconds):
        """The wearer looks for the phone. 0 stops it."""
        self.session.ring(seconds)

    async def do_forget(self):
        """The wearer removes the phone in the settings of the watch."""
        if self.session:
            self.session.forgotten()
        else:
            await self.lose_phone()

    async def do_lose_keys(self):
        """Without a word, as after a new installation."""
        await self.lose_phone()
        await self.do_drop()

    async def do_facts(self):
        """What run.py's Watch.facts() returns, and the steps of today, for tools/release/trial.py."""
        state = self.state
        say('facts', steps=sum(state.buckets.values()), battery=state.battery, brightness=state.brightness,
            behind=round(time.time() - state.clock.now()), offset=state.clock.offset, platform=state.platform,
            automatic=state.automatic, language=state.language, automatic_language=state.automatic_language,
            refused=state.refused, today=state.today().steps)


async def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--hci', default='tcp-client:127.0.0.1:6402', help='the controller, as Bumble names it')
    parser.add_argument('--name', default='Janus e2e')
    parser.add_argument('--address', default='C4:4A:4E:55:53:01', help='static random')
    parser.add_argument('--keys', required=True, help='the file for the bonds')
    parser.add_argument('--days', type=int, default=3, help='of history')
    parser.add_argument('--major', type=int, default=jcp.MAJOR, help='protocol version to pretend')
    watch = Watch(parser.parse_args())
    await watch.start()
    reader = asyncio.StreamReader()
    await asyncio.get_running_loop().connect_read_pipe(
        lambda: asyncio.StreamReaderProtocol(reader), sys.stdin)
    while line := await reader.readline():
        command = json.loads(line)
        await getattr(watch, 'do_' + command.pop('do'))(**command)


if __name__ == '__main__':
    asyncio.run(main())
