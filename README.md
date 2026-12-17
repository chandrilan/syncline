# Syncline

Reliable two-way folder sync for Android, powered by [rclone](https://rclone.org).
Built for Nextcloud and WebDAV.

> **Status: 0.1.x, pre-release.** The sync core is usable, the rest of the app is being rebuilt.
> See [docs/PLAN.md](docs/PLAN.md) for where this is going and [ROADMAP.md](ROADMAP.md) for what is open.

## What it does

- **Two-way sync** with rclone bisync: changes on either side are carried over, deletions included
- Safety checks before every run: empty-folder guard, delete limit, modification-time support, storage access
- Dry run, conflict rules, "reset state", clear error messages
- Schedules and triggers (Wi-Fi, charging)
- One-way sync, copy and move as well
- No account, no ads, no analytics

## What it does not do

Syncline is **not a file manager**. Browsing and previewing files is left to other apps.

## Name

A *syncline* is a trough-shaped rock fold in which layers from both sides meet in the middle.
That is what two-way sync does. See [docs/BRANDING.md](docs/BRANDING.md).

## Build

You need JDK 17, the Android SDK, the NDK from `gradle.properties` and Go (rclone is built from source).

```sh
./gradlew assembleDebug                                   # full debug build
./gradlew lintDebug testDebugUnitTest -x :rclone:buildAll # lint and JVM tests, no rclone build
```

Release builds are made by CI from a `vX.Y.Z` tag, see [CONTRIBUTING.md](CONTRIBUTING.md).
Android versions: minSdk 23, targetSdk 35, moving to 37. The plan is in [docs/PLAN.md](docs/PLAN.md),
the per-release Android checklist in [docs/ANDROID-API-MATRIX.md](docs/ANDROID-API-MATRIX.md).

## License and origin

GPL-3.0-or-later, see [LICENSE](LICENSE).

Syncline is a fork of [Round Sync](https://github.com/newhinton/Round-Sync) (Felix Nüsse),
which descends from [RCX](https://github.com/x0b/rcx) (x0b) and
[rcloneExplorer](https://github.com/patrykcoding/rcloneExplorer) (Patryk Kaczmarkiewicz).
Their notices are kept in [NOTICE](NOTICE) and [LICENSES/](LICENSES/).
rclone is a trademark of its owner. Syncline is not an official rclone product.
