# Developing Janus for Android

Janus is the companion app of watches that run JanusOS. Read this file and the
`AGENTS.md` of each module you change. The [architecture](docs/architecture.md)
says why the modules are what they are, and the [index of the documents](docs/README.md) what
else to read for what. If a rule and the code disagree, look at
the tests and the history before you change either.

## Find the owner

| Module | Owns | May see |
| --- | --- | --- |
| [`core:model`](core/model/) | What a watch is and does, and the interfaces between all others. No behavior | Nothing |
| [`core:protocol`](core/protocol/) | The Janus Companion Protocol: packets, messages, session, schemas | Nothing |
| [`core:watch`](core/watch/) | The life of a connection, the sync, the adapter from the protocol to the model | `model`, `protocol` |
| [`platform:bluetooth`](platform/bluetooth/) | Everything Android knows of Bluetooth | `model` |
| [`platform:storage`](platform/storage/) | The database and the preferences | `model` |
| [`ui:glass`](ui/glass/) | The design system: material, type, color, motion, controls, charts | Compose |
| [`ui:screens`](ui/screens/) | The screens and the way between them | `model`, `glass` |
| [`testing:fakes`](testing/fakes/) | A watch in memory that speaks the real protocol, and a watch center that plays one | `model`, `protocol` |
| [`app`](app/) | Puts it together: the process, the background service, permissions | All. `testing` only in a debug build |

Some directories have rules of their own as well: the four packages of [`ui:glass`](ui/glass/AGENTS.md),
[`spec`](spec/AGENTS.md), [`tools`](tools/AGENTS.md), [`tools/e2e`](tools/e2e/AGENTS.md) and
[`.github`](.github/AGENTS.md).

- `core` is plain Kotlin. An Android import there is a mistake in the design.
- Only `core:watch` sees both the protocol and the model. A screen never knows a
  service number, and the protocol never knows a screen.
- A module's public API is what others need. Everything else is `internal`.
- To support another kind of watch, implement `WatchDriver`. Do not add a
  condition on a model name anywhere. [The guide](docs/guides/supporting-another-watch.md) has the way.

## The protocol is not ours to change

[`spec/`](spec/) is a copy of the specification, the schemas and the conformance
vectors. The original is in the JanusOS repository, and a change starts there.
`tools/spec.py pull <JanusOS>` copies it and records its checksums, and
`tools/spec.py check` is part of `./gradlew check`. Never edit the copy: [`spec`](spec/AGENTS.md).

## Make the change

- For what comes again there is a [guide](docs/README.md#guides): a setting, a screen, another kind of
  watch, the colors.
- Design first. A new module, a new interface in `core:model` or a new kind of
  screen goes into `docs/` before the code.
- Handle what happens to a watch in daily life: away, out of battery, refused,
  in use by another client, half a message. None of it is an exception that
  reaches a screen.
- A value the watch does not have is absent on the screen. Never show 0, a guess or
  an example instead.
- Nothing polls. Work happens when the watch says something, the user does
  something, or the system tells us of a change.
- Every text is a resource in English and Chinese. No text assumes a length, a
  direction or a script. Format numbers, dates and units with the locale.
- Coroutines belong to a scope with an owner. No `GlobalScope`, no blocking
  call on the main thread, no `runBlocking` outside tests.
- Keep dependencies few and pinned in
  [`libs.versions.toml`](gradle/libs.versions.toml). Say in the commit why a new one
  is needed.
- Comments are in English and give the reason, the unit or the limit, not what the
  line says anyway.
- Health data, serial numbers and Bluetooth addresses never go into a log, a crash
  report or a test's fixture. The app has no network permission. Keep it so.
- `app/debug.keystore` is public and protects nothing: it lets each debug build update the last one. No other
  key ever comes into the repository. [Releases](docs/release.md) says how a version is made and signed.

## Verify and commit

Run what [testing](docs/testing.md) says for the modules you changed:

```sh
./gradlew check            # unit tests, screenshots, style, lint, documents, the copy of the specification
./gradlew assembleDebug
```

A change to what a user sees comes with new screenshots, looked at in light, dark
and large text. A change to the link or to the app's process is run
[end to end](docs/testing.md#end-to-end) in the emulator.

Commits are small and say why. The subject starts with the module, such as
`glass: bend light at the rim only`. Add a sign-off with `git commit -s`. Development
happens on `main`, which always builds and passes.

Documents are part of a change: this file, the module's `AGENTS.md`,
`docs/` and the [README](README.md) describe the code as it is after it. A new directory with
rules of its own gets an `AGENTS.md` and a line in `RULES` of [`tools/docs.py`](tools/docs.py), which
`check` runs.
