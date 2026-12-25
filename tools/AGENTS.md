# Tools

Scripts that people and the [workflows](../.github/AGENTS.md) run alike. Each says at its top what it does and how
it is called.

| Script | Does |
| --- | --- |
| `sdk.sh` | Fetches the parts of the Android SDK, and has their versions |
| `emulator.sh` | Starts and stops the emulator for the tests, and saves its screen and log |
| `device-tests.sh` | Runs `app/src/androidTest` with packages that are built already |
| `spec.py` | Copies the protocol's specification and checks the copy |
| `docs.py` | Checks the links in all documents, and that each module has an `AGENTS.md` |
| [`e2e/`](e2e/AGENTS.md) | The app against a watch, end to end |
| `release/` | Everything between a tested package and a public one |

- Python has its own library only, except in `e2e/` and in `release/trial.py`, which uses that. Shell scripts are
  for calling programs. What decides something is Python and has tests.
- A script works from any directory and never needs GitHub.
- What a machine happens to have in another version is not used. `sdkmanager` and `avdmanager` are those of
  `sdk.sh programs`.

## release/

| Script | Does |
| --- | --- |
| `prepare.py` | Says whether the tree can be released, before anything is built |
| `key.py` | Makes a throw-away key. Has the names under which a key is handed over |
| `sign.py` | Signs a package that is built and tested, and writes the sums |
| `verify.py` | Reads the packages back and says everything that is wrong with them |
| `trial.py` | Uses the signed release in an emulator |
| `notes.py` | Writes the text of the release from the commits |
| `publish.sh` | Draft, upload, comparison, public |
| `release.py` | What they share: names, numbers, the SDK's tools |

- Stop with `release.Stop`, which says every reason found and what to do about it. The
  [guide](../docs/release.md#when-it-stops) lists them.
- A password or a key is never an argument of a command, never printed and never in a file that others may read.
  `test_passwords_are_in_no_command` looks for them.
- Let `verify.py` read the package itself, with the SDK's tools, and never trust what an earlier step meant to do.
- The permissions are in [`app/permissions.txt`](../app/permissions.txt) alone. The formula of the `versionCode` is here and
  in `app/build.gradle.kts`: change both, and `verify.py` finds out if you did not.
- `trial.py` knows the app by its English texts. Change it with them, and give a new page a step.

## Verification

`tools/release/test_release.py` is part of `./gradlew check`. It makes its own repositories, keys and packages
and needs git, a JDK and the Android SDK. After a change of `trial.py`, or of what the shrinker keeps, run the release
workflow with [act](../docs/testing.md#on-your-own-machine), or against a running emulator:

```sh
./gradlew assembleDebug assembleRelease -Pjanus.version=0.0.1
tools/release/sign.py --throw-away --debug app/build/outputs/apk/debug/app-debug.apk \
    app/build/outputs/apk/release/app-release-unsigned.apk
~/e2e/bin/python tools/release/trial.py --version 0.0.1
```
