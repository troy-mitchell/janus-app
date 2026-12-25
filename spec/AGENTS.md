# The copy of the specification

The [Janus Companion Protocol](protocol.md) as JanusOS defines it. All of it but this file is a copy, and nobody
edits it here: watch and app would no longer mean the same.

| Path | Is |
| --- | --- |
| `protocol.md` | The specification |
| `proto/janus/companion/v1` | The schemas that Wire compiles in `core:protocol` |
| `proto/janus/companion/draft` | Those of planned services. Nothing here compiles them |
| `vectors/` | [Conformance vectors](vectors/README.md), which the tests of `core:protocol` run |
| `SHA256SUMS` | The checksum of each file, and the commit of JanusOS they came from |

## Bring a new version

1. Change the specification in JanusOS, with its schemas and vectors, and commit it there. The commit is
   recorded here, so `pull` refuses a tree with open changes in those files.
2. `tools/spec.py pull <JanusOS>` replaces `protocol.md`, `proto` and `vectors`, and writes `SHA256SUMS`.
3. Follow it through the code: `FakeWatch` in [`testing:fakes`](../testing/fakes/AGENTS.md) first, then
   [`core:protocol`](../core/protocol/AGENTS.md), and so on as in
   [adding a setting](../docs/guides/adding-a-setting.md).
4. Copy `jcp.py` again if JanusOS has changed it: [`tools/e2e`](../tools/e2e/AGENTS.md).

- An unknown message, field or status is ignored on both sides, so a newer copy does no harm to an older watch.
  If it would, the specification is wrong. Change it there.
- A link in `protocol.md` that leads to a file of JanusOS leads nowhere here. That is known, and `tools/docs.py`
  does not look into copied files.

## Verification

`tools/spec.py check` compares every file with its checksum, and is part of `./gradlew check`. Then
`./gradlew :core:protocol:test` runs the vectors, and [end to end](../docs/testing.md#against-janusos) the
firmware itself.
