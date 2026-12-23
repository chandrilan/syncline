# Googles Qualitätsliste

Quelle: [Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality), abgerufen am 23.12.2026.
☑ erfüllt, ◐ zum Teil belegt, was fehlt, steht dabei, – bewusst anders oder betrifft uns nicht.

Mit „Bildertests“ sind `HomePicturesTest` und `PagePicturesTest` gemeint. Bei jedem Bild prüft Googles Accessibility Test Framework
zusätzlich Namen für Vorleseprogramme, Größe der Tippflächen und Kontrast.

## Bedienung und Aussehen

| ID | Status | Nachweis oder Grund |
|---|:-:|---|
| Consistent_UX | ◐ | Bildertests auf Handy-, `AppTest` auf Tablet-Breite. Es fehlt ein Blick auf ein echtes Gerät |
| App_Switcher, Sleep_Resume, Lock_Resume, State_Preservation | ◐ | Eingaben und Seite liegen in `rememberSaveable`, `StartTest` baut die Oberfläche neu auf. Passwörter werden absichtlich nicht gemerkt. Es fehlt der Versuch auf einem Handy |
| Display_State_Parity, Fullscreen_Display, Orientation_Transitions | ◐ | Keine Sperren im Manifest, alle Seiten rollen. Tablet-Breite in `AppTest`. Es fehlt schnelles Drehen und Falten |
| Graphic_Quality | ☑ | Alle Symbole sind Vektoren oder gezeichnet |
| Line_Length | ☑ | Text wird höchstens 600 dp breit, rund 75 Zeichen (`ContentWidth` in `Page.kt`) |
| Theme_Support | ☑ | Bildertests hell, dunkel und mit Systemfarben. Es gibt keine WebView |
| Back_Button_Nav, Back_Gesture_Nav | ◐ | Zurück läuft nur über `BackHandler`. `AppTest` benutzt den Pfeil oben. Es fehlt die Geste auf einem Handy |
| Notification_Quality | ☑ | Drei Kanäle, leise bei Erfolg, laut bei Problemen, jedes nur einmal (`BackgroundTest`). Keine Werbung |
| Touch_Target_Size, Visual_Contrast, Content_Description | ☑ | Bildertests. Ausnahmen stehen begründet in `Pictures.kt`. Ob sich die App mit TalkBack gut bedienen lässt, sagt das nicht |
| System_Sharesheet | ☑ | Der Fehlerbericht wird über `Intent.createChooser` geteilt |
| Conversation_Quality, Audio_*, Video_* | – | Keine Nachrichten, kein Ton, kein Video |

## Leistung und Stabilität

| ID | Status | Nachweis oder Grund |
|---|:-:|---|
| Background_Service_Optimization, Power_Management | ☑ | Nur WorkManager und vom Nutzer gestartete Übertragungen. `scenario.sh` prüft Netz, WLAN, Laden, Zeitlimit und Tiefschlaf |
| App_Startup_Time, Rendering_Performance | ◐ | Nicht gemessen, ein virtuelles Handy ohne Grafikkarte sagt dazu nichts |
| StrictMode_Compliance, Non_SDK_Interfaces | ☑ | `StartTest` lässt StrictMode beim Start mitlaufen und sucht versteckte Schnittstellen. Auf Android 13, 17 und der Beta von 18 ohne Fund im eigenen Code ([Handylauf 51273662464](https://github.com/chandrilan/syncline/actions/runs/51273662464)) |
| Stability_ANR | ☑ | `SafetyNetTest` stellt den einzigen bekannten Hänger nach. Berichte aus dem Play Store gibt es nicht |
| Android_Platform_Compatibility, Target_SDK_Version, Compile_SDK_Version | ☑ | Ziel und Bau mit API 37, Tests nachts auf Android 13 bis 17 |
| SDK_Maintenance | ☑ | Keine Dienste von Google, alle Versionen fest in `libs.versions.toml` |
| Production_Build_Quality | ☑ | Testhilfen stehen nur unter `debugImplementation` und `src/debug` |

## Sicherheit und Daten

| ID | Status | Nachweis oder Grund |
|---|:-:|---|
| Minimize_Permissions, Sensitive_Permissions | ☑ | Jede Berechtigung im Manifest ist begründet. Zugriff auf alle Dateien braucht rclone |
| Runtime_Permissions, Permission_Rationale | ☑ | Gefragt wird erst auf einen Tipp hin, mit Erklärung |
| Graceful_Degradation | ☑ | Ohne Zugriff auf Dateien hält der Lauf an und erklärt es. Ohne Benachrichtigungen läuft alles weiter (`scenario.sh`, [Handylauf 51273662464](https://github.com/chandrilan/syncline/actions/runs/51273662464)) |
| Sensitive_Data_Storage | ☑ | Zugangsdaten verschlüsselt im App-Speicher (`ConfigStoreTest`) |
| Sensitive_Data_Logging | ☑ | Die App schreibt nichts ins Systemprotokoll. Protokolle der Läufe enthalten Dateinamen und bleiben im App-Speicher, der Fehlerbericht ist geschwärzt (`ReportTest`) |
| Hardware_IDs | ☑ | Keine |
| App_Data_Backup, App_Logins_Restoration | – | Absichtlich aus: Zugangsdaten sollen das Handy nicht verlassen, und ein alter Sync-Stand auf einem neuen Handy wäre gefährlich. Dafür gibt es Export und Import |
| Autofill_Hints | ☑ | Benutzername und Passwort sind für Passwortmanager gekennzeichnet (`ConnectScreens.kt`) |
| Credential_Manager, Biometric_Authentication | – | Syncline hat kein eigenes Konto |
| Component_Export, Component_Permissions, Component_Protection | ☑ | `exported` steht überall. Offen sind nur Startseite, Widget und Kachel, die Kachel nur für das System. Jeder `PendingIntent` ist unveränderbar |
| Network_Security_Traffic | – | HTTP geht im Heimnetz, die App warnt davor. Die Anmeldung bei Nextcloud verlangt HTTPS (`NextcloudLoginTest`) |
| Network_Security_Configuration | – | Der Standard von Android ist schon der strenge, siehe [Matrix](ANDROID-API-MATRIX.md) |
| Security_Provider_Initialization, WebView_* | – | Keine Google-Dienste, keine WebView |
| App_Bundles | ☑ | Nichts wird nachgeladen. Verteilt wird die APK, nicht über Google Play |
| Cryptographic_Algorithms | – | rclone gibt für seine Konfiguration XSalsa20 mit Poly1305 vor, das hat Android nicht. `ConfigCipher` ist gegen das veröffentlichte Beispiel und gegen rclone selbst getestet. Der Schlüssel dafür liegt mit AES-GCM im Keystore |
| Play_* | – | Syncline erscheint nicht bei Google Play |
