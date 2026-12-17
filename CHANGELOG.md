# Changelog

Versioning: `MAJOR.MINOR.PATCH`. While the major version is 0, anything may change.
A release is the git tag `v<version>`; its notes are the matching section below.
New features raise MINOR, fixes only raise PATCH.

## 0.1.0

First release of Syncline, a fork of Round Sync that focuses on reliable two-way sync
(rclone bisync) with Nextcloud and WebDAV.

- New name and application id (`io.github.chandrilan.syncline`). It installs next to Round Sync
  and does not share its settings. Use "Import configuration" to bring your rclone config over.
- The file explorer is gone. Syncline syncs folders, it does not browse them.
- Removed the optional crash reporter and all telemetry code.
- Two-way sync: conflict rules, delete limit, dry run, reset, safety checks and clear error messages
  (carried over from the last Round Sync fork release).
- The About screen and README credit Round Sync, RCX and rcloneExplorer.
- rclone 1.76.1.
