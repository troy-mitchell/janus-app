# Workflows

`workflows/ci.yml` checks a commit and builds the packages, `workflows/release.yml` gives out a tag with the
packages that the first has built. They say which job runs where, in what order and for how
long. What a job does is in Gradle and in the scripts of [tools](../tools/AGENTS.md), which run without GitHub.

- Keep logic out of the YAML. A step sets the environment and calls a script, so that a failure can
  be repeated on your own computer.
- Use only the actions of GitHub itself, few of them, each pinned to a commit hash with its version in a
  comment. An action used in two files is updated in both.
- Download nothing without a pinned version and a SHA-256: `tools/sdk.sh`, the Gradle wrapper and its own
  file in `gradle/wrapper`. Update `distributionSha256Sum` and `gradle-wrapper.jar.sha256` with
  Gradle, from the sums on its [release page](https://gradle.org/release-checksums/).
- Give every job a `timeout-minutes` and the least `permissions`. Only `publish` may write, and only `sign`
  sees the key, in one step and in a release only.
- Pass what an event or an input says to a script through `env`, never into its text.
- Build the packages once. Every later job takes the files of `packages`, and none calls Gradle.
- Hand files from job to job through `actions/handover`, which knows act's way as well. Hand their sum along as
  an output of the job, so that nobody can change both.
- Let publishing stay the last job and a draft until its files are compared.

## Verification

Run both workflows with `act.sh` ([how](../docs/testing.md#on-your-own-machine)), the release in a clone with
the tag in it, and look at what the last job lists. For a new check, spoil what it guards and see it stop.

act cannot show the checkout, for which it copies the tree, artifacts, GitHub's cache, the environment with its
secrets and rules, the permissions of the token, and the publishing itself. The tests of `publish.sh` use a
stand-in for `gh`. Say so in a change to one of them, and look at the first run on GitHub.

Review [Releases](../docs/release.md) and "In continuous integration" in [Testing](../docs/testing.md) with a
change here.
