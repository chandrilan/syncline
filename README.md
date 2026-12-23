# Syncline

Reliable folder sync for Android, powered by [rclone](https://rclone.org).
Built for Nextcloud and WebDAV: upload, download or two-way, like the Nextcloud desktop client.

[![F-Droid repository](https://img.shields.io/badge/F--Droid-add%20repository-1976d2?style=for-the-badge&logo=fdroid&logoColor=white)](https://chandrilan.github.io/syncline/)
[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="28">](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/chandrilan/syncline)
[![Latest release](https://img.shields.io/github/v/release/chandrilan/syncline?style=for-the-badge&logo=github&label=APK)](https://github.com/chandrilan/syncline/releases/latest)

> **Status: pre-release.** The app has been written anew and is now being tried in daily use. Keep a backup of anything important.
> **Do not use the released version 0.1.0 with real data.** It is the old app: dry runs show nothing, one-way sync misses
> edits that keep the file size, and syncing an empty folder deletes everything on the other side. The new app has none of
> these bugs, and there is no release of it yet. See [docs/PLAN.md](docs/PLAN.md) (German) for progress and direction.

## Install

Scan the code with your phone to open the F-Droid repository, or use the [install page](https://chandrilan.github.io/syncline/).

<img src="https://chandrilan.github.io/syncline/qr.png" alt="QR code of the F-Droid repository" width="200">

## What it does

- **Three modes:** upload (phone to server), download (server to phone) and **two-way** with rclone bisync, where changes on either side are carried over. You choose whether deletions are carried over too
- Safety checks before every run: empty folders, too many deletions, missing storage access. Replaced and deleted files go to a backup folder
- A preview before the first run, conflicts side by side, a history of every file
- Shortly after a change, at an interval, daily or by hand, on Wi-Fi or while charging only
- Nextcloud with a login in the browser; WebDAV, SFTP, SMB, S3 and more with a form
- No account, no ads, no analytics

## What it does not do

Syncline is **not a file manager**. Browsing and previewing files is left to other apps.

## Build

You need JDK 17 or newer and the Android SDK. For an APK also Go (exact version in `rclone/go.mod`) and the NDK
(version in `gradle.properties`), because rclone is built from source.

```sh
./gradlew assembleDebug    # debug build
./gradlew lintDebug test   # lint and JVM tests
```

Release builds are made by CI from a `vX.Y.Z` tag, see [CONTRIBUTING.md](CONTRIBUTING.md).
Android 13 or newer (minSdk 33, targetSdk 37). The plan is in [docs/PLAN.md](docs/PLAN.md),
the per-release Android checklist in [docs/ANDROID-API-MATRIX.md](docs/ANDROID-API-MATRIX.md).

## Origin and credits

Syncline would not exist without the people before it. It is built on the work of
[Round Sync](https://github.com/newhinton/Round-Sync) (Felix Nüsse and contributors), which builds on
[RCX](https://github.com/x0b/rcx) (x0b), which builds on
[rcloneExplorer](https://github.com/patrykcoding/rcloneExplorer) (Patryk Kaczmarkiewicz).
The sync engine runs on [rclone](https://rclone.org) (Nick Craig-Wood and contributors).

Syncline started as a fork of Round Sync. Since then the app has been rewritten in Kotlin, with sync safety and automatic
tests first (see [docs/PLAN.md](docs/PLAN.md)). What it learned from the older apps lives on in its rules and tests.
The git history starts with a snapshot of Round Sync; the earlier commits and their authors are in the repositories linked above.

If you want a file explorer for rclone remotes, use Round Sync. Syncline only syncs.

## License

New code is [AGPL-3.0-or-later](LICENSE). Code inherited from earlier projects, which includes version 0.1.0, stays [GPL-3.0-or-later](LICENSES/GPL-3.0.txt) or MIT. Details are in [NOTICE](NOTICE); the older notices
are kept in [LICENSES/](LICENSES/). rclone is a trademark of its owner. Syncline is not an official rclone product.
