# Project rules for Syncline

Syncline is a small Android app: reliable two-way folder sync (rclone bisync) for Nextcloud and WebDAV.
It is a fork of Round Sync, being rebuilt step by step. Read `docs/PLAN.md` before bigger changes.

## Principles
- Focus: sync. A small remote view (browse, open, open as, share, upload, move) is planned, built on the same
  `lsjson` list and one rclone abstraction. No streaming, no serving, no thumbnails, no password generator.
  Say no to features outside that.
- Data safety before features. Anything that decides about user data (copy, delete, refuse to run)
  lives in JVM-testable Kotlin with a unit test.
- No telemetry, no analytics, no crash reporting, no network access except the user's storage.
- Small, reversible steps. One topic per commit. Never rewrite published history.

## Code
- New code is Kotlin. Do not add Java, `AsyncTask`, `LocalBroadcastManager`, `onBackPressed` overrides
  or `findViewById`. Touching an old Java file is a reason to convert it, not to extend it.
- Package `io.github.chandrilan.syncline`, sub-packages lowercase. `io.github.x0b.safdav` keeps its name.
- Every `Rclone` call site you add goes through one abstraction, not `new Rclone(...)`.
- User-facing text: `res/values` (English) and `res/values-de` (German). Remove strings you stop using.
- Android behavior changes follow `docs/ANDROID-API-MATRIX.md`: a row per change, a decision, a proof.

## Check before every commit
```sh
./gradlew lintDebug testDebugUnitTest -x :rclone:buildAll
```
Lint must report 0 errors. Do not add a lint baseline. A full `./gradlew assembleDebug` needs Go and the NDK.

## Repository hygiene
- Commit messages in English, imperative, reason in the body. Push to `main` directly.
- Version: `versionName` in `app/build.gradle` is the single source. Release = tag `v<versionName>`,
  notes from `CHANGELOG.md`. Add a changelog line for every user-visible change.
- Do not commit keystores, passwords or `local.properties`.
- Keep `NOTICE` and `LICENSES/` intact. Do not name Nextcloud or rclone in the product name.
- Docs: `README.md`, `CHANGELOG.md`, `CONTRIBUTING.md`, `SECURITY.md` are English;
  `docs/PLAN.md`, `ROADMAP.md`, `docs/ANDROID-API-MATRIX.md` are German.
- Update the progress table in `docs/PLAN.md` when a phase moves.
- `STATUS.md` (German) is the owner's plain-language progress page. When a task on it starts, finishes or changes, update it
  in the same commit: task symbol, step heading and count, the overview at the top, date and version.
  Mark a task ✅ only when it is verified.
