#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# A small reference implementation of the Janus Companion Protocol
# (docs/architecture/companion-protocol.md): packets, messages and the credit rules, without any
# transport. tools/companion/vectors.py makes the conformance vectors with it, and the tests that
# play the phone against the firmware in QEMU use it.
#
# It is written to be read beside the specification: every error it raises is a Close with the
# reason the specification names.

import collections
import enum
import struct

MAJOR = 1
MINOR = 0
HEADER = struct.Struct('<BBHHH')
FIRST_WINDOW = 4
FIRST_MAX_MESSAGE = 1024
CHANNELS = 2


class Packet(enum.IntEnum):
    DATA = 0
    CREDIT = 1
    CLOSE = 2


class Reason(enum.IntEnum):
    DONE = 0
    PROTOCOL = 1
    SEQUENCE = 2
    TOO_LONG = 3
    VERSION = 4
    NO_HELLO = 5
    SECURITY = 6
    FORGOTTEN = 7
    RESTART = 8
    OVERLOAD = 9


class Kind(enum.IntEnum):
    REQUEST = 0
    RESPONSE = 1
    EVENT = 2


class Status(enum.IntEnum):
    OK = 0
    UNKNOWN = 1
    INVALID = 2
    NOT_READY = 3
    BUSY = 4
    TOO_LONG = 5
    DENIED = 6
    FAILED = 7
    NOT_FOUND = 8


class Service(enum.IntEnum):
    CORE = 0x0000
    DEVICE = 0x0001
    TIME = 0x0002
    ACTIVITY = 0x0003
    SETTINGS = 0x0004
    PHONE = 0x0005


class Close(Exception):
    """The session ends: with the reason to send, or, if the peer sent it, the one received."""

    def __init__(self, reason, received=False):
        super().__init__(f'{reason!r}{" received" if received else ""}')
        self.reason = reason
        self.received = received


Message = collections.namedtuple('Message', 'kind status service method id payload')


def encode_message(m):
    return HEADER.pack(m.kind, m.status, m.service, m.method, m.id) + m.payload


def decode_message(data):
    if len(data) < HEADER.size:
        raise Close(Reason.PROTOCOL)
    return Message(*HEADER.unpack_from(data), data[HEADER.size:])


def control(kind, start=False, end=False, channel=0):
    return kind << 6 | start << 5 | end << 4 | channel


class Sender:
    """One direction's way out: messages queued by channel, packets as the window allows."""

    def __init__(self, packet_size):
        self.packet_size = packet_size
        self.window = FIRST_WINDOW
        self.max_message = FIRST_MAX_MESSAGE
        self.sent = 0       # packets sent, not modulo anything
        self.credited = 0   # of those, the ones credited
        self.queues = [collections.deque() for _ in range(CHANNELS)]

    def queue(self, message, channel=0):
        if len(message) > self.max_message:
            raise ValueError('longer than the other side takes')
        # What is left of the message, and whether its first fragment has gone
        self.queues[channel].append([struct.pack('<I', len(message)) + message, False])

    def packets(self):
        """The packets that may go now, the lowest channel first at each one."""
        while self.sent - self.credited < self.window:
            channel = next((c for c in range(CHANNELS) if self.queues[c]), None)
            if channel is None:
                return
            entry = self.queues[channel][0]
            rest, started = entry
            size = self.packet_size - 2
            fragment, entry[0] = rest[:size], rest[size:]
            entry[1] = True
            if not entry[0]:
                self.queues[channel].popleft()
            head = control(Packet.DATA, not started, not entry[0], channel)
            sequence = self.sent & 0xff
            self.sent += 1
            yield bytes((head, sequence)) + fragment

    def credit(self, sequence, window):
        if not 1 <= window <= 127:
            raise Close(Reason.PROTOCOL)
        # Which packet it names: among the last 256, the newest one that has this number
        named = self.sent - 1 - ((self.sent - 1 - sequence) & 0xff)
        if named < self.credited - 1:
            raise Close(Reason.SEQUENCE)
        self.credited = named + 1
        self.window = window


class Receiver:
    """The other direction's way in: messages out of packets, and the credit due for them."""

    def __init__(self):
        self.window = FIRST_WINDOW
        self.max_message = FIRST_MAX_MESSAGE
        self.next = 0
        self.uncredited = 0
        self.partial = [None] * CHANNELS

    def data(self, head, sequence, payload):
        """A DATA packet. Returns (channel, message) at its END, else None."""
        channel = head & 0x0f
        start, end = bool(head & 0x20), bool(head & 0x10)
        if channel >= CHANNELS:
            raise Close(Reason.PROTOCOL)
        if sequence != self.next & 0xff:
            raise Close(Reason.SEQUENCE)
        self.next += 1
        self.uncredited += 1
        if start:
            if self.partial[channel] is not None or len(payload) < 4:
                raise Close(Reason.PROTOCOL)
            (length,) = struct.unpack_from('<I', payload)
            if length > self.max_message:
                raise Close(Reason.TOO_LONG)
            self.partial[channel] = [length, bytearray()]
            payload = payload[4:]
        elif self.partial[channel] is None or not payload:
            raise Close(Reason.PROTOCOL)
        length, message = self.partial[channel]
        message += payload
        if len(message) > length or (end and len(message) != length):
            raise Close(Reason.PROTOCOL)
        if not end:
            return None
        self.partial[channel] = None
        return channel, bytes(message)

    def credit(self, force=False):
        """The CREDIT packet that is due once all that came has been dealt with, or None."""
        if self.uncredited < (1 if force else (self.window + 1) // 2):
            return None
        self.uncredited = 0
        return bytes((control(Packet.CREDIT), (self.next - 1) & 0xff, self.window))


class Endpoint:
    """Both directions of one session, for whoever owns the transport."""

    def __init__(self, packet_size, window=8, max_message=4096):
        self.out = Sender(packet_size)
        self.into = Receiver()
        self.local = (window, max_message)

    def limits(self, window, max_message):
        """
        Hello is answered: the peer's limits for what goes out, our own for what comes in. A window
        smaller than before may owe a credit: ask into.credit() after it.
        """
        self.out.window, self.out.max_message = window, max_message
        self.into.window, self.into.max_message = self.local

    def receive(self, packet):
        """Returns the message a packet completed, as (channel, bytes), or None."""
        if len(packet) < 2:
            raise Close(Reason.PROTOCOL)
        head, sequence, payload = packet[0], packet[1], packet[2:]
        kind = head >> 6
        if kind == Packet.DATA:
            return self.into.data(head, sequence, payload)
        if head & 0x3f or kind not in (Packet.CREDIT, Packet.CLOSE) or not payload:
            raise Close(Reason.PROTOCOL)
        if kind == Packet.CREDIT:
            self.out.credit(sequence, payload[0])
            return None
        reason = payload[0]
        raise Close(Reason(reason) if reason in Reason._value2member_map_ else Reason.DONE, True)


def close_packet(reason):
    return bytes((control(Packet.CLOSE), 0, reason))
