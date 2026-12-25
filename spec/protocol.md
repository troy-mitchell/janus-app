# Janus Companion Protocol

Version 1.0. This is the specification of the protocol between a JanusOS
watch and its companion app on a phone. It is complete on its own: a phone
app or a watch written from this document and the
[schemas](../../companion/proto/janus/companion/v1/) works with the other
side. How the firmware is built around it is in
[Companion link](companion.md).

"Must", "should" and "may" are used as in RFC 2119. All integers outside
protobuf messages are little endian. Sizes are in bytes.

## Contents

1. [Goals](#goals)
2. [Layers](#layers)
3. [Bluetooth binding](#bluetooth-binding)
4. [Security](#security)
5. [Packets](#packets)
6. [Messages](#messages)
7. [Session](#session)
8. [Services](#services)
9. [Change the protocol](#change-the-protocol)
10. [Conformance](#conformance)

## Goals

- **One link, many features.** Time, health data, settings and what comes
  later share one connection and one set of rules. A new feature is a new
  service number with its own schema file. Nothing below it changes.
- **Old and new work together.** Each side says what it has. Neither works
  out what the other can do from a version number or a model name.
- **Either side may ask.** The watch rings the phone the same way as the phone
  sets the time.
- **Cheap when idle.** Nothing is sent on a timer. The phone chooses which
  changes it wants to hear of, and how often at most.
- **Small enough for a watch.** Every buffer has a limit that is known before
  the first message. No layer needs a heap.
- **Independent of Bluetooth.** Packets need an ordered, reliable pipe with a
  known packet size. Tests run them over a socket.

## Layers

```mermaid
flowchart TB
    S["Services: time, activity, settings, ..."]
    M["Messages: request, response, event"]
    P["Packets: fragments, flow control"]
    T["Transport: Bluetooth GATT, or a socket in tests"]
    S --> M --> P --> T
```

| Layer | Adds | Unit |
| --- | --- | --- |
| Service | Meaning. One protobuf message per method and direction | Payload |
| Message | Who is asked for what, and which answer belongs to which question | 8-byte header and a payload |
| Packet | Cuts messages to the transport's size, interleaves urgent and bulk ones, stops a fast sender | 2-byte header and a fragment |
| Transport | Order, reliability, encryption, identity | One write or notification |

## Bluetooth binding

The watch is the peripheral and GATT server. The phone is the central.

### Advertising

A watch that accepts a companion advertises connectable, undirected, legacy
advertisements. The scan response has the companion service's 128-bit UUID.
The name follows it as far as it fits: 11 bytes at most.

A phone must look for the service UUID, never for the name or the address
alone. The same address may belong to the watch's boot manager, which has no
companion service. A phone that connects by address without having seen
the UUID would start pairing with a program that cannot pair.

### Service

| Attribute | UUID | Properties | Access |
| --- | --- | --- | --- |
| Companion service | `4a430001-5a1e-4f7b-9d2c-6b0f3e8a71d5` | Primary | |
| Info | `4a430002-5a1e-4f7b-9d2c-6b0f3e8a71d5` | Read | Open |
| Inbox, phone to watch | `4a430003-5a1e-4f7b-9d2c-6b0f3e8a71d5` | Write without response, write | Encrypted and authenticated |
| Outbox, watch to phone | `4a430004-5a1e-4f7b-9d2c-6b0f3e8a71d5` | Notify | Descriptor writes encrypted and authenticated |

`4a430005` to `4a4300ff` on the same base are reserved for this protocol.

Info lets a phone decide before it pairs. It is 4 bytes, and a later version
may append more, which a reader ignores:

| Offset | Size | Field |
| --- | --- | --- |
| 0 | 1 | Protocol major version |
| 1 | 1 | Protocol minor version |
| 2 | 1 | Flags. Bit 0: the watch already knows at least one phone. The rest is 0 |
| 3 | 1 | 0 |

One write to Inbox and one notification of Outbox each carry exactly one
[packet](#packets). A packet is at most the ATT MTU less 3. The phone should ask
for the largest MTU it supports before it subscribes. Both sides must work with
an MTU of 23. A packet size learned later applies from the next packet on.

### Connect

```mermaid
sequenceDiagram
    participant P as Phone
    participant W as Watch
    P->>W: Scan for the service UUID, connect
    P->>W: Exchange MTU, discover services
    P->>W: Read Info
    P->>W: Subscribe to Outbox
    W-->>P: Insufficient authentication (first time)
    P->>W: Pair, compare the number on both screens
    P->>W: Subscribe to Outbox
    P->>W: Hello request
    W->>P: Hello response
```

The session begins with the subscription and ends with it or with the
connection. Nothing of it survives. The phone must send
[Hello](#hello) within 20 s of connecting, or the watch disconnects. The time a
pairing takes does not count: the 20 s begin again after it.

A watch talks to one phone at a time and stops advertising meanwhile. The app
should let its user disconnect, so that another client can reach the watch.

### Connection parameters

The watch asks for the connection parameters it needs: short intervals while
data moves, long ones with peripheral latency while it does not. The phone
should accept them and should not ask for its own.

## Security

The link has the security of Bluetooth LE Secure Connections. The protocol
adds no encryption of its own.

- Pairing must use LE Secure Connections with numeric comparison. Legacy
  pairing and Just Works must be refused. The watch shows six digits and pairs
  only after its user has confirmed them on the watch. The phone's user does
  the same on the phone.
- Both sides must bond. A later connection is encrypted with the stored key
  without asking anybody.
- The watch gives up a pairing 29 s after it showed the number. It refuses
  a new one for 3 s after the last one ended.
- Inbox and the Outbox descriptor must reject access below an encrypted,
  authenticated link. The watch must also check the security level of the
  connection when a session starts.
- A watch that knows a phone still lets another one pair. Its user has to
  confirm on the watch each time, and can refuse there.
- To forget a phone, the watch closes the session with `FORGOTTEN`, deletes the
  bond and disconnects. A phone that was away finds its key refused instead. It
  must tell its user to pair again, and must not delete its health data for that.

| Threat | What protects |
| --- | --- |
| Someone records the radio | Elliptic curve key agreement and AES-CCM encryption |
| Someone sits between phone and watch while they pair | The two users' comparison of the six digits |
| A stranger nearby connects to the watch | No access without a bond. A bond needs a confirmation on the watch |
| A stranger sends packets that make no sense | Every length is checked before use. The first violation closes the session |
| The phone is lost | "Forget phone" on the watch |

What anybody nearby can see: that a JanusOS watch is there, the advertised name,
the protocol version, and whether it knows a phone.

## Packets

Every packet starts with two bytes:

| Offset | Size | Field |
| --- | --- | --- |
| 0 | 1 | Control: kind in bits 7 to 6, START in bit 5, END in bit 4, channel in bits 3 to 0 |
| 1 | 1 | Sequence number |
| 2 | rest | Payload of the kind |

| Kind | Name | Payload |
| --- | --- | --- |
| 0 | DATA | A fragment of a message |
| 1 | CREDIT | 1 byte, the window |
| 2 | CLOSE | 1 byte, the [reason](#close) |
| 3 | Reserved | A receiver closes the session with `PROTOCOL` |

CREDIT and CLOSE have START, END and the channel at 0. More bytes than the
payload has now are ignored, for a later version.

### Fragments

A message is sent as one or more DATA packets on one channel. The first one has
START and its payload begins with the length of the whole message, 4 bytes.
The last one has END. A message that fits one packet has both.

- The fragments of a message are in order on its channel. A second message on
  the same channel starts after the END of the first.
- Fragments of messages on different channels may alternate.
- A START payload may have no message bytes after the length. Any other
  fragment has at least one byte.
- The fragments must add up to the length exactly at END.
- A receiver must refuse a length above the message size it announced as soon
  as it reads it.

Channels are priorities:

| Channel | Use |
| --- | --- |
| 0 | Everything a user waits for: session, requests, responses, events |
| 1 | Long transfers, such as pages of history or files |
| 2 to 15 | Reserved. A receiver closes the session with `PROTOCOL` |

For each packet the sender takes the lowest channel that has something to send.
A response goes on the channel of its request.

### Sequence numbers and credit

DATA packets are numbered in each direction, across channels, from 0 and
modulo 256. The transport is reliable, so a gap means that a receiver lost data
it had taken over. The session must then be closed with `SEQUENCE`.

A sender may have at most *window* DATA packets on their way. The window is
that of the receiver: 4 until [Hello](#hello) and the announced one after,
from 1 to 127. The receiver returns credit once it has *finished* with packets,
not as they arrive, so that a slow consumer slows the sender down:

- CREDIT's sequence number is that of the last DATA packet finished with. It
  covers all before it. Its payload is the current window, which may change at
  any time.
- *On their way* are the DATA packets sent after the last one credited.
- The receiver must send CREDIT when at least half of the window, rounded up,
  is finished with and not credited yet. It may send it earlier.
- CREDIT and CLOSE are not numbered and never wait for credit.
- The packet named must be one of those on their way or the last one credited
  before. Anything else closes the session with `SEQUENCE`. One that covers
  nothing new is not an error.

Example with a window of 4: a sender that has sent 0 to 3 waits. CREDIT with
number 1 lets it send 4 and 5.

### Close

Either side may end the session with CLOSE and then disconnects, or closes the
socket. The other side sends nothing back. Loss of the connection without a
CLOSE is normal and not an error.

| Reason | Name | Meaning |
| --- | --- | --- |
| 0 | `DONE` | The app or the watch ends the session on purpose |
| 1 | `PROTOCOL` | A malformed packet or header |
| 2 | `SEQUENCE` | A missing packet or an impossible credit |
| 3 | `TOO_LONG` | A message above the announced size |
| 4 | `VERSION` | No common major version |
| 5 | `NO_HELLO` | No Hello in time |
| 6 | `SECURITY` | The link is not encrypted and authenticated |
| 7 | `FORGOTTEN` | The watch no longer knows this phone, as either user wanted |
| 8 | `RESTART` | The watch restarts and will be back |
| 9 | `OVERLOAD` | The receiver ran out of a resource |

A side treats an unknown reason as `DONE`. A phone may connect again after any
reason but `VERSION`, `SECURITY` and `FORGOTTEN`, which need its user. It must
wait longer from one failure to the next: 1 s at first, twice as long each time,
at most 5 min, and 1 s again after a session that lasted a minute.

## Messages

A message is an 8-byte header and a payload:

| Offset | Size | Field |
| --- | --- | --- |
| 0 | 1 | Kind: 0 request, 1 response, 2 event |
| 1 | 1 | [Status](#status) of a response. 0 in the others |
| 2 | 2 | Service |
| 4 | 2 | Method, or the event's number |
| 6 | 2 | Request number. 0 in an event |
| 8 | rest | Payload, one protobuf message (proto3). Empty if all its fields are at their defaults |

- A request gets exactly one response, with the same service, method and
  request number. The asking side picks the number. It is not 0 and not one that
  still waits, or it gets `INVALID`. The two directions have separate numbers.
- Responses may come in another order than the requests.
- A side must accept the number of waiting requests it announced in Hello. More
  than that get `BUSY`.
- The asking side gives up after 10 s, unless the method says otherwise. A
  response that nobody waits for is ignored.
- An event has no answer. One of an unknown service or number is ignored.
- An unknown kind is ignored. A message shorter than its header closes the
  session with `PROTOCOL`.
- The schemas give each text and list a longest length, in bytes of UTF-8 or in
  entries. A sender keeps to it and cuts a text between characters. A receiver
  may answer a longer one with `INVALID`.

### Status

| Value | Name | Meaning | Ask again? |
| --- | --- | --- | --- |
| 0 | `OK` | The payload is the response | |
| 1 | `UNKNOWN` | No such service or method | No |
| 2 | `INVALID` | The payload does not decode, or a value is out of range. Nothing was changed | No |
| 3 | `NOT_READY` | Before Hello, or the watch has no value yet | Later |
| 4 | `BUSY` | Too many requests, or the same thing is under way | Later |
| 5 | `TOO_LONG` | The response would be above the receiver's message size | With a smaller limit |
| 6 | `DENIED` | The other side's user or policy does not allow it | No |
| 7 | `FAILED` | It was tried and did not work, such as a storage error | Once |
| 8 | `NOT_FOUND` | The item asked for does not exist | No |

The payload of a response that is not `OK` is empty or an `ErrorDetail`, whose
text is for logs, never for a user. Take an unknown status as `FAILED`.

## Session

### Hello

`core.Hello` must be the first request. Until it is answered with `OK`, any
other request gets `NOT_READY` and the watch sends no event. Until then messages
are at most 1024 bytes in both directions and the window is 4.

| Field | Phone to watch | Watch to phone |
| --- | --- | --- |
| Version | The highest it speaks | The one for this session |
| `max_message` | Longest message it takes, header included, at least 1024 | Same |
| `window` | Its window, 1 to 127 | Same |
| `max_requests` | Requests it lets wait, at least 1 | Same |
| Who | Platform, phone name, app name and version | Model, firmware version, serial number, name |
| `services` | What the phone serves | What the watch serves |

The watch picks the major version. If it does not speak that of the phone, it
picks its own highest one. A phone that does not speak the answer closes with
`VERSION` and tells its user which side needs the update. The minor version
informs only.

`services` lists number, version and feature bits of each service that this side
answers requests for. A side must not send a request for a service that is not
listed. A [feature bit](#services) says that an optional part is there.

The new limits apply from the first message after Hello's response in both
directions. Packets that were on their way by then stay so until they are
credited. A receiver whose new window is smaller than 4 sends at once the CREDIT
that is due by it. Requests the phone sent before it had the whole response get
`NOT_READY` too, so it waits for that. A second Hello in a session gets `INVALID`.

### Subscribe

The watch sends events of a service only after the phone has asked for them with
`core.Subscribe`. Each call replaces the whole list. An entry names a service and
the shortest time between two events of the same number.

- When something changes sooner than that, the watch sends the latest value once
  the time is over. A state is never lost, only delayed. Events that are
  occurrences, not states, are not thinned out.
- A state marked "at once" is not delayed. It changes rarely, and a user waits
  for it.
- The watch may raise the time. It answers with the times it uses.
- After a new subscription, the watch sends the current value of each state of
  the service, once.

An app in the background should ask for less than one on the screen: each
event wakes both radios.

### Ping

`core.Ping` returns its data. Neither side needs it to keep the session. It is
there for an app that wants to know now whether the watch still answers.

## Services

| Number | Service | Served by | Status | Schema |
| --- | --- | --- | --- | --- |
| 0x0000 | [`core`](#core-0x0000) | Watch | Version 1 | [core.proto](../../companion/proto/janus/companion/v1/core.proto) |
| 0x0001 | [`device`](#device-0x0001) | Watch | Version 1 | [device.proto](../../companion/proto/janus/companion/v1/device.proto) |
| 0x0002 | [`time`](#time-0x0002) | Watch | Version 1 | [time.proto](../../companion/proto/janus/companion/v1/time.proto) |
| 0x0003 | [`activity`](#activity-0x0003) | Watch | Version 1 | [activity.proto](../../companion/proto/janus/companion/v1/activity.proto) |
| 0x0004 | [`settings`](#settings-0x0004) | Watch | Version 1 | [settings.proto](../../companion/proto/janus/companion/v1/settings.proto) |
| 0x0005 | [`phone`](#phone-0x0005) | Phone | Version 1 | [phone.proto](../../companion/proto/janus/companion/v1/phone.proto) |
| 0x0010 | [`notifications`](#planned-services) | Watch | Draft | [notifications.proto](../../companion/proto/janus/companion/draft/notifications.proto) |
| 0x0011 | [`media`](#planned-services) | Both | Draft | [media.proto](../../companion/proto/janus/companion/draft/media.proto) |
| 0x0012 | [`weather`](#planned-services) | Watch | Draft | [weather.proto](../../companion/proto/janus/companion/draft/weather.proto) |
| 0x0013 | `calendar` | Watch | Reserved | |
| 0x0014 | `alarms` | Watch | Reserved | |
| 0x0015 | `workouts` | Watch | Reserved | |
| 0x0020 | [`transfer`](#planned-services) | Both | Draft | [transfer.proto](../../companion/proto/janus/companion/draft/transfer.proto) |
| 0x0021 | `update` | Watch | Reserved | |
| 0x0022 | `packages` | Watch | Reserved | |
| 0x0023 | `app_messages` | Both | Reserved | |
| 0x0024 | `diagnostics` | Watch | Reserved | |
| 0x7000 to 0x7fff | Experiments | Any | Never in a release | |

Method numbers start at 1. Event numbers start at 0x8001. "P→W" is a request
from the phone, "W→P" one from the watch.

### `core` (0x0000)

| Number | Name | Direction | Request | Response |
| --- | --- | --- | --- | --- |
| 1 | `Hello` | P→W | `HelloRequest` | `HelloResponse` |
| 2 | `Subscribe` | P→W | `SubscribeRequest` | `SubscribeResponse` |
| 3 | `Ping` | Both | `Ping` | `Ping` |
| 4 | `Forget` | P→W | Empty | Empty |

`Forget` is the app's "unpair": the watch answers, closes with `FORGOTTEN`, deletes
the bond with this phone and disconnects. Other phones stay paired. The app then
removes the bond on its side.

`core` is always there and is not listed in `services`.

### `device` (0x0001)

| Number | Name | Direction | Request | Response |
| --- | --- | --- | --- | --- |
| 1 | `GetBattery` | P→W | Empty | `Battery` |
| 2 | `Locate` | P→W | `LocateRequest` | Empty |
| 0x8001 | `BatteryChanged` | Event, state | `Battery` | |
| 0x8002 | `LocateChanged` | Event, state, at once | `Locating` | |

`Battery.percent` is from 0 to 100. `external_power` is separate from `state`: a full
watch on its charger has both `FULL` and external power, and a charger that
stopped for heat has external power without `CHARGING`.

`Locate` has the watch draw attention, with its motor and its screen, for
`duration_s` seconds, at most 30. 0 stops it. A user of the watch who touches it
stops it as well. Feature bit 0: `Locate` is available.

`LocateChanged` says for how many more seconds the watch does so: when it begins,
when another `Locate` changes the time, and with 0 when it is over, because the
time is up or either user has stopped it. The app shows what the watch says and
does not count the time itself. When the session ends, the app no longer knows:
the watch goes on until its time is up.

### `time` (0x0002)

| Number | Name | Direction | Request | Response |
| --- | --- | --- | --- | --- |
| 1 | `Set` | P→W | `SetTimeRequest` | `SetTimeResponse` |
| 2 | `Get` | P→W | Empty | `Time` |

The phone should set the time after each Hello, when its zone or clock changes,
and once a day in a longer session. It takes the time just before it hands the
message to Bluetooth. No correction is made for the way: it is well under 100 ms.

The user decides whether the phone sets the time: `Settings.time.automatic`. While
it is off, `Set` changes neither clock nor zone and answers `DENIED`, also when it
is turned off while the watch works on an answer. The phone does not ask while it
knows that it is off, and asks at once when it hears that it is on again. It
need not read the settings before it asks after a Hello. A watch without the
setting always takes the time.

`unix_ms` is UTC. `zone` is the IANA name, such as `Asia/Shanghai`, so that the
watch changes to summer time by itself later. A watch that does not know the name
uses `utc_offset_min`, answers `zone_known = false`, and depends on the phone for
the next change of the offset. It does the same if it knows the name with another
offset at `unix_ms`, as with older tables than the phone's. `utc_offset_min` is that
at `unix_ms`, from −840 to 840. Years go from 2000 to 2099. A time outside gets
`INVALID`.

`correction_ms` says how far the watch's clock was moved: positive if it was
behind.

### `activity` (0x0003)

| Number | Name | Direction | Request | Response |
| --- | --- | --- | --- | --- |
| 1 | `GetToday` | P→W | Empty | `Today` |
| 2 | `ReadHistory` | P→W | `ReadHistoryRequest` | `ReadHistoryResponse` |
| 0x8001 | `TodayChanged` | Event, state | `Today` | |

`Today` is what the watch shows for its local day. A value the watch cannot
measure is absent. The app must then show nothing for it, not 0.

The watch keeps a history as *buckets* of 15 minutes. A bucket starts at a
multiple of 900 s of Unix time and says how many steps were counted in it. The
watch keeps at least 7 days. The phone keeps them for good.

`ReadHistory` returns buckets that start at or after `from`, the oldest first, at
most `limit` of them and as many as fit. The rules let the phone keep a complete
copy with one number of state per watch:

- A bucket in which nothing was counted is left out. `covered_until` says up to
  when the answer is complete: no bucket before it exists that was not sent.
- `more` says that there is more now. The phone goes on from `next`.
- When `more` is false, the phone keeps `next` and starts from it the next time.
  `next` is the start of the bucket that is still counting, which it gets again
  then, with its final value.
- The phone replaces a bucket it already has with the one received. Reading
  the same range twice therefore changes nothing.
- If `next` is below `from`, the watch's clock has gone back. The phone deletes the
  buckets it has from `next` on and goes on from there.
- `history_id` changes when the watch has lost its history. The phone then starts
  from 0. It keeps what it has.
- The watch answers `NOT_READY` until somebody has set its clock.
- `utc_offset_min` in a bucket is the watch's offset when it was counted. The
  phone uses it to give the bucket to a local day, also after a journey.

The phone should set the time before it reads the history. If the watch's clock
goes back, buckets that would then lie in the future are deleted. Requests should
go on channel 1.

### `settings` (0x0004)

| Number | Name | Direction | Request | Response |
| --- | --- | --- | --- | --- |
| 1 | `Get` | P→W | Empty | `GetSettingsResponse` |
| 2 | `Set` | P→W | `Settings` | `Settings` |
| 0x8001 | `Changed` | Event, state, at once | `Settings` | |

`Settings` is a tree of optional values. In `Set` only the values present change.
The watch checks them all first. If one is out of range, nothing changes and the
answer is `INVALID`. The response and the event have every value the watch has. A
value absent there is one this watch does not have. The app must then not
offer it.

The watch is the owner. Both sides can change a setting, and the last change
wins. The app shows what the watch says, not what it has asked for.

`time.automatic` is on for a phone that has just been paired. The watch turns it
on again when it forgets its phone, as nothing would set the clock otherwise.

`locale.automatic` says whose language the watch speaks. While it is on that is the
phone's, and the phone sees to it: it compares `locale.language` with its own
language once it has read the settings, when its own language changes and when it
hears that the setting is on again, and sets it if it is another one. Of the phone's
languages the first one counts. Its language is the one of `languages` whose `code` is
its language and script (`zh-hant`), else the one whose `code` is its language alone
(`zh`), else `en`, which every watch has.

| `Set` with | Means | While `automatic` is off |
| --- | --- | --- |
| `language` alone | The phone's language | Changes nothing and answers `DENIED` |
| `language`, `automatic = false` | The user has chosen this one | The same |
| `automatic = true`, with `language` or without | The watch goes by the phone from now on | The same |

A language chosen on the watch turns `automatic` off as well. Like `time.automatic` it
is on for a phone that has just been paired, and the watch turns it on again when it
forgets its phone. A language that came from that phone then gives way to the watch's
own default. A watch without the setting leaves its language to its user alone.

### `phone` (0x0005)

| Number | Name | Direction | Request | Response |
| --- | --- | --- | --- | --- |
| 1 | `Ring` | W→P | `RingRequest` | Empty |

`Ring` has the phone ring for `duration_s` seconds, at most 60, also when it is
silent if its system allows that. 0 stops it. A phone that may not make a sound
now answers `DENIED`.

### Planned services

These have a schema under `draft/` that is not compiled into a release and may
still change in any way. They are here because they shaped the layers below.

| Service | Idea | What it needs from the protocol |
| --- | --- | --- |
| `notifications` | The phone posts, updates and removes entries by a key. The watch sends back dismissals and the action chosen, with a reply text | Requests in both directions, long texts |
| `media` | The phone sends what plays as a state. The watch sends play, pause, next and volume | Frequent states, urgent requests during a transfer |
| `weather` | The phone sends a report with hours and days. The watch may ask for a new one | Watch-side requests |
| `transfer` | One side offers an object with a kind, size and SHA-256. The other reads it in chunks at its own pace and may go on after a lost connection | Channel 1, credit |
| `update`, `packages` | Firmware, apps, faces and languages as transfers, plus their installation | `transfer`, `DENIED` from the watch's user |
| `app_messages` | Messages between a watch app and its phone part, addressed by the app's name | Another party's payload, passed through |

## Change the protocol

- **A new field**: give it the next free number in its message, never a used one.
  A receiver ignores fields it does not know. The meaning of its absence must be
  what old senders meant.
- **A removed field**: mark number and name `reserved`.
- **A new enum value**: receivers take one they do not know as the enum's 0 value,
  which is always "unknown" or "unspecified".
- **A new method or event**: the next free number. The service's version goes up by
  one, and a table row says from which version on it exists.
- **An optional part**: a feature bit in the service's table.
- **An incompatible change of a service**: a new service number. Both can be served
  side by side.
- **An incompatible change of packets or message headers**: the major version.
  This should never be necessary.
- **Drafts** become services in one step: the schema moves to `v1/`, the table row
  gets its version, and the conformance vectors are added.

This document, the schemas and the vectors are one unit, maintained in the
JanusOS repository. The app has a copy, with a checksum its build verifies.

## Conformance

[`companion/vectors/`](../../companion/vectors/) has packets, messages and whole
sessions with their bytes in hexadecimal and what a receiver has to do with them.
[`tools/companion/jcp.py`](../../tools/companion/jcp.py) is a small reference
implementation that produces them. The firmware and the app both run every
vector in their tests.

An implementation must pass these checks:

| Area | Checks |
| --- | --- |
| Fragments | Packet sizes from 20 to 512, a message of exactly one packet, an empty payload, two channels alternating |
| Length | One byte too long and too short at END, a length above the limit refused at START |
| Order | A gap, a repeated number, END without START, START inside a message, the wrap from 255 to 0 |
| Credit | The sender stops at the window, goes on after CREDIT, a credit for the future, a window made smaller |
| Session | A request before Hello, a second Hello, limits before and after, an unknown major version |
| Messages | Unknown service, method, kind, status and event, a late response, too many requests |
| Payloads | Unknown fields and enum values, a string longer than the receiver keeps, bytes that do not decode |
| History | Pages, an empty history, a bucket that grows, a changed `history_id`, a clock set back |
