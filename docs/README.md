# Documents of Janus for Android

New here? Read the [README](../README.md) for what the app does and how to build it, then
[architecture](architecture.md) for its parts. Before you change something, read [AGENTS.md](../AGENTS.md) and
the one of the module.

## What to read for what

| You want to | Read first | Then |
| --- | --- | --- |
| Know why the app is built as it is | [Architecture](architecture.md) | The `AGENTS.md` of the module |
| Change what a user sees | [Design](design.md) | [`ui:screens`](../ui/screens/AGENTS.md), [`ui:glass`](../ui/glass/AGENTS.md) |
| Know what the app says to the watch, and when | [How the app uses the protocol](protocol.md) | The [specification](../spec/protocol.md) |
| Find out why a watch does not connect | [The life of a connection](architecture.md#the-life-of-a-connection) | [`core:watch`](../core/watch/AGENTS.md), [`platform:bluetooth`](../platform/bluetooth/AGENTS.md) |
| Test a change, with or without a device | [Testing](testing.md) | [`tools/e2e`](../tools/e2e/AGENTS.md) |
| Make a release | [Release](release.md) | [`tools`](../tools/AGENTS.md), [`.github`](../.github/AGENTS.md) |

## Guides

Each one names the files in their order, and ends with a check.

- [Add a setting of the watch](guides/adding-a-setting.md)
- [Add a screen](guides/adding-a-screen.md)
- [Support another kind of watch](guides/supporting-another-watch.md)
- [Change the colors](guides/changing-the-colors.md)

## Where a statement belongs

| Kind | Place |
| --- | --- |
| What is on the radio | The [specification](../spec/protocol.md), which belongs to JanusOS |
| Why the app is as it is, across modules | Here |
| Rules for changing one directory, and how to check | Its `AGENTS.md` |
| How something is used, its unit and its limit | KDoc in the code |

Say a thing once and link to it. A document describes the code as it is, and changes with it in the same commit.
`./gradlew check` runs [`tools/docs.py`](../tools/docs.py): every module and every directory with rules of its
own has an `AGENTS.md`, every link leads somewhere, and every file in here can be reached from this page. The
tables of tokens in the [design](design.md) are compared with the code, and its pictures and those of the
[README](../README.md) with what the app draws.
