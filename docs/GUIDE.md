# Quick guide

[Auf Deutsch](ANLEITUNG.md)

Syncline keeps a folder on your phone and a folder in your cloud the same. Setting up the first one takes about five minutes.
Syncline is a pre-release: keep a second copy of anything important.

## The first sync

1. **Install** Syncline from the [install page](https://chandrilan.github.io/syncline/). You need Android 13 or newer.
2. **Allow access.** Syncline cannot work without "All files". Notifications tell you about problems. "Battery without limits"
   lets syncs start in time and finish large files.
3. **Connect a storage.** For Nextcloud, enter the address and log in with your browser. Syncline gets an app password of its own and
   never sees your real one. WebDAV, SFTP, SMB and S3 use a form.
4. **Tap +** and choose both folders, the direction and when it runs. "Back up the camera" fills in everything for photos.
5. **Look at the preview.** It shows what would happen and changes nothing. Tap "Start" if it is right.

## Which direction?

| | What it does | Good for |
|---|---|---|
| **Upload** | The phone is backed up to the cloud | Photos |
| **Download** | The cloud comes to the phone | Music, books |
| **Two-way** | Changes on either side reach the other, deletions included | Documents, notes |

With upload and download you choose whether deletions are carried over. If not, Syncline never deletes anything there.

## What the start page says

Every folder is a layer. While it syncs, it fills up. **Orange means: it is your turn.** Tap the layer, and Syncline says what is
wrong and offers buttons that solve it. Hold a layer for more, for example to pause it.

- **A lot would disappear:** more files would be deleted than your limit allows. Nothing has been deleted yet. Look at the files, then decide.
- **Files with two versions:** both sides changed the same file. Open both and keep one, or both.
- **Please log in again:** the server refused the login. Your syncs stay as they are.

## Get a file back

Two-way syncs always keep deleted and overwritten files for 90 days, the others if you leave the switch on. They lie in the folder
`.syncline-backup` at the very top of the phone's storage or of your cloud, on the side where the file was. The name starts with a dot, so your file app may hide it until you turn on
"show hidden files". In Nextcloud on the web, turn on "Show hidden files" in the settings of the Files app.

## If a sync does not start in time

- Android decides when exactly, some minutes later are normal.
- Look at Settings, "Battery without limits". Without it, Android may delay syncs for hours.
- By default syncs wait for Wi-Fi. You find that under "Edit", "Advanced".
- Settings, "Reliability" lists what started late and why. "Self-test" tries everything with throwaway files.

## If you need help

Settings, "Error report" writes one file with everything needed. Passwords, servers, folder and file names are blacked out. Read it before
you give it to anyone. Syncline never sends anything by itself.
