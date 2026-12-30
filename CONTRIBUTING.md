# Contributing

Thanks for helping. Syncline is a small project with one aim: folders that stay in sync, without
surprises. A file browser is out of scope.

## Before you start

- Open an issue for anything bigger than a fix, so we can agree on the direction.
- Read [docs/PLAN.md](docs/PLAN.md). Its principles decide what gets accepted.

## Build and check

```sh
./gradlew lintDebug test     # about a minute
./gradlew assembleDebug      # also builds rclone, needs Go and the NDK
```

A change is ready when lint reports no errors and the unit tests pass. CI runs the same commands.

## Rules for code

- New code is Kotlin. Do not add Java, AsyncTask, `LocalBroadcastManager` or `findViewById`.
- Logic that decides about user data (what is copied, what is deleted, when a run is refused) lives
  in code that runs on the JVM and has a unit test.
- No telemetry, no analytics, no network access except to the storage the user configured.
- Keep user-facing text in `res/values` (English) and `res/values-de` (German).

## Integration tests

They run the engine with a real rclone against Nextcloud, SFTP, SMB and S3 in containers. CI does this on every push. The random test and the tests on virtual phones
run at night, or when you start `nightly.yml` by hand.
Locally they need Docker and Go:

```sh
./gradlew :rclone:host
engine/src/integrationTest/servers/start.sh rclone/build/host/rclone /tmp/syncline-test.conf
SYNCLINE_RCLONE_CONF=/tmp/syncline-test.conf ./gradlew :engine:integrationTest
```

`SYNCLINE_SEED=<seed>` repeats a failed case of the random test, `SYNCLINE_MANY_FILES=10000` measures run times.

## License

Contributions to new code are accepted under AGPL-3.0-or-later. Changes to code ported from
earlier projects are accepted under that file's license. See [NOTICE](NOTICE).

## Commits and pull requests

- [Conventional Commits](https://www.conventionalcommits.org): `type(scope): what changes`, in English, imperative, at most
  72 characters. Types: `feat`, `fix`, `perf`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`, `revert`.
  Scopes: `engine`, `app`, `rclone`, or none. The reason goes in the body.
- One topic per commit, together with its test, texts and docs. A fix of behavior comes with a test that fails without it.
- One topic per pull request. Add a line to `CHANGELOG.md` for user-visible changes.
- Do not rewrite published history.

## Releases

Versions follow [Semantic Versioning](https://semver.org): `MAJOR.MINOR.PATCH`. New features raise MINOR, fixes only raise
PATCH, and from 1.0.0 on a change that forces users to act raises MAJOR. `versionCode` is derived from it.

Maintainers only:

1. CI is green for the commit to release, and so is `nightly.yml`, started by hand for it. Only that run tests on virtual
   phones.
2. Set `versionName` in `app/build.gradle.kts`.
3. In `CHANGELOG.md`, rename `Unreleased` to `<version> - <YYYY-MM-DD>` and start a new, empty `Unreleased`. The section
   becomes the release notes: one or two sentences on what matters most, then the lists. Known problems and what users
   have to do after the update come first.
4. Commit both as `chore: release <version>` and wait for CI. Then start `release.yml` by hand with "publish", which sets the
   tag `v<version>`, or push the tag yourself. If the owner does not want to wait for CI, "without_ci" skips that check.
5. CI builds, signs and publishes the release, then updates F-Droid. Nobody has to confirm it, so try the APK before the
   tag: `release.yml` started without "publish" builds the same signed one and keeps it as an artifact.

A published version is never replaced. If it is broken, release the next PATCH.

The signing key lives in the repository secrets `KEYSTORE_BASE64` (the keystore file, base64) and
`KEYSTORE_PASSWORD`. The key alias is `roundsync`; the key was created for the Round Sync fork and is
reused on purpose: an Android signing key is not tied to an application id. Without the secrets CI
still builds, but with a throwaway key and without creating a release.

To create a new key instead (only needed if the old one is lost or compromised):

```sh
keytool -genkeypair -v -keystore syncline.keystore -alias roundsync \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 syncline.keystore   # value for KEYSTORE_BASE64
```

Then update both secrets. If you pick another alias, change `KEY_ALIAS` in `release.yml`.

## GitHub Actions

Every action in `.github/workflows` is pinned to the full commit hash, with its version as a comment. CI refuses anything
else. To update one, look up the commit of the new version and change both:

```sh
git ls-remote --tags https://github.com/actions/checkout 'refs/tags/v4*'
```

If a tag has a second line ending in `^{}`, that line holds the commit.

## F-Droid repository

`.github/workflows/fdroid.yml` builds a small F-Droid repository from the latest release and publishes it
on GitHub Pages (`https://chandrilan.github.io/syncline/repo`). It runs after every release, or by hand.
It only contains the arm64-v8a APK of the latest release plus the texts and images from `fastlane/`.
The workflow also publishes the install page (template `fdroid/index.html`) and `qr.png`, which the README shows.
The page repeats the pre-release warning; remove it there and in the README once it no longer applies.

One-time setup (the repository key is the one that already signs the index of the old server repo):

```sh
gh api -X POST repos/chandrilan/syncline/pages -f build_type=workflow   # Pages source: GitHub Actions
ssh <server> 'base64 -w0 /opt/docker/fdroid/data/keystore.p12' | gh secret set FDROID_KEYSTORE_BASE64 -R chandrilan/syncline
ssh <server> 'cat /opt/docker/fdroid/data/config.yml' | gh secret set FDROID_CONFIG -R chandrilan/syncline
gh workflow run fdroid.yml -R chandrilan/syncline
```

The workflow replaces `repo_url` in `config.yml` with the Pages address and sets the name and description of the repository. Keeping the same key means the
fingerprint stays the same; devices only need the new address.
