# Syncline

Reliable folder sync for Android, powered by [rclone](https://rclone.org).
Built for Nextcloud and WebDAV: upload, download or two-way, like the Nextcloud desktop client.

[![F-Droid repository](https://img.shields.io/badge/F--Droid-add%20repository-1976d2?style=for-the-badge&logo=fdroid&logoColor=white)](https://chandrilan.github.io/syncline/)
[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="28">](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/chandrilan/syncline)
[![Latest release](https://img.shields.io/github/v/release/chandrilan/syncline?style=for-the-badge&logo=github&label=APK)](https://github.com/chandrilan/syncline/releases/latest)

> **Status: 0.1.x, pre-release.** Upload and download are inherited from Round Sync. Two-way sync (bisync) is new
> and **experimental**: it has not yet proven itself on real devices, so keep a backup of anything important.
> The rest of the app is being rebuilt.
> **Do not use 0.1.0 with real data.** Known bugs: dry runs show nothing, one-way sync misses edits that keep the file
> size, and syncing an empty folder deletes everything on the other side. They are fixed in the rewrite, not in 0.1.x.
> See [docs/PLAN.md](docs/PLAN.md) (German) for progress and direction.

## Install

Scan the code with your phone to open the F-Droid repository, or use the [install page](https://chandrilan.github.io/syncline/).

<img src="https://chandrilan.github.io/syncline/qr.png" alt="QR code of the F-Droid repository" width="200">

## What it does

- **Three main modes:** upload (phone to server), download (server to phone) and **two-way** with rclone bisync, where changes on either side are carried over, deletions included
- Safety checks before every run: empty-folder guard, delete limit, modification-time support, storage access
- Dry run, conflict rules, "reset state", clear error messages
- Schedules and triggers (Wi-Fi, charging)
- Copy and move as well
- No account, no ads, no analytics

## What it does not do

Syncline is **not a file manager**. Browsing and previewing files is left to other apps.

## Build

You need JDK 17 or newer and the Android SDK. For an APK also Go (exact version in `rclone/go.mod`) and the NDK
(version in `gradle.properties`), because rclone is built from source.

```sh
./gradlew assembleDebug    # debug build of the new app
./gradlew lintDebug test   # lint and JVM tests
```

The new app is being built in `app/` and `engine/` and cannot sync yet. The released app is in `legacy/`, a
separate Gradle build that also needs Go and the NDK from `legacy/gradle.properties`.

Release builds are made by CI from a `vX.Y.Z` tag, see [CONTRIBUTING.md](CONTRIBUTING.md).
Android versions: 0.1.0 has minSdk 23 and targetSdk 35, the new app has minSdk 33 and targetSdk 37. The plan is in [docs/PLAN.md](docs/PLAN.md),
the per-release Android checklist in [docs/ANDROID-API-MATRIX.md](docs/ANDROID-API-MATRIX.md).

## Origin

Syncline runs on [rclone](https://rclone.org). It began as a fork of [Round Sync](https://github.com/newhinton/Round-Sync),
and 0.1.x still is one. The new app in `app/` and `engine/` is written from scratch. The earlier projects and their
authors are named in [NOTICE](NOTICE).

## License

New code is [AGPL-3.0-or-later](LICENSE). Code inherited from earlier projects, including the released app in
`legacy/`, stays [GPL-3.0-or-later](LICENSES/GPL-3.0.txt) or MIT. Details are in [NOTICE](NOTICE); the older notices
are kept in [LICENSES/](LICENSES/). rclone is a trademark of its owner. Syncline is not an official rclone product.
