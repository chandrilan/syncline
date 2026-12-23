# Android-Schnittstellen: vollständig statt geraten

Stand: 23.12.2026. Ergänzt `docs/PLAN.md`. Ziel: Für jede neue Android-Version lässt sich **belegen**, dass die App alle relevanten Änderungen und Schnittstellen berücksichtigt, nicht nur die, die uns zufällig auffallen.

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

Spalte „Quelle“: ✔ = Seite am 17.12.2026 abgerufen; ○ = nach Namensschema der Doku abgeleitet, vor Gebrauch prüfen.
Status: ☐ offen, ◐ Test vorhanden, ☑ belegt.

### Hintergrundarbeit und Prozesse

| Bereich | Quelle | Was gilt | Betrifft uns | Nachweis | Status |
|---|---|---|---|---|---|
| Foreground-Service-Typen | ✔ `developer.android.com/develop/background-work/services/fgs/service-types` | Typ pro Dienst und passende `FOREGROUND_SERVICE_*`-Berechtigung | Ja: der Dienst von WorkManager, Typ `dataSync` | `StartTest` und `scenario.sh` starten ihn auf Android 13 bis 17 und der Beta von 18 ([Nachtlauf 51233252208](https://github.com/chandrilan/syncline/actions/runs/51233252208)), Lint | ☑ |
| `dataSync`-Zeitlimit | ✔ `…/services/fgs/timeout` | 6 Stunden pro 24 Stunden, danach `Service.onTimeout()`, `stopSelf()` binnen Sekunden; neuer Start nur nach Nutzer-Interaktion | Ja: lange Syncs | `scenario.sh` setzt das Limit auf 20 Sekunden und verlangt die Meldung `FGS (dataSync) timed out`. Auf Android 17 belegt ([CI-Lauf 51127709191](https://github.com/chandrilan/syncline/actions/runs/51127709191)): Der Lauf wurde gestoppt und danach zu Ende geführt | ☑ |
| Alternativen zu `dataSync` | ✔ `…/background-tasks/data-transfer-options` (in der Doku verlinkt) | Nutzerinitiierte Datenübertragung statt Foreground-Service | Ja: von Hand gestartete Läufe, ab Android 14 (`SyncJobService`). Geplante Läufe nicht, weil Android die Übertragung nur einer sichtbaren App erlaubt | `BackgroundTest.aRunStartedByHandWorks` prüft, dass dieser Weg benutzt wird. Ein Lauf über 6 Stunden ist nicht getestet | ◐ |
| App-Speicherlimits (Android 17) | ✔ `…/versions/17/behavior-changes-all` | Limit nach Geräte-RAM. Darüber lagert Android erst aus und bremst, erst danach beendet es die App; `adb shell am memory-limiter` zum Testen | Ja: Das Limit gilt laut `source.android.com/docs/core/perf/memory-limiter` für die ganze App, rclone zählt also wohl mit. Im Hintergrund sind es bei 4 GB RAM 1024 MB | `scenario.sh` begrenzt die App und verlangt, dass sie das Limit wirklich überschreitet und der Lauf trotzdem fertig wird. Gemessen: rclone braucht mit 10.000 Dateien höchstens rund 120 MB. Belegt auf Android 17 und der Beta von 18, die die App dabei wirklich beendet ([Nachtlauf 51233252208](https://github.com/chandrilan/syncline/actions/runs/51233252208)) | ☑ |
| Weiche Speichergrenzen für Dienste ohne Oberfläche (Android 18) | ✔ `…/versions/18/blog-beta1` | Auch für `dataSync`; Empfehlung eigener Prozess `:bg` und `stopSelf()` | Ja | `scenario.sh` läuft auf der Beta 2 von 18 vollständig durch. Ob die weichen Grenzen dort schon gelten, ist nicht belegt | ◐ |
| WorkManager, JobScheduler, Alarme | ○ `…/develop/background-work/background-tasks` | Constraints, Standby-Buckets, exakte Alarme | Ja: alles Geplante läuft über WorkManager, exakte Alarme gibt es nicht | `BackgroundTest` (Uhrzeit, neue Dateien, Uhr umgestellt), `scenario.sh` (Neustart, Netz, WLAN, Laden). Nach einem harten Neustart (`adb reboot`) fällt eine frisch installierte App auf den Google-Images in die Klasse `NEVER` und läuft nicht mehr von allein; mit der Akku-Ausnahme ist sie sofort in der Klasse `EXEMPTED` (gemessen auf 17 und der Beta von 18). Belegt auf Android 13 bis 17 und der Beta von 18 ([Nachtlauf 51233252208](https://github.com/chandrilan/syncline/actions/runs/51233252208)) | ☑ |

### Netzwerk und Sicherheit

| Bereich | Quelle | Was gilt | Betrifft uns | Nachweis | Status |
|---|---|---|---|---|---|
| Loopback zwischen Profilen | ✔ `…/17/behavior-changes-all` | Nur profilübergreifender Loopback ist blockiert, Loopback im selben Profil nicht | Nein (Daemon läuft im selben Profil), aber im Spike bestätigen | Emulator-Test mit Arbeitsprofil | ☐ |
| `ACCESS_LOCAL_NETWORK` (targetSdk 37) | ✔ `…/17/behavior-changes-17` | Laufzeitberechtigung für LAN-Zugriff. Gilt auch für rclone als Kindprozess. | Ja: Nextcloud im Heimnetz. Loopback braucht die Berechtigung nicht, `scenario.sh` läuft darüber | Auf Android 17 belegt ([CI-Lauf 51195518629](https://github.com/chandrilan/syncline/actions/runs/51195518629)): Ohne Berechtigung läuft die Verbindung zu `10.0.2.2` in eine Zeitüberschreitung, mit ihr antwortet der Server. `127.0.0.1` geht immer. Die Frage an den Nutzer kommt in Etappe 4 | ☑ |
| Certificate Transparency | ✔ `…/17/summary` | Für Android-eigene TLS-Verbindungen standardmäßig an | Gering: rclone nutzt Go-TLS | Test der App-eigenen HTTPS-Aufrufe (falls vorhanden) | ☐ |
| Native Bibliotheken schreibgeschützt | ✔ `…/17/behavior-changes-17` | Gilt für `System.load()` | Nein: rclone wird als Programm gestartet | `RcloneTest` startet es auf Android 17 aus `nativeLibraryDir` | ☑ |
| Statische `final`-Felder unveränderbar | ✔ `…/17/behavior-changes-17` | Reflektiver Zugriff wirft | Möglich in Abhängigkeiten | Compat-Lauf (Abschnitt 5) | ☐ |
| Implizite URI-Freigaben | ✔ `…/17/behavior-changes-all`, ✔ `…/18/blog-beta1` | Android 18 ändert das Verhalten; Freigaben explizit setzen | Ja: Log-Export, Teilen | `StrictMode.VmPolicy.Builder#detectImplicitUriPermissionGrant()` im Debug-Build | ☐ |
| Keystore-Schlüssel pro App begrenzt | ✔ `…/17/behavior-changes-all` | 50.000 bzw. 200.000 Schlüssel | Vermutlich nein | grep nach `KeyStore` | ☐ |

### Oberfläche

| Bereich | Quelle | Was gilt | Betrifft uns | Nachweis | Status |
|---|---|---|---|---|---|
| Große Bildschirme | ✔ `…/17/behavior-changes-17` | Keine Orientierungs- und Größensperren mehr bei sw ≥ 600 dp | Ja: Manifest hat Sperren zu prüfen | Lint, Screenshot-Test Tablet | ☐ |
| Edge-to-Edge, vorhersagendes Zurück (targetSdk 36) | ○ `…/versions/16/behavior-changes-16` | Keine Ausnahme mehr | Ja | Screenshot-Tests, Test mit Zurück-Geste im Emulator | ☐ |
| Core app quality / Adaptive | ✔ `…/develop/quality-guidelines/core-app-quality` | ID-Liste (Themes, Touchziele 48 dp, Kontrast, StrictMode, Nicht-SDK-Schnittstellen u. a.) | Ja | Je ID Test oder Ausnahme in `docs/quality-ids.md` | ☐ |
| Live-Fortschritt in der Benachrichtigung (Android 16 und 17) | ○ `…/develop/ui/views/notifications/live-update` | `ProgressStyle` ab API 36, angeheftete Anzeige nur mit `POST_PROMOTED_NOTIFICATIONS` und wenn der Nutzer sie zulässt | Ja: laufende Syncs. Ältere Versionen bekommen den einfachen Balken | Lint (`NewApi`), Versuch auf einem Handy | ☐ |
| Kachel startet eine Oberfläche | ○ `…/versions/14/behavior-changes-14` | `startActivityAndCollapse(Intent)` wirft ab targetSdk 34, erlaubt ist `PendingIntent` | Ja: Die Kachel startet Syncs über `RetryActivity`, weil Android eine Übertragung nur einer sichtbaren App erlaubt | Lint, Versuch auf einem Handy | ☐ |
| Dateien an andere Apps geben | ✔ `…/18/blog-beta1` | Freigaben ausdrücklich setzen | Ja: Fassungen eines Konflikts und Fehlerbericht. Beide setzen `FLAG_GRANT_READ_URI_PERMISSION`, der `FileProvider` ist nicht exportiert | Versuch auf einem Handy | ☐ |
| Ausnahme von der Akku-Beschränkung | ○ `…/training/monitoring-device-state/doze-standby` | Eigene Berechtigung, der Nutzer entscheidet. Google Play lässt sie nur für wenige Zwecke zu | Ja: Ohne sie endet Hintergrundarbeit nach etwa 10 Minuten. Die App fragt beim ersten Start und geht auch ohne | Bewusste Entscheidung, Syncline erscheint nicht bei Google Play | ☑ |
| Warum die App nicht lief (Android 11 bis 15) | ○ `…/reference/android/app/ApplicationStartInfo` | `getHistoricalProcessStartReasons` mit `wasForceStopped()` ab API 35, davor nur `getHistoricalProcessExitReasons`, das Wegwischen und „Stopp erzwingen“ gleich meldet | Ja: Gründe für Verspätungen. Ein falscher Grund ändert nur einen Text | Lint (`NewApi`), Versuch auf einem Handy | ☐ |
| Start im Hintergrund ohne Vordergrunddienst | ○ `…/background-work/background-tasks/persistent` | WorkManager startet Arbeit verzögert, in Doze erst im nächsten Fenster | Ja: Der letzte Teil des Selbsttests läuft absichtlich so, damit er zeigt, was geplanten Syncs passiert | `scenario.sh`, auf Android 13 und 17 belegt ([CI-Lauf 51226491694](https://github.com/chandrilan/syncline/actions/runs/51226491694)). Doze ist nicht geprüft | ◐ |
| Groß- und Kleinschreibung in Dateinamen (gemeinsamer Speicher) | ○ | Namen, die sich nur darin unterscheiden, sind eine Datei. Verglichen wird nach Unicode, `ß` ist `SS` | Ja: rclone hielt Android für ein gewöhnliches Linux und löschte solche Dateien beim Umbenennen. Unser Bau vergleicht wie Android (`rclone/build.gradle.kts`) | `SharedStorageTest`, Zufallstest auf einem solchen Speicher | ◐ |
| Verbotene Zeichen in Dateinamen (gemeinsamer Speicher, seit Android 11) | ○ keine Seite von Android gefunden, Berichte anderer Sync-Apps ([Syncthing](https://forum.syncthing.net/t/permission-denied-on-files-with-colon-on-android-11-permission-denied-on-syncthing-tmp-files-on-android/16096)) | Anlegen scheitert mit `EPERM` | Ja: Die Cloud hat solche Dateien. rclone ersetzt die Zeichen auf dem Handy (`LocalNames`) | `SharedStorageTest` prüft, welche Zeichen Android ablehnt, und den Sync damit. Auf Android 13 und 17 abgelehnt: `" * : < > ? \`, senkrechter Strich, Tabulator ([CI-Lauf 51319391125](https://github.com/chandrilan/syncline/actions/runs/51319391125)) | ◐ |

### Noch aufzunehmen (Seite je Bereich lesen, dann Zeile ergänzen)

Benachrichtigungen (Kanäle, `POST_NOTIFICATIONS`, Fortschrittsstil), Speicherzugriff und `MANAGE_EXTERNAL_STORAGE`, Sprache pro App, Berechtigungsübersicht, Netzwerksicherheitskonfiguration, Barrierefreiheit, Backup-Regeln (`allowBackup`, Datenextraktionsregeln).

## 5. Befehle für den Compat-Lauf (Vorlage)

```sh
# Alle gated Änderungen auflisten (Change-ID, Name, Zustand) – Quelle der Wahrheit auf dem Emulator
adb shell dumpsys platform_compat > docs/compat-ids-37.txt

# Einzelne Änderung für unsere App erzwingen (ohne targetSdk zu ändern)
adb shell am compat enable <CHANGE_ID_ODER_NAME> <paket>

# Danach der Smoke-Test der Emulator-Ebene; Ergebnis in Abschnitt 4 eintragen
```

Die genaue Schleife („alle gated Änderungen der nächsten Version aktivieren“) ist noch nicht gebaut. Sie kommt in Etappe 6, zusammen mit Android 18, und wird gegen die Doku (`…/guide/app-compatibility/test-debug`) geprüft. Einschränkungen, wann Änderungen schaltbar sind, stehen dort.

## 6. Fragen, die gemessen und nicht vermutet werden

1. **Beantwortet.** Beendet Android die App mitten im Lauf, hält der JobScheduler den Auftrag manchmal weiter für aktiv und startet über 15 Minuten lang weder ihn noch andere Aufträge der App (Android 14, 16, 17 und Beta von 18, nicht jedes Mal). Dagegen weckt sich die App während eines Laufs selbst, mit einem ungenauen Alarm statt über WorkManager (`GuardReceiver`). Belegt: 24 von 24 Mal ging es weiter, spätestens nach 6 Minuten ([Kurztest 51225675346](https://github.com/chandrilan/syncline/actions/runs/51225675346)).
