# Changelog

The format follows [Keep a Changelog](https://keepachangelog.com), the versions follow [Semantic Versioning](https://semver.org).
While the major version is 0, anything may change.
A release is the git tag `v<version>`; its notes are the matching section below.

## Unreleased

### Changed

- The code of the rewritten app is licensed under AGPL-3.0-or-later. Inherited code, including 0.1.x, stays GPL-3.0-or-later or MIT.

## 0.1.0 - 2026-12-17

First release of Syncline, a fork of Round Sync that aims at reliable two-way sync
(rclone bisync) with Nextcloud and WebDAV.

- New name and application id (`io.github.chandrilan.syncline`). It installs next to Round Sync
  and does not share its settings. Use "Import configuration" to bring your rclone config over.
- The file explorer is gone. Syncline syncs folders, it does not browse them.
- Removed the optional crash reporter and all telemetry code.
- Two-way sync (bisync) with conflict rules, delete limit, dry run, reset, safety checks and clear error messages.
  No earlier project had this; it was added in the author's Round Sync fork shortly before Syncline.
  **Experimental:** it has not been verified on real devices yet. Keep a backup of important data.
- Tapping a remote now starts a new sync task with that remote instead of showing a hint.
- The About screen and README credit Round Sync, RCX and rcloneExplorer.
- rclone 1.76.1.
