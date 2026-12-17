# Syncline

Reliable folder sync for Android, powered by [rclone](https://rclone.org).
Built for Nextcloud and WebDAV: upload, download or two-way, like the Nextcloud desktop client.

> **Status: 0.1.x, pre-release.** Upload and download are inherited from Round Sync. Two-way sync (bisync) is new
> and **experimental**: it has not yet proven itself on real devices, so keep a backup of anything important.
> The rest of the app is being rebuilt.
> See [docs/PLAN.md](docs/PLAN.md) for where this is going and [ROADMAP.md](ROADMAP.md) for what is open.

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

You need JDK 17, the Android SDK, the NDK from `gradle.properties` and Go (rclone is built from source).

```sh
./gradlew assembleDebug                                   # full debug build
./gradlew lintDebug testDebugUnitTest -x :rclone:buildAll # lint and JVM tests, no rclone build
```

Release builds are made by CI from a `vX.Y.Z` tag, see [CONTRIBUTING.md](CONTRIBUTING.md).
Android versions: minSdk 23, targetSdk 35, moving to 37. The plan is in [docs/PLAN.md](docs/PLAN.md),
the per-release Android checklist in [docs/ANDROID-API-MATRIX.md](docs/ANDROID-API-MATRIX.md).

## Origin and credits

Syncline would not exist without the people before it. It is built on the work of
[Round Sync](https://github.com/newhinton/Round-Sync) (Felix Nüsse and contributors), which builds on
[RCX](https://github.com/x0b/rcx) (x0b), which builds on
[rcloneExplorer](https://github.com/patrykcoding/rcloneExplorer) (Patryk Kaczmarkiewicz).
The sync engine runs on [rclone](https://rclone.org) (Nick Craig-Wood and contributors).

What comes from them: the Android integration of rclone, remote setup, tasks, triggers and schedules, one-way sync, and
`safdav`, which lets rclone reach Android's storage. Two-way sync (rclone bisync) is **not** from them: none of the earlier
projects supported it. It was added in the author's fork of Round Sync shortly before Syncline started and is still unproven
on real devices. What Syncline changes: the file explorer is
gone, the code is being rewritten step by step in Kotlin, and sync safety and automatic tests come first
(see [docs/PLAN.md](docs/PLAN.md)). The git history keeps the original commits and their authors.

If you want a file explorer for rclone remotes, use Round Sync. Syncline only syncs.

## License

GPL-3.0-or-later, see [LICENSE](LICENSE). The notices of all earlier projects are kept in
[NOTICE](NOTICE) and [LICENSES/](LICENSES/). rclone is a trademark of its owner.
Syncline is not an official rclone product.
