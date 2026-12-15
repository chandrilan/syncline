# Changelog

Versioning: `MAJOR.MINOR.PATCH`. A release is the git tag `v<version>`; its notes are the matching section below.
New features raise MINOR, fixes only raise PATCH.

## 2.6.0

Two-way sync (rclone bisync) is now complete and safe to use. Unofficial fork, installs next to the original app.

### Two-way sync
- New task options: conflict resolution (none, newer, older, larger, smaller, Path 1, Path 2), what happens to the losing file, and a delete limit in percent.
- Dry run: shows what would be copied or deleted, changes nothing.
- Reset: rebuilds the sync state and merges both sides without deleting anything.
- "Run ignoring safety checks": runs once despite "too many deletes" or "all files changed".
- Clear error messages instead of raw rclone output: too many deletes, all files changed, empty Path 1 or Path 2, locked, reset needed.
- Pre-flight checks before every run: local folder exists and is writable, all-files access granted, remote supports modification times.
- Fixed: "Path 1 is empty" refusal after a first run with empty folders; the sync state is now rebuilt automatically.
- Fixed: Path 1 / Path 2 were swapped in the task menu (Path 1 = local, Path 2 = remote).
- Fixed: a failed rclone run was reported as success in some directions.
- Fixed: crashes in the sync worker (follow-up tasks, missing task, receiver cleanup).
- Only one run per task at a time; rclone is stopped gracefully when you cancel.

### Android compatibility
- Target SDK 35: edge-to-edge layout, expedited work with foreground notification, non-exported receivers.
- Native libraries aligned for 16 KB memory pages.

### Other
- rclone 1.76.1.
- Removed the built-in update checker; updates come from the F-Droid repo or GitHub releases.
- Updated AndroidX, Material and WorkManager.
