# Android-Schnittstellen: vollständig statt geraten

Stand: 24.12.2026. Ergänzt `docs/PLAN.md`. Ziel: Für jede neue Android-Version lässt sich **belegen**, dass die App alle relevanten Änderungen und Schnittstellen berücksichtigt, nicht nur die, die uns zufällig auffallen.

## 1. Prinzip

„Vollständig“ heißt hier: **Jede Zeile der offiziellen Änderungsliste hat eine Entscheidung** (betrifft uns / betrifft uns nicht, mit Begründung) **und, wo sie uns betrifft, einen automatischen Nachweis** (Lint-Regel, Test oder Compat-Flag). Geraten wird nichts: Was nicht in einer offiziellen Quelle steht, wird im Emulator gemessen und als „offen“ geführt.

## 2. Die Quellen, die zusammen vollständig sind

| Quelle | Was sie liefert | Wie wir sie nutzen |
|---|---|---|
| **Zusammenfassung je Release** `…/about/versions/NN/summary` | Tabelle *aller* dokumentierten Funktionen und Verhaltensänderungen (Kategorie, „alle Apps“ oder „targetSdk NN+“) | Jede Tabellenzeile wird in Abschnitt 4 geführt. Das ist die Vollständigkeits-Liste. |
| **Verhaltensänderungen, alle Apps** `…/versions/NN/behavior-changes-all` | Gilt sofort, egal welches targetSdk | Zeile für Zeile bewerten |
| **Verhaltensänderungen, targetSdk NN** `…/versions/NN/behavior-changes-NN` | Gilt erst, wenn wir targetSdk anheben | Zeile für Zeile bewerten, vor dem Anheben |
| **Compat-Framework** (Doku `…/guide/app-compatibility/test-debug`, Referenz `…/versions/NN/reference/compat-framework-changes`) | Jede gated Änderung mit Change-ID, einzeln schaltbar per Entwickleroptionen oder `adb shell am compat`, Zustand per `adb shell dumpsys platform_compat` | CI-Lauf mit **allen Änderungen der nächsten Version erzwungen**, ohne targetSdk zu ändern (Doku: „Test targeted changes without actually changing the targetSdkVersion“) |
| **Android Lint** | Veraltete und neue APIs (`Deprecation`, `NewApi`, `InlinedApi`, `ObsoleteSdkInt` u. a.) gegen das `compileSdk` | `warningsAsErrors`, Baseline gibt es nicht |
| **Core app quality guidelines** `…/develop/quality-guidelines/core-app-quality` | Prüfliste mit IDs (z. B. `Performance:Strict`, `Access:Targets`, `SDK:Non`) plus „Adaptive app quality“ | Jede ID bekommt einen Test oder eine bewusste Ausnahme |
| **Dienst-Doku** (Foreground-Service-Typen, Timeouts, Datenübertragungs-Alternativen) | Regeln und Testbefehle je Mechanismus | Abschnitt 4, Bereich Hintergrundarbeit |

## 3. Routine bei jeder neuen Android-Version (Beta und stabil)

1. Zusammenfassung, „alle Apps“ und „targetSdk“-Seite öffnen. **Neue Zeilen** in Abschnitt 4 eintragen. Nichts bleibt ohne Entscheidung.
2. Emulator-Image der neuen Version in die CI-Matrix aufnehmen (Beta darf zunächst fehlschlagen).
3. Compat-Referenzseite der Version lesen und die Liste der Change-IDs in `docs/compat-ids-NN.txt` ablegen (aus `dumpsys platform_compat` des Emulators, damit nichts von Hand abgetippt wird).
4. CI-Lauf „alle Änderungen NN+ erzwungen“ ausführen (Befehl in Abschnitt 5).
5. `compileSdk` anheben, Lint laufen lassen, neue Warnungen beheben. Erst danach `targetSdk`.
6. Ergebnis in Abschnitt 4 nachtragen (Spalte „Nachweis“ und „Status“).

## 4. Matrix

Spalte „Quelle“: ✔ = Seite abgerufen, zuletzt am 23.12.2026; ○ = nach Namensschema der Doku abgeleitet, vor Gebrauch prüfen.
Status: ☐ offen, ◐ zum Teil belegt, was fehlt, steht dabei, ☑ belegt.

### Hintergrundarbeit und Prozesse

| Bereich | Quelle | Was gilt | Betrifft uns | Nachweis | Status |
|---|---|---|---|---|---|
| Foreground-Service-Typen | ✔ `developer.android.com/develop/background-work/services/fgs/service-types` | Typ pro Dienst und passende `FOREGROUND_SERVICE_*`-Berechtigung | Ja: der Dienst von WorkManager, Typ `dataSync` | `StartTest` und `scenario.sh` starten ihn auf Android 13 bis 17 und der Beta von 18 ([Nachtlauf 51233252208](https://github.com/chandrilan/syncline/actions/runs/51233252208)), Lint | ☑ |
| `dataSync`-Zeitlimit | ✔ `…/services/fgs/timeout` | 6 Stunden pro 24 Stunden, danach `Service.onTimeout()`, `stopSelf()` binnen Sekunden; neuer Start nur nach Nutzer-Interaktion | Ja: lange Syncs | `scenario.sh` setzt das Limit auf 20 Sekunden und verlangt die Meldung `FGS (dataSync) timed out`. Auf Android 17 belegt ([CI-Lauf 51127709191](https://github.com/chandrilan/syncline/actions/runs/51127709191)): Der Lauf wurde gestoppt und danach zu Ende geführt | ☑ |
| Alternativen zu `dataSync` | ✔ `…/background-tasks/data-transfer-options` (in der Doku verlinkt) | Nutzerinitiierte Datenübertragung statt Foreground-Service | Ja: von Hand gestartete Läufe, ab Android 14 (`SyncJobService`). Geplante Läufe nicht, weil Android die Übertragung nur einer sichtbaren App erlaubt | `BackgroundTest.aRunStartedByHandWorks` prüft, dass dieser Weg benutzt wird. Ein Lauf über 6 Stunden ist nicht getestet | ◐ |
| App-Speicherlimits (Android 17) | ✔ `…/versions/17/behavior-changes-all` | Limit nach Geräte-RAM. Darüber lagert Android erst aus und bremst, erst danach beendet es die App; `adb shell am memory-limiter` zum Testen | Ja: Das Limit gilt laut `source.android.com/docs/core/perf/memory-limiter` für die ganze App, rclone zählt also wohl mit. Im Hintergrund sind es bei 4 GB RAM 1024 MB | `scenario.sh` begrenzt die App und verlangt, dass sie das Limit wirklich überschreitet und der Lauf trotzdem fertig wird. Gemessen: rclone braucht mit 10.000 Dateien höchstens rund 120 MB. Belegt auf Android 17 und der Beta von 18, die die App dabei wirklich beendet ([Nachtlauf 51233252208](https://github.com/chandrilan/syncline/actions/runs/51233252208)) | ☑ |
| Weiche Speichergrenzen für Dienste ohne Oberfläche (Android 18) | ✔ `…/versions/18/blog-beta1` | Auch für `dataSync`; Empfehlung eigener Prozess `:bg` und `stopSelf()` | Ja | `scenario.sh` läuft auf der Beta 2 von 18 vollständig durch. Ob die weichen Grenzen dort schon gelten, ist nicht belegt | ◐ |
| WorkManager, JobScheduler, Alarme | ○ `…/develop/background-work/background-tasks` | Constraints, Standby-Buckets, exakte Alarme | Ja: alles Geplante läuft über WorkManager, exakte Alarme gibt es nicht. Ein ungenauer Alarm 5 bis 15 Minuten nach der Zeit holt nach, was Android vergisst (gesehen auf der Beta 2 von 18) | `BackgroundTest` (Uhrzeit, vergessener Zeitplan, neue Dateien, Uhr umgestellt), `scenario.sh` (vergessener Lauf, belegt auf Android 13 und 17 und der Beta von 18: [Test 51326099707](https://github.com/chandrilan/syncline/actions/runs/51326099707), Neustart, Netz, WLAN, Laden). Nach einem harten Neustart (`adb reboot`) fällt eine frisch installierte App auf den Google-Images in die Klasse `NEVER` und läuft nicht mehr von allein; mit der Akku-Ausnahme ist sie sofort in der Klasse `EXEMPTED` (gemessen auf 17 und der Beta von 18). Belegt auf Android 13 bis 17 und der Beta von 18 ([Nachtlauf 51233252208](https://github.com/chandrilan/syncline/actions/runs/51233252208)) | ☑ |

### Netzwerk und Sicherheit

| Bereich | Quelle | Was gilt | Betrifft uns | Nachweis | Status |
|---|---|---|---|---|---|
| Loopback zwischen Profilen | ✔ `…/17/behavior-changes-all` | Nur profilübergreifender Loopback ist blockiert, Loopback im selben Profil nicht | Nein: Es gibt keinen Daemon mehr. rclone läuft als Kindprozess und spricht über Ein- und Ausgabe, die App öffnet keinen Port und verbindet sich mit keinem eigenen | Im Code von `app` und `engine` kommt weder `--rc` noch ein Server vor. `127.0.0.1` steht nur in der Prüfung der Nextcloud-Adresse | ☑ |
| `ACCESS_LOCAL_NETWORK` (targetSdk 37) | ✔ `…/17/behavior-changes-17`, ✔ `…/privacy-and-security/local-network-permission` | Laufzeitberechtigung für LAN-Zugriff. Gilt auch für rclone als Kindprozess und für Namen mit `.local`. | Ja: Nextcloud im Heimnetz. Loopback braucht die Berechtigung nicht, `scenario.sh` läuft darüber | Auf Android 17 belegt ([CI-Lauf 51195518629](https://github.com/chandrilan/syncline/actions/runs/51195518629)): Ohne Berechtigung läuft die Verbindung zu `10.0.2.2` in eine Zeitüberschreitung, mit ihr antwortet der Server. `127.0.0.1` geht immer. Führt die Adresse ins Heimnetz, fragt die App beim Verbinden danach (`HomeNetworkTest`) | ☑ |
| Certificate Transparency | ✔ `…/17/behavior-changes-17`, ✔ `…/privacy-and-security/security-config` | Für TLS über Android ab targetSdk 37 an. Ein öffentliches Zertifikat, das in keinem Protokoll steht, wird abgelehnt | Nur die Anmeldung bei Nextcloud (`NextcloudLogin`), der einzige eigene Aufruf. Alles andere macht rclone mit dem TLS von Go. Bleibt an, weil es schützt | Der Code hat genau eine Stelle mit `HttpURLConnection` und keine Ausnahme. Es fehlt eine Anmeldung auf Android 17 | ◐ |
| Native Bibliotheken schreibgeschützt | ✔ `…/17/behavior-changes-17` | Gilt für `System.load()` | Nein: rclone wird als Programm gestartet | `RcloneTest` startet es auf Android 17 aus `nativeLibraryDir` | ☑ |
| Statische `final`-Felder unveränderbar | ✔ `…/17/behavior-changes-17` | Schreiben per Reflexion wirft, per JNI stürzt die App ab | Eigener Code: nein, er liest nur ein Feld (`pid`) und schreibt keines. Möglich in Abhängigkeiten | Weil die App targetSdk 37 hat, gilt die Regel in jedem Lauf auf Android 17 schon jetzt: Hintergrundteil bestanden ([CI-Lauf 51127709191](https://github.com/chandrilan/syncline/actions/runs/51127709191)). Mit der Oberfläche bestanden (`StartTest`, [Handylauf 51273662464](https://github.com/chandrilan/syncline/actions/runs/51273662464)) | ☑ |
| Implizite URI-Freigaben | ✔ `…/17/behavior-changes-all`, ✔ `…/18/behavior-changes-18` | Ab targetSdk 38 bekommt die Ziel-App bei `ACTION_SEND`, `ACTION_SEND_MULTIPLE` und Kamera-Aufrufen keine Rechte mehr von allein | Schon erfüllt | Der Code hat eine einzige solche Stelle, das Teilen des Fehlerberichts, und sie setzt `FLAG_GRANT_READ_URI_PERMISSION`. Kamera-Aufrufe gibt es nicht | ☑ |
| Keystore-Schlüssel pro App begrenzt | ✔ `…/17/behavior-changes-all` | 50.000 Schlüssel ab targetSdk 37, sonst 200.000 | Nein: Die App legt genau einen Schlüssel an, unter einem festen Namen | `Vault.kt` ist die einzige Stelle mit `KeyStore` | ☑ |
| Netzwerksicherheitskonfiguration, unverschlüsseltes HTTP | ✔ `…/privacy-and-security/security-config`, ✔ `…/17/behavior-changes-all` | Ohne Konfiguration ist HTTP über Android seit targetSdk 28 gesperrt. `usesCleartextTraffic` soll wegfallen | Keine eigene Konfiguration nötig, `usesCleartextTraffic` steht nicht im Manifest. rclone hält sich nicht an diese Regel, deshalb warnt das Formular bei `http://` und FTP ohne TLS | `NextcloudLoginTest` (nur https, keine Weiterleitung), `StorageFormTest` (Warnung) | ☑ |
| Verschlüsselter Servername (ECH) | ✔ `…/17/behavior-changes-17`, ✔ `…/privacy-and-security/security-config` | Ab targetSdk 37 an, wirkt nur, wenn die Bibliothek es unterstützt. Laut Doku tut `HttpURLConnection` das nicht. Geht es nicht, wird normal verbunden | Keine Änderung | Keine Einstellung `domainEncryption` in der App | ☑ |
| Backup-Regeln | ✔ `…/identity/data/autobackup` | `allowBackup` und getrennte Regeln für Cloud und Gerätewechsel. Übertragung zu iPhones nur mit eigenem Eintrag | Ja: Zugangsdaten und der letzte gemeinsame Stand dürfen das Handy nicht verlassen | Fertiges Manifest: `allowBackup="false"`, `data_extraction_rules.xml` schließt für beide Wege alles aus, für iPhones gibt es keinen Eintrag | ☑ |
| Rechte für alle Dateien | ✔ `…/training/data-storage/manage-all-files` | `MANAGE_EXTERNAL_STORAGE` mit eigener Einstellungsseite, auch für SD-Karte und USB. `Android/data` anderer Apps bleibt gesperrt | Ja: rclone braucht echte Pfade. Google Play lässt das nur für wenige Zwecke zu, Syncline erscheint dort nicht | `SharedStorageTest` erteilt das Recht und gleicht `/sdcard` ab. Ohne das Recht hält der Lauf an und erklärt es (`Reason.NoStorageAccess`). Es fehlt der Weg über die Einstellungsseite auf einem Handy | ◐ |

### Oberfläche

| Bereich | Quelle | Was gilt | Betrifft uns | Nachweis | Status |
|---|---|---|---|---|---|
| Große Bildschirme | ✔ `…/17/behavior-changes-17`, ✔ `…/16/behavior-changes-16` | Keine Orientierungs- und Größensperren mehr bei sw ≥ 600 dp | Nein: Das Manifest hat keine Sperren, der Code setzt keine | Fertiges Manifest ohne `screenOrientation`, `resizeableActivity` und Seitenverhältnis. `AppTest` zeichnet auf Tablet-Breite Ordner und Seite nebeneinander | ☑ |
| Edge-to-Edge, vorhersagendes Zurück (targetSdk 36) | ✔ `…/versions/16/behavior-changes-16` | Keine Ausnahme mehr von Edge-to-Edge. `onBackPressed` wird nicht mehr aufgerufen | Ja, umgesetzt: `enableEdgeToEdge()` in beiden sichtbaren Aktivitäten, Zurück nur über `BackHandler`, kein `onBackPressed` und keine Abmeldung im Manifest | `AppTest` klickt sich vor und zurück. Es fehlt ein Blick auf Leisten und Zurück-Geste auf einem Handy | ◐ |
| Core app quality / Adaptive | ✔ `…/develop/quality-guidelines/core-app-quality` | ID-Liste (Themes, Touchziele 48 dp, Kontrast, StrictMode, Nicht-SDK-Schnittstellen u. a.) | Ja | Je ID ein Nachweis oder eine Ausnahme in [quality-ids.md](quality-ids.md). Was dort fehlt, braucht meist ein Handy | ◐ |
| Live-Fortschritt in der Benachrichtigung (Android 16 und 17) | ✔ `…/develop/ui/views/notifications/live-update` | Angeheftet wird nur, was `POST_PROMOTED_NOTIFICATIONS` hat, darum bittet, dauerhaft ist, einen Titel und einen erlaubten Stil hat, nicht eingefärbt und keine Gruppe ist. Der Nutzer kann es abschalten | Ja: laufende Syncs. Die App bittet erst ab Android 17 darum, Android 16 zeigt den Balken ohne Anheften. Die Doku will es für Vorgänge, die der Nutzer angestoßen hat, geplante Syncs sind ein Grenzfall | `AndroidRulesTest` prüft die Bedingungen auf Android 16. Es fehlt der Versuch auf einem Handy | ◐ |
| Kachel startet eine Oberfläche | ✔ `…/versions/14/behavior-changes-14` | `startActivityAndCollapse(Intent)` wirft ab targetSdk 34, erlaubt ist `PendingIntent` | Ja: Die Kachel startet Syncs über `RetryActivity`, weil Android eine Übertragung nur einer sichtbaren App erlaubt | `AndroidRulesTest` tippt auf die Kachel: Sie übergibt auf Android 16 einen `PendingIntent`, der alle Syncs startet. `scenario.sh` tippt auf die echte Kachel: Auf Android 13 und 17 lief der Sync durch ([Handylauf 51273662464](https://github.com/chandrilan/syncline/actions/runs/51273662464)) | ☑ |
| Dateien an andere Apps geben | ✔ `…/18/blog-beta1` | Freigaben ausdrücklich setzen | Ja: Fassungen eines Konflikts und Fehlerbericht. Beide setzen `FLAG_GRANT_READ_URI_PERMISSION`, der `FileProvider` ist nicht exportiert | Der Code hat genau diese zwei Stellen, beide mit Freigabe nur zum Lesen. Es fehlt der Versuch auf einem Handy | ◐ |
| Ausnahme von der Akku-Beschränkung | ✔ `…/training/monitoring-device-state/doze-standby` | Eigene Berechtigung, der Nutzer entscheidet. Die Doku nennt Apps, deren Kern geplante Abläufe sind, ausdrücklich als zulässig. Google Play lässt sie nur für wenige Zwecke zu | Ja: Ohne sie endet Hintergrundarbeit nach etwa 10 Minuten. Die App fragt beim ersten Start und geht auch ohne | Bewusste Entscheidung, Syncline erscheint nicht bei Google Play | ☑ |
| Warum die App nicht lief (Android 11 bis 15) | ✔ `…/reference/android/app/ApplicationStartInfo` | `getHistoricalProcessStartReasons` mit `wasForceStopped()` ab API 35. Er gilt laut Doku nur für den ersten Start nach dem Beenden, so benutzt ihn die App. Davor nur `getHistoricalProcessExitReasons`, das Wegwischen und „Stopp erzwingen“ gleich meldet | Ja: Gründe für Verspätungen. Ein falscher Grund ändert nur einen Text | Lint (`NewApi`), `PunctualityTest` für die Auswahl des Grundes. Es fehlt der Versuch auf einem Handy | ◐ |
| Start im Hintergrund ohne Vordergrunddienst | ✔ `…/background-work/background-tasks/persistent`, ✔ `…/training/monitoring-device-state/doze-standby` | WorkManager startet Arbeit verzögert, in Doze erst im nächsten Fenster | Ja: Der letzte Teil des Selbsttests läuft absichtlich so, damit er zeigt, was geplanten Syncs passiert | `scenario.sh`, auf Android 13 und 17 belegt ([CI-Lauf 51226491694](https://github.com/chandrilan/syncline/actions/runs/51226491694)). In Doze kommt nichts an, danach wird der Lauf nachgeholt, belegt auf Android 13 und 17 ([Test 51285800664](https://github.com/chandrilan/syncline/actions/runs/51285800664)) | ☑ |
| Speichergrenze für Widgets (Android 17) | ✔ `…/17/behavior-changes-17` | Ab targetSdk 37 wirft `updateAppWidget`, wenn die Bilder zusammen mehr als 6 Byte je Pixel des Bildschirms brauchen | Ja: Ein sehr groß gezogenes Widget lag auf einem Bildschirm mit 720 × 1280 darüber und hätte die App beendet. Behoben, die Bilder sind jetzt begrenzt | `AndroidRulesTest` rechnet mit dem größten Widget auf dem kleinsten Bildschirm | ☑ |
| Benachrichtigungen: Kanäle und Erlaubnis | ✔ `…/develop/ui/views/notifications/notification-permission` | Ab Android 13 erst nach Zustimmung, gefragt wird im Zusammenhang | Ja: drei Kanäle, gefragt wird erst auf einen Tipp hin, mit Begründung. Ohne Erlaubnis läuft alles weiter, nur still | `BackgroundTest` prüft den Kanal für Probleme. `scenario.sh` entzieht die Erlaubnis: Der Sync läuft auf Android 13 und 17 trotzdem durch ([Handylauf 51273662464](https://github.com/chandrilan/syncline/actions/runs/51273662464)) | ☑ |
| Sprache pro App | ✔ `…/guide/topics/resources/app-languages` | `generateLocaleConfig` erzeugt die Liste für die Einstellungen | Ja: Deutsch und Englisch | Die erzeugte Liste enthält `en` und `de`, das fertige Manifest verweist darauf | ☑ |
| Barrierefreiheit | ✔ `…/guide/topics/ui/accessibility/principles`, ✔ `…/develop/ui/compose/accessibility/semantics` | Alles Bedienbare hat einen Namen, Zusammengehöriges wird am Stück vorgelesen, Überschriften sind gekennzeichnet, nichts steht nur in einer Farbe, Meldungen unterbrechen nicht ständig | Ja. Orange kommt immer mit Bruch, Symbol und Text. Falsch vorgelesen wurden aufklappbare Teile und die Überschrift der Startseite, das ist behoben (24.12.2026) | Bildertests prüfen Namen, Tippflächen, Kontrast und doppelte Schriftgröße, `AppTest`, was vorgelesen wird. Es fehlt der Versuch mit TalkBack auf einem Handy | ◐ |
| Groß- und Kleinschreibung in Dateinamen (gemeinsamer Speicher) | ○ | Namen, die sich nur darin unterscheiden, sind eine Datei. Verglichen wird nach Unicode, `ß` ist `SS` | Ja: rclone hielt Android für ein gewöhnliches Linux und löschte solche Dateien beim Umbenennen. Unser Bau vergleicht wie Android (`rclone/build.gradle.kts`) | `SharedStorageTest` fragt das Handy und benennt auf beiden Seiten um, auf Android 13 und 17 belegt ([CI-Lauf 51354480921](https://github.com/chandrilan/syncline/actions/runs/51354480921)). Zufallstest auf einem solchen Speicher | ☑ |
| Datei `.nomedia` (gemeinsamer Speicher) | ○ in dem Lauf darüber gefunden | Android schreibt selbst den Pfad des Ordners in die Datei | Kaum: Sie gilt nach dem Anlegen als geändert und wird einmal mehr übertragen | Beobachtet auf Android 17 | ☑ |
| Verbotene Zeichen in Dateinamen (gemeinsamer Speicher, seit Android 11) | ○ keine Seite von Android gefunden, Berichte anderer Sync-Apps ([Syncthing](https://forum.syncthing.net/t/permission-denied-on-files-with-colon-on-android-11-permission-denied-on-syncthing-tmp-files-on-android/16096)) | Anlegen scheitert mit `EPERM` | Ja: Die Cloud hat solche Dateien. rclone ersetzt die Zeichen auf dem Handy (`LocalNames`) | `SharedStorageTest` prüft, welche Zeichen Android ablehnt, und den Sync damit. Auf Android 13 und 17 abgelehnt: `" * : < > ? \`, senkrechter Strich, Tabulator ([CI-Lauf 51319391125](https://github.com/chandrilan/syncline/actions/runs/51319391125)) | ◐ |
| SD-Karten und USB-Sticks (FAT, exFAT) | ○ keine Seite von Android gefunden, Verhalten des Linux-Kerns | Zeiten in Schritten von bis zu 2 Sekunden, Punkte am Namensende fallen weg, bei FAT32 keine Datei ab 4 GB | Ja: rclone misst die Genauigkeit im Ordner für temporäre Dateien statt auf der Karte. Unser Bau rechnet unter `/storage/<Karte>` mit 2 Sekunden und ersetzt den Punkt (`rclone/build.gradle.kts`). Zu große Dateien nennt die App | `NamesTest` („an SD card“) gleicht im CI mit einer als FAT32 formatierten Karte ab. Auf einem Handy noch offen: Selbsttest mit eingelegter Karte | ◐ |

### Android 17 und 18: gelesen, betrifft uns nicht

Aus den Seiten `summary`, `behavior-changes-all` und `behavior-changes-NN`, abgerufen am 23.12.2026. Eine Zusammenfassung für Android 18 gibt es noch nicht (404), die Liste ist also vorläufig.

| Änderung | Warum nicht |
|---|---|
| 17: SMS mit Einmalcodes, Zugriff auf Nachrichten, Kontakte (CP2), Bluetooth, NPU, Audio im Hintergrund, Assistenten-Lautstärke, Satellitennetze | Nichts davon benutzt die App, die Berechtigungen fehlen im fertigen Manifest |
| 17: kürzere Kennung für WebView, 18: keine `content:`-Adressen in WebView | Es gibt keine WebView, die Anmeldung läuft im Browser |
| 17: Speichergrenze für Benachrichtigungen mit eigener Ansicht | Alle Benachrichtigungen haben Android-eigene Stile |
| 17: neue `MessageQueue`, 18 für alle Apps | Eigener Code greift nicht auf ihr Inneres zu |
| 17: `setContentCaptureEnabled` wirkungslos, Zeigererfassung, eigene Tastenkürzel, Eingabehilfen für asiatische Schriften | Benutzt die App nicht |
| 17: Passwörter bei echter Tastatur sofort verdeckt | Gilt von allein, die App blendet Passwörter ohnehin nur auf Knopfdruck ein |
| 17: Tastatur kommt nach dem Drehen nicht von allein wieder | `MainActivity` behandelt Drehen selbst (`configChanges`) |
| 17: Aktivitäten aus dem Hintergrund (`IntentSender`) | Die App startet Oberflächen nur nach einem Tipp und setzt keine Ausnahme |
| 17: Broadcasts an sich selbst heben den Vorrang nicht mehr | Den Stopp-Knopf löst Android aus, nicht die App, und während eines Laufs hält der Dienst sie wach |
| 18: Reflexion auf Klassen von Java | Einzige Stelle ist die Prozessnummer, und die kommt ab Android 17 QPR2 aus der offiziellen Schnittstelle |
| 18: Sperren auf Wertklassen, alte Kamera, NFC, Standort in Fotos, Tasten für alle Fenster, Haptik | Benutzt die App nicht. Gesperrt wird nur auf eigenen Objekten |
| 16: Speicherseiten mit 16 KB | rclone wird mit `max-page-size=16384` gebaut |

### Berechtigungen

| Berechtigung | Wofür | Ohne sie |
|---|---|---|
| Zugriff auf alle Dateien | rclone arbeitet mit echten Pfaden | Kein Sync. Der Lauf hält an und erklärt es |
| Benachrichtigungen, angeheftete Benachrichtigungen | Fortschritt und Probleme | Alles läuft weiter, nur still |
| Lokales Netz (ab Android 17) | Nextcloud zu Hause | Nur Speicher im Heimnetz sind nicht erreichbar |
| Ausnahme von der Akku-Optimierung | Lange Läufe im Hintergrund, pünktlicher Start | Läufe können später kommen |
| Internet, Netzzustand | Übertragen, auf WLAN warten | Von Android immer gewährt |
| Vordergrunddienst (`dataSync`), vom Nutzer gestartete Übertragung | Android beendet lange Läufe sonst nach etwa zehn Minuten | Von Android immer gewährt |
| Start nach dem Einschalten | Zeitpläne nach einem Neustart | Von Android immer gewährt |

## 5. Der Compat-Lauf

Android kann einer App Änderungen aufzwingen, die sonst erst mit einem höheren targetSdk gelten. `app/emulator/future.sh` tut das nach jeder Installation für alle Änderungen der nächsten Version, danach laufen die Handytests und `scenario.sh`. Ließ sich nichts erzwingen, schlägt der Lauf fehl, denn dann bewiese er nichts. Er gehört zum Nachtlauf, von Hand startet man ihn über „Emulator tests“ mit `future: 38`.

```sh
# Alle Änderungen für targetSdk 38 erzwingen, und nachsehen, welche das sind
adb shell am compat enable-all 38 <paket>
adb shell dumpsys platform_compat
```

**Ergebnis (24.12.2026):** Auf der Beta 2 von Android 18 waren alle 47 Änderungen erzwungen, zwei davon hat Google dort noch ganz abgeschaltet. Alle Handytests und der ganze Ablauf sind bestanden ([Handylauf 51487380410](https://github.com/chandrilan/syncline/actions/runs/51487380410)). Die Beta ist nicht die letzte Fassung, deshalb läuft das jede Nacht weiter.

## 6. Fragen, die gemessen und nicht vermutet werden

1. **Beantwortet.** Beendet Android die App mitten im Lauf, hält der JobScheduler den Auftrag manchmal weiter für aktiv und startet über 15 Minuten lang weder ihn noch andere Aufträge der App (Android 14, 16, 17 und Beta von 18, nicht jedes Mal). Dagegen weckt sich die App während eines Laufs selbst, mit einem ungenauen Alarm statt über WorkManager (`GuardReceiver`). Belegt: 24 von 24 Mal ging es weiter, spätestens nach 6 Minuten ([Kurztest 51225675346](https://github.com/chandrilan/syncline/actions/runs/51225675346)).
2. Verhalten auf einem echten Handy: Live-Fortschritt, Dateien in anderen Apps öffnen, Zurück-Geste, Anmeldung mit Certificate Transparency.
