# Releases

A release is a tag. Pushing `v0.0.1` starts the
[release workflow](../.github/workflows/release.yml), which runs every check of the
[continuous integration](testing.md#in-continuous-integration), signs the package that this run
has built, tries it in an emulator and publishes it on GitHub. The app comes from nowhere
else and does not update itself.

## The files

| File | What it is |
| --- | --- |
| `janus-v0.0.1.apk` | Janus. Shrunk, and signed with the owner's key. This is the one to install |
| `janus-v0.0.1-debug.apk` | Janus Debug, for work on the app: larger, slower, open to a debugger and to adb. Its id ends in `.debug`, so it is an app of its own beside Janus, with its own data |
| `SHA256SUMS` | The sums of both: `sha256sum --check SHA256SUMS` |

Only one of the two apps should be paired with a watch at a time.

`app/debug.keystore` signs every debug build, wherever it is made, so that each updates the last one.
It is in the repository with the passwords every debug key has, and protects nothing.
[verify.py](../tools/release/verify.py) refuses a release signed with it.

## The version

`janus.version.next` in [gradle.properties](../gradle.properties) is the number of the next release. It
is written there and nowhere else.

| Build | `versionName` | `versionCode` |
| --- | --- | --- |
| `./gradlew assembleRelease -Pjanus.version=0.0.1`, what the workflow does | `0.0.1` | `19` |
| Any other, at commit 1a2b3c4 | `0.0.1-1a2b3c4` | `10` |
| The same with changes that are not committed | `0.0.1-1a2b3c4-dirty` | `10` |
| A copy of the tree without git | `0.0.1-dev` | `10` |

`versionCode` is ((major × 1000 + minor) × 1000 + patch) × 10, and 9 more for a release. Android only
installs an equal or a higher one over an app, so a release updates every build made before it, and
never the other way round. A number therefore cannot be taken back or used twice. The largest is 199.999.999.

## The key

Android updates an app only with a package signed by the same key. Whoever has the key can
give out a Janus that phones take for yours.

- **Lost**, no phone that has Janus can be updated ever again. Everybody has to uninstall it and pair
  again, and loses the steps that the watch does not have any more.
- **In other hands**, somebody else can make an update. Take the releases down and say so.

Neither can be repaired by GitHub or by Google. Make the key once, on your own computer:

```sh
umask 077
mkdir janus-key && cd janus-key
keytool -genkeypair -keystore janus.p12 -storetype PKCS12 -alias janus \
  -keyalg RSA -keysize 4096 -validity 18250 -dname 'CN=Janus'
keytool -list -v -keystore janus.p12 -alias janus | grep SHA256:
```

keytool asks for a new password. Let a password manager make a long one, and do not put it into the
command. `CN=Janus` is in every package for all to read, so no name or address belongs there. The last line
prints the SHA-256 of the certificate. It is public, and by it everything here knows the key.

Then make two backups **before the first release**: `janus.p12` on two media in two places, such as an
encrypted stick at home and another elsewhere, and the password in the password manager and on paper, not
beside the file. Open one of them again with the `keytool -list` line above. GitHub is no backup: a secret can be
replaced there and never read.

### For signing on your own computer

`sign.py` takes the key from a file with one line for each value, which only you may read:

```sh
printf 'Password: '; IFS= read -rs password; echo
cat > release.key <<EOF
JANUS_ANDROID_KEYSTORE_BASE64=$(base64 -w0 janus.p12)
JANUS_ANDROID_KEYSTORE_PASSWORD=$password
JANUS_ANDROID_KEY_ALIAS=janus
JANUS_ANDROID_KEY_PASSWORD=$password
EOF
unset password; chmod 600 release.key
```

It contains the whole key. Keep it only while you need it, and never in the repository. The
same four names in the environment do as well.

## Once on GitHub

In the repository's settings:

1. **Environments**: make one named `release`. Under *Deployment branches and tags* allow the branch
   `main` and the tags `v*.*.*`, so that no other branch reaches the key. *Required reviewers* makes the
   run wait for your click before it signs.
2. In that environment, these secrets and one variable:

   | Name | Kind | Value |
   | --- | --- | --- |
   | `JANUS_ANDROID_KEYSTORE_BASE64` | Secret | What `base64 -w0 janus.p12` prints |
   | `JANUS_ANDROID_KEYSTORE_PASSWORD` | Secret | The password |
   | `JANUS_ANDROID_KEY_ALIAS` | Secret | `janus` |
   | `JANUS_ANDROID_KEY_PASSWORD` | Secret | The same password: a PKCS #12 file has only one |
   | `JANUS_ANDROID_CERT_SHA256` | Variable | The SHA-256 of the certificate, with or without colons |

3. **Rules** for the branch `main`: require the checks *Check and build* and *Tests on a device*.
4. **Rules** for the tags `v*`: only you may create, move or delete them.
5. **Actions**, *Workflow permissions*: read. The one job that publishes asks for more itself.

If your plan has no environments for a private repository, use the repository's own secrets
and variables under the same names. The rules for the tags then matter more.

## Make a release

1. See that `main` is what is to go out and that its last CI run passed. Read the subjects of the
   commits since the last release: they become the release's text.
2. Compare `janus.version.next` with the tag you are about to make. For another number change
   it in a commit first.
3. Rehearse: start the Release workflow by hand on `main`. It does everything up to the trial, with a
   key that is thrown away, and publishes nothing. Look at the pictures in the artifact `trial` and at the
   text on the page of the run. Do not install the package: only a throw-away key could update it.
   [act](testing.md#on-your-own-machine) does the same on your own computer.
4. Once before a first release, or after a change of the protocol, meet a real watch with the debug build.
5. Tag the commit and push the tag:

   ```sh
   git tag -a v0.0.1 -m 'Janus 0.0.1'
   git push origin v0.0.1
   ```

6. Follow the run. The release is a draft until all files are up and have the sums they were tried
   with. Then it becomes public.
7. Install `janus-v0.0.1.apk` from the page on your own phone, over the last release.
8. Raise `janus.version.next` and commit it. Until then a rehearsal stops, and the next development builds
   look older than the release.

## What each job stops

| Job | What it does | What it stops | Script |
| --- | --- | --- | --- |
| Prepare | Looks at the tag before anything is built | A tag of another form or number, not on `main`, or not higher than the last | [prepare.py](../tools/release/prepare.py) |
| CI | All of [ci.yml](../.github/workflows/ci.yml), with the version. It builds both packages, once | A failing test, a library without its licence, a permission that is not listed | |
| Sign | Signs that very package with `apksigner`, writes `SHA256SUMS`, reads all of it back | See below | [sign.py](../tools/release/sign.py), [verify.py](../tools/release/verify.py) |
| Try | Compares the files, installs both apps in an emulator, pairs with a watch in software and opens every page | A release that crashes or does not work once it is shrunk | [trial.py](../tools/release/trial.py) |
| Publish | Only for a tag: compares the files with those tried, makes the draft, compares again, makes it public | A file that is not the one tried | [publish.sh](../tools/release/publish.sh) |

`verify.py` lets nothing go out unless

- the release is signed, by the certificate registered in `JANUS_ANDROID_CERT_SHA256` and no other, and the
  debug build with `app/debug.keystore`;
- id, name, `versionName` and `versionCode` are right, and the release is not debuggable;
- each asks for the permissions in [permissions.txt](../app/permissions.txt), all and no others, and never for
  the network, even if that were in the list;
- `SHA256SUMS` fits, and there is no other file.

Gradle never sees the key. The release is built and tested without a signature, and signing adds one
without touching what is in the package.

## Sign a tested build again

If the wrong key was used, or the right one was not there yet, nothing has to be built or tested again. Take
`app-release-unsigned.apk` from the artifact `packages` of the run, kept for 14 days, or any signed
`janus-v0.0.1.apk`, whose content is the same:

```sh
tools/release/sign.py --key ~/janus-key/release.key --debug app-debug.apk app-release-unsigned.apk
tools/release/verify.py --version 0.0.1 --certificate '<SHA-256 of the certificate>'
```

The files are in `out/release/dist`. It needs Python 3.11, a JDK and the Android SDK's build tools, which
`tools/sdk.sh tools` fetches. Without `--debug` only the release is signed, and `verify.py` then misses the
debug build. A package signed with another key does not update the first one: on a phone
that has it, uninstall that first.

## When it stops

Nothing is public until the last step of the last job. A run that stopped leaves at most a draft, which
only the repository's members see.

| It says | What to do |
| --- | --- |
| `the tag is v0.0.2, and janus.version.next in gradle.properties 0.0.1` | The tag is wrong, or the number was not raised after the last release |
| `0.0.1 is not higher than the last release, v0.0.1` | Raise `janus.version.next`. A number is used once |
| `the commit ... is not on origin/main` | Merge it first |
| `the tree differs from its commit` | On your computer: commit, or use a clone. On GitHub a step has changed the tree |
| A test failed | The artifact `failed-check` has the reports and the pictures that differ, `failed-device` the screen and the log of the emulator |
| `The licences page is not that of this release` | A library came or went. Look at its licence and correct [list.json](../ui/screens/src/main/assets/licences/list.json) |
| `no key to sign with` | The secrets are missing, or the environment does not allow this tag |
| `apksigner: Failed to load signer`, `keystore password was incorrect` | The password, the alias or the file does not fit the others. Set all four again |
| `no certificate is registered` | `JANUS_ANDROID_CERT_SHA256` is empty |
| `is signed with ..., and the certificate registered is ...` | The key in the secrets is not the one registered. Find out which is right before you change either |
| `it is debuggable`, `it asks for ...` | Something crept into the build. Find the commit. A new permission is a decision, and goes into `app/permissions.txt` |
| `is not the file SHA256SUMS has the sum of`, `not the files that were tried` | A file has changed between two jobs. Do not publish by hand: run the workflow again, and find out why |
| `does not do what it should` | The artifact `trial` has pictures up to the failure, and the log what the watch heard. If the debug build does the same thing right, look at what shrinking removed |
| `what is on GitHub is not what was tried` | Run the job again. It deletes the draft and starts over |
| `is public already` | It went out. Make a new release for a change |
| A download failed, a job ran out of time | *Re-run failed jobs*, on the page of the run |

If the tree needs a repair, the tag has to move. That is fine while the release is not public: delete the tag
on GitHub and in your clone, and make it again on the repaired `main`. Never move the tag of a public release or
replace its files. Take the next number, and say in the text of the old one what is wrong with it.
