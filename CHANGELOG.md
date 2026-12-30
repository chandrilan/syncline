# Changelog

The format follows [Keep a Changelog](https://keepachangelog.com), the versions follow [Semantic Versioning](https://semver.org).
While the major version is 0, anything may change.
A release is the git tag `v<version>`; its notes are the matching section below.

## Unreleased

## 0.8.2 - 2026-12-30

The history no longer hides a run that had to leave a file or folder out. Nothing to do after the update.

### Fixed

- A run that had to leave something out, because two names count as the same one, was hidden in the history as a run without
  changes. It now shows with a warning.
- Such a file or folder on the phone was said to stay in the cloud.

## 0.8.1 - 2026-12-29

A backup folder that you choose now appears in your cloud at once. Nothing to do after the update.

### Fixed

- The page of a sync did not say which backup folder is on the phone and which in the cloud. The cloud now comes first.
- A chosen backup folder now appears in your cloud at once, not only when a sync keeps something in it.
- When you chose the backup folder, folders named `Syncline-Backup` or `.syncline` were not listed, even ones you had just made.
  Choosing one now uses that folder, not another folder inside it.

## 0.8.0 - 2026-12-27

You can now choose where your cloud keeps deleted and overwritten files. After the update Syncline asks once and offers a
folder inside `Apps`; "Skip" leaves everything as it is.

### Added

- A backup folder in the cloud that you choose, under Storages. What was kept so far moves there.

### Changed

- New setups keep cloud backups in `Apps/Syncline-Backup` (or in `NextcloudApps`), without such a folder in `.syncline`.
- Folders named `Syncline-Backup` or `.syncline` are never synced.

## 0.7.3 - 2026-12-24

Syncline is easier to read with large type, on tablets and with the phone on its side. If connecting a Nextcloud still takes long, the
error report now says why. Nothing to do after the update.

### Changed

- When you connect a Nextcloud, Syncline no longer looks into your home network first. The error report says how long each step took.
- The connect page no longer talks about the home network. Android still asks for permission if the address is there.
- With a phone on its side, the headline of the start page scrolls along and leaves room for the folders.

### Fixed

- With very large type, the tabs, the time left and the choices of a sync were cut off or broken in the middle of a word.
- On a tablet, the lists of files were not in line with the rest of the page.
- Screen readers said "on" or "off" for parts of a page that open and close, and repeated the headline of the start page every minute.

## 0.7.2 - 2026-12-23

Connecting a Nextcloud at home is faster. If Android asks whether Syncline may reach devices in the home network, allow it.

### Changed

- Connecting a Nextcloud opens the browser sooner if the server cannot be reached over IPv6.

### Fixed

- On Android 17, Syncline now also asks for access to the home network if a server at home has a public IPv6 address. Without it, connecting took about ten seconds.

## 0.7.1 - 2026-12-23

Connecting a Nextcloud no longer hangs. Nothing to do after the update.

### Fixed

- Connecting a Nextcloud could hang for a long time, before the browser opened or after you came back from it, and only worked the second time.

## 0.7.0 - 2026-12-23

The first setup can be skipped, two-way syncs with a folder on an SD card now work, and Syncline names the files that could not be
transferred. Nothing to do after the update. 0.6.1 was never published, its changes are part of this version.

### Added

- The first setup can be skipped: "Set up later" leaves the welcome, the login of the first storage and the choice of the first folder.

### Changed

- If single files cannot be transferred, the run now names them at the top of its list of files.
- When a file name is too long for the phone, a file is too large for the SD card, or a file and a folder have the same name, Syncline says so and tells you what to do.
- Files that stay in the cloud because the phone already has one with almost the same name are now listed in the run.

### Fixed

- A two-way sync with a folder on an SD card could fail every time or copy the same files again and again, because many cards store times less exactly.
- Files on an SD card lost a dot at the end of their name, which Syncline took for a renamed file.

## 0.6.0 - 2026-12-23

Syncline can now test itself on your phone, and it watches whether your syncs run in time and really make both sides the same.
This is still a pre-release. Keep a backup of anything important.

If a sync of 0.5.0 failed because of a file name, start it again after the update. Your syncs and settings stay as they are.

If you have renamed files by changing only upper and lower case, look into the backup folder (`.syncline-backup`): 0.5.0 may have
moved them there.

### Added

- A self-test in the settings. It tries out syncing on your phone and with your storage, using throwaway files only.
- Syncline checks itself: once a day it compares both sides after a sync, and it tells you when a schedule started late and why.

### Changed

- The backup folder no longer grows forever. After a successful sync, Syncline deletes from it what is older than 90 days.
- The start page also shows how many files a running sync has transferred.
- When you remove a Nextcloud, its app password is deleted in your Nextcloud too.
- If Android forgets a planned sync, Syncline wakes up by itself and makes up for it, usually within 15 minutes.
- A form warns if others in the network could read the password, also for FTP.

### Fixed

- Renaming a file or folder so that only upper and lower case change, such as `photo.jpg` to `Photo.jpg`, no longer deletes it. Before,
  it disappeared from both sides and was left in the backup folder only.
- Two files in the cloud whose names differ only in case no longer overwrite each other. The phone has room for only one of
  them, so the other one stays in the cloud and is not synced.
- The progress of a running sync no longer jumps back and forth. It counts both directions as one and leaves out the
  trial that comes before some runs.
- Files with characters in their name that Android does not allow, such as `:` or `?`, no longer stop a sync. On the phone they get
  a similar character instead, in the cloud the name stays as it is.

### Security

- If Android loses the key that protects your logins, your syncs stay and Syncline asks you to log in again.
- Importing an rclone.conf or an export only brings storages. Settings that would start a program are left out.
- Syncline remembers the key of an SFTP server. If another server answers later, it does not get the password.

## 0.5.0 - 2026-12-23

Syncline has been written anew. This is a pre-release: it passes its tests on real servers and virtual phones, but has only
been in use on a real phone for a short time. Keep a backup of anything important.

After the update from 0.1.0:

- Your storages are still there. Only if you had protected them with a password, connect them again.
- **Set up your syncs again.** The old ones are not taken over. Your files stay where they are.
- Syncline now needs Android 13 or newer and a 64 bit device.

### Added

- A new interface, written from scratch. The start page answers one question: is everything safe? It takes its colors
  from the wallpaper, or the blue of the icon if you prefer.
- Connect a Nextcloud by logging in with the browser. Syncline gets an app password of its own and never sees yours.
- Connect WebDAV, SFTP, SMB and S3 with a form, and everything else that rclone reaches with a login. Those others are untested.
- Set up a sync in three steps. Before the first run you always see what would happen.
- Every problem comes with an explanation and a way out.
- Files that a sync deletes or replaces go to a backup folder. While it is on, up to five deletions need no confirmation.
- Conflicts: look at both versions side by side, open them in other apps, keep one or both.
- History of all runs with every file, the exact rclone command and its log.
- An error report as a file, with all names, servers and passwords replaced. The app itself never sends anything.
- Export and import of the whole setup, protected by a password, and import of an rclone.conf.
- Pause a sync, or let one start after another.
- Live progress in the notification, with a stop button.
- The start page shows how far a sync is, how long it will take and which file is moving where.
- Hold a folder on the start page to sync, pause, change or delete it.
- Filters are put together from sentences. The patterns of rclone are still there for those who want them.
- Choosing a folder also shows the files in it.
- A widget and a tile for the quick settings.

### Changed

- The code of the rewritten app is licensed under AGPL-3.0-or-later. Inherited code, including 0.1.x, stays GPL-3.0-or-later or MIT.

### Fixed

- An empty folder no longer deletes everything on the other side. Syncline stops and asks.
- The preview shows what would happen. In 0.1.0 it stayed empty.
- One-way syncs notice edits that keep the size of a file.
- A new version of a file is no longer left out if Nextcloud reports an error although it moved the old one to the backup folder.

### Security

- Logins are stored encrypted, with a key that never leaves the phone.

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
