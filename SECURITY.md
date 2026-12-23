# Security policy

Please report vulnerabilities privately through GitHub:
**Security tab, "Report a vulnerability"** in this repository.
Do not open a public issue for a security problem.

This is a small community project without 24/7 operations or a formal security review.
There are no guarantees, and no fixed response time, but reports are taken seriously.

## Supported versions

Only the latest release.

## What counts as a security issue

Syncline holds the keys to your cloud storage and has broad access to local storage. Anything is a
security issue that

- gives unauthorized access to OAuth tokens, passwords or other secrets,
- allows unintended read or write access to cloud or local content,
- exposes app-private storage or lets other apps run code in Syncline.

The app relies on Android to protect its private directory. Rooted devices and devices with unpatched
platform vulnerabilities are not supported.

## Known limits

- The rclone configuration is encrypted with a key from the Android keystore. Version 0.1.0 stored it in plain text.
- The bundled rclone binary is built from source in CI from the version pinned in `rclone/go.mod`.
