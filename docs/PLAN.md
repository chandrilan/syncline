# Plan: Syncline, die schlanke Sync-App 2027

Stand: 17.12.2026. Gilt für `chandrilan/syncline` (Fork von Round Sync; das GitHub-Repo heißt noch `Round-Sync`). Offene Fehler und Praxistests bleiben in `ROADMAP.md`; dieses Dokument beschreibt den Umbau.

## 1. Leitbild

Eine kleine, schnelle, zuverlässige Android-App, die **rclone-Synchronisation** einrichtet, zeitgesteuert ausführt und verständlich berichtet.

- **Kern:** Nextcloud/WebDAV perfekt, **Bisync** als Hauptfunktion. Alle anderen rclone-Backends laufen mit, bekommen aber keinen Sonderaufwand.
- **Nicht-Ziele:** Datei-Explorer, Streaming, Thumbnails, Teilen aus anderen Apps, In-App-Updater, iOS/Desktop.
- **Plattform:** Android 17 (API 37) heute, Android 18 (API 38) ab Mitte 2027. Neue Android-Versionen sollen nur noch Tests und kleine Anpassungen kosten.
- **Schulden:** Altlasten werden nicht „repariert“, sondern entfernt oder durch kleine, getestete Bausteine ersetzt.
- **Testen:** Fast alles läuft automatisch in CI. Am Handy bleibt höchstens eine Checkliste von etwa 10 Minuten pro Release.

## 2. Ausgangslage (gemessen am Commit da76a5d)

| Merkmal | Wert |
|---|---|
| Code | rund 30.400 Zeilen: 22.300 Java, 8.100 Kotlin |
| Java steckt in | UI (Fragments, Dialogs, Activities, Adapter: rund 10.500 Zeilen) und in `Rclone.java`, `RcloneRcd.java`, `VirtualContentProvider.java` |
| Sync-Kern | Kotlin (WorkManager, Benachrichtigungen, Datenbank, Bisync-Helfer), rund 4.000 Zeilen, neuer und sauberer |
| Gott-Klassen | `FileExplorerFragment` (2.100 Zeilen, 80 Felder, 94 Methoden), `Rclone.java` (1.796 Zeilen, 74 Methoden, in 24 Dateien direkt erzeugt) |
| Zwei rclone-Anbindungen | `Rclone.java` (Prozess pro Aufruf, Ausgabe parsen) und `RcloneRcd.java` (HTTP-Daemon), nur für den Content-Provider |
| Veraltete APIs | `AsyncTask` 51 Fundstellen in 13 Dateien, `onBackPressed` 15, `startActivityForResult` 10, `LocalBroadcastManager` 10, `findViewById` 354 |
| Tests | rund 300 Zeilen, nichts für `Rclone.java` |
| Entfernbar (Explorer & Co.) | rund 7.400 Zeilen, gut ein Viertel des Codes |

## 3. Plattform-Fakten (Dezember 2026)

- **Android 17 (API 37)** ist seit dem 16.06.2026 stabil. Für Apps mit targetSdk 37 gelten u. a.: `ACCESS_LOCAL_NETWORK` ist Pflicht, Orientierungssperren auf Tablets und Falt-Geräten (≥600 dp) werden ignoriert, Certificate Transparency ist standardmäßig an, per `System.load()` geladene Bibliotheken müssen schreibgeschützt sein. Loopback-Verkehr im selben Profil ist laut Doku nicht betroffen, zu `ACCESS_LOCAL_NETWORK` und LAN-WebDAV sagt die Doku nichts (wird gemessen).
- **Android 18 (API 38):** Beta 1 am 03.12.2026, Plattform-Stabilität im Februar 2027, Release im 2. Quartal 2027 (dort kommen die Verhaltensänderungen). Wichtig für uns: **weiche Speichergrenzen für Prozesse, die einen Dienst ohne sichtbare Oberfläche ausführen** (auch `dataSync`-Foreground-Services). Google empfiehlt einen eigenen Prozess (`android:process=":bg"`) für Sync und `stopSelf()` am Ende. Außerdem werden implizite URI-Freigaben bei `ACTION_SEND` ab targetSdk 38 eingeschränkt.
- **Google Play** verlangt seit dem 31.08.2026 targetSdk 36. Für uns (eigene Verteilung) nicht bindend, aber ein sinnvoller Mindeststand.
- **rclone:** 1.76.0 erschien am 06.11.2026 (der Fork nutzt 1.76.1). Bisync ist seit 1.71 „stable“. Die letzten Versionen enthalten viele Sicherheitskorrekturen im rc-Server, deshalb Authentifizierung immer an lassen.
- **Build:** AGP 9.0 bringt Kotlin eingebaut mit (das Plugin `kotlin-android` und `kotlinOptions` entfallen, `kapt` wird zu KSP).

## 4. Zielarchitektur

```
app/                 Compose-UI, ViewModels, Navigation (nur Android)
sync/                SyncEngine (Zustandsautomat), WorkManager, Benachrichtigungen, Room
rclone-core/         reines Kotlin/JVM, kein Android: Kommando-Bau, Prozess-Runner,
                     Log-Parser, Fehlerdeutung, Bisync-Zustand, Preflight-Regeln
safdav/              bleibt (SAF-Ordner als WebDAV für rclone)
rclone/              bleibt (Go-Build, 16-KB-Ausrichtung)
```

Grundsätze:

- **Eine Schnittstelle zu rclone:** `RcloneClient` (suspend-Funktionen und `Flow` für Fortschritt). Es gibt eine echte und eine Fake-Implementierung. Die UI kennt nur die Schnittstelle.
- **`rclone-core` ist reines JVM.** Es lässt sich auf dem Rechner mit dem echten rclone-Binary testen. Das ist die Grundlage der Testbarkeit (Abschnitt 5).
- **Ein Sync-Lauf = ein rclone-Prozess**, in einem eigenen App-Prozess (`:sync`). Abbruch und Aufräumen bleiben einfach. Kein statischer Zustand (heute `sRcloneProcess`).
- **Zustand nur an einer Stelle:** Der Lauf-Zustand liegt in der SyncEngine und wird als `StateFlow` ausgeliefert. UI und Benachrichtigungen lesen ihn, nichts parst Logzeilen für die Oberfläche.
- **Serialisierung:** nur kotlinx.serialization (Jackson und `org.json` entfallen).
- **Keine DI-Bibliothek.** Ein kleiner `AppContainer` mit Konstruktor-Injektion reicht für diese Größe.
- **Datenbank:** Room statt handgeschriebenem `DatabaseHandler`, mit Migrationstest gegen die heutige Datenbank.
- **Sprache:** Kotlin. Siehe Abschnitt 9.

## 5. Testen ohne Handy-Gefummel

Die Idee: rclone selbst ist gut getestet. Unsere Verantwortung sind **Argumente, Vorabprüfungen, Fehlerdeutung, Lebenszyklus und Berechtigungen**. Das lässt sich fast vollständig automatisieren.

### Ebene A: JVM-Unit-Tests (Sekunden)
Kommando-Bau, Fehlerdeutung, Preflight-Regeln, Parser für `--use-json-log`, Zustandsautomat der SyncEngine mit `FakeRcloneClient`.

### Ebene B: Host-Szenariotests mit echtem rclone (Minuten, in CI bei jedem Push)
Das rclone-Linux-Binary in **derselben Version wie in der App** (aus `gradle.properties`), aufgerufen über denselben Kommando-Bau wie die App. Gegenstellen: zwei lokale Ordner und ein **Nextcloud-Container** als CI-Dienst (WebDAV). Die Szenarien entsprechen den offenen Punkten der Roadmap:

| Nr. | Szenario | Erwartung |
|---|---|---|
| S1 | Zweiter Lauf ohne Änderung | nichts wird übertragen |
| S2 | Ein Zeichen ersetzt, gleiche Dateigröße, auf jeder Seite | Änderung wird erkannt und übertragen |
| S3 | Anlegen / Ändern / Löschen auf je einer Seite | beide Seiten gleich |
| S4 | Konflikt auf beiden Seiten | konfigurierte Regel, Verlierer bleibt erhalten |
| S5 | Lauf wird mitten drin hart beendet (`kill -9`), danach neuer Lauf | Erholung ohne `--resync`, kein Datenverlust |
| S6 | Zu viele Löschungen | Abbruch mit verständlichem Fehler |
| S7 | Sperrdatei, fehlende Baseline, leere Seite | Fehler wird richtig gedeutet, Reset-Weg funktioniert |
| S8 | Umbenennen, Umlaute, Leerzeichen, tiefe Pfade, große Datei | korrekt |

Dazu kommt ein **modellbasierter Zufallstest**: Zufällige Folgen von Datei-Aktionen auf beiden Seiten, dann Bisync. Geprüft wird, dass beide Seiten am Ende gleich sind und **keine Datei verloren geht** (jeder Inhalt existiert noch irgendwo, auch als Konfliktkopie). Dieser Test findet die Fehler, die man von Hand nie findet.

Ein Nacht-Job testet zusätzlich gegen die **neueste rclone-Version** und meldet Abweichungen, bevor man aktualisiert.

### Ebene C: Emulator-Tests (Android, in CI)
Gradle Managed Devices oder ein Emulator-Runner auf API 35, 36, 37 und 18-Beta (Letzterer darf fehlschlagen). Geprüft werden:

- Installation und Datenbank-Migration von der aktuellen Version auf die neue
- WorkManager-Läufe mit dem Test-Treiber, Zeitpläne, Neustart, Constraints
- **Änderungszeit setzen auf `/sdcard`** (Roadmap-Punkt), Zugriff über SAF/`safdav`
- Benachrichtigungen und Berechtigungen (`POST_NOTIFICATIONS`, Alle-Dateien-Zugriff)
- `ACCESS_LOCAL_NETWORK` bei einem Nextcloud im LAN (siehe Abschnitt 6)
- Speichergrenzen unter Android 18 (`adb shell am memory-limiter manual …`)
- Screenshot-Tests der Compose-Oberfläche (Hell, Dunkel, große Schrift, Tablet)

### Ebene D: Sicherheitsnetze in der App (nehmen die Angst vor echten Daten)
- Pflicht-Probelauf (`--dry-run`) beim ersten Bisync eines Tasks, Ergebnis wird angezeigt.
- Niedrige Standard-Löschgrenze.
- Überschriebene und gelöschte Dateien in einen Sicherungsordner legen (`--backup-dir1/--backup-dir2`, falls in der verwendeten rclone-Version verfügbar; im Spike prüfen).
- Konfliktverlierer immer behalten (`--conflict-loser num`).
- Verlauf pro Task: was wurde übertragen, gelöscht, verschoben.

### Was am Handy bleibt (rund 10 Minuten pro Release)
1. Echte SD-Karte: Änderungszeit setzen und Sync (Dateisysteme wie exFAT verhalten sich anders als der Emulator).
2. Akku-Optimierung des Herstellers: läuft der Zeitplan über Nacht?
3. Ein Lauf gegen die echte Nextcloud mit einem Wegwerf-Ordner.

## 6. Android-17/18-Checkliste

- [ ] targetSdk 36 (Edge-to-Edge und vorhersagendes Zurück ohne Ausnahme; `onBackPressed` entfällt)
- [ ] targetSdk 37: `ACCESS_LOCAL_NETWORK` prüfen. Die Doku sagt nichts zu Loopback und zu LAN-WebDAV, das klärt der Emulator-Test. Falls nötig: Berechtigung mit Erklärung anfordern und eine Vorabprüfung „Server im LAN, Berechtigung fehlt“.
- [ ] Der rclone-Daemon (falls genutzt) spricht über einen Unix-Socket statt Loopback-TCP (im Spike prüfen, ob die verwendete rclone-Version das erlaubt). Dann ist die Loopback-Frage gegenstandslos.
- [ ] rclone-Binary wird weiter aus dem schreibgeschützten `nativeLibraryDir` gestartet. Unter API 37 im Emulator bestätigen.
- [ ] Große Bildschirme: keine Orientierungssperren, Fenstergrößenklassen, Listen-Detail-Layout
- [ ] Sync-Prozess `:sync` mit `stopSelf()`; Verhalten unter weichen Speichergrenzen (Android 18) testen; `dataSync`-Zeitlimit (seit Android 15) und Fortsetzen nach `onTimeout` beachten
- [ ] Manuelle Läufe als nutzerinitiierte Datenübertragung, geplante Läufe über WorkManager mit Constraints
- [ ] Explizite URI-Freigaben (`FLAG_GRANT_READ_URI_PERMISSION`) bei Log-Export und Teilen (targetSdk 38)
- [ ] Certificate Transparency: betrifft nur Android-eigene Verbindungen (z. B. OAuth-Seiten), nicht rclone (Go-TLS)
- [ ] Berechtigungen entschlacken: `REQUEST_INSTALL_PACKAGES` und `UPDATE_PACKAGES_WITHOUT_USER_ACTION` (kein In-App-Updater) entfernen, `SCHEDULE_EXACT_ALARM` und `WRITE_EXTERNAL_STORAGE` prüfen. `MANAGE_EXTERNAL_STORAGE` bleibt, weil rclone echte Dateipfade braucht.
- [ ] Sync-Fortschritt als Benachrichtigung mit Fortschrittsstil (ab Android 16), nur bei Fehlern laut
- [ ] minSdk anheben (Vorschlag 33, nach Geräteliste entscheiden): spart Kompatibilitätscode für Benachrichtigungen, Sprachwahl und Speicherzugriff

### Vollständigkeit ohne Raten

Die Checkliste oben ist ein Auszug. Die vollständige, belegbare Abdeckung steht in **`docs/ANDROID-API-MATRIX.md`**: Jede Zeile der offiziellen Änderungslisten je Release (Zusammenfassung, „alle Apps“, „targetSdk“) bekommt eine Entscheidung und einen automatischen Nachweis. Dazu kommen das Compat-Framework (jede gated Änderung einzeln schaltbar, ohne targetSdk zu ändern), Android Lint als Fehler und die Core-app-quality-Liste mit IDs. Die Routine für jede neue Android-Version steht dort in Abschnitt 3.

## 7. Phasen

Aufwand grob: S (klein), M (mittel), L (groß). Jede Phase endet mit einem **Gate**, das automatisch prüfbar ist.

### Phase 0: Fundament und Messbarkeit (M)
0. ✅ Umbenennung (Abschnitt 8): Name Syncline, `applicationId` `io.github.chandrilan.syncline`, erledigt am 17.12.2026.
1. Version-Catalog, Kotlin-DSL, AGP 9 mit eingebautem Kotlin, Kotlin 2.x, KSP, aktuelles Gradle. Core-Library-Desugaring statt `android-retrostreams`. `legacy-support-v4` und JitPack-Abhängigkeiten, wo möglich, entfernen. Ziel-SDK 36.
2. Modul `rclone-core` anlegen. Kommando-Bau, Fehlerdeutung, Preflight und Parser aus `Rclone.java`, `SyncWorker` und `util` dorthin verschieben (Verhalten unverändert).
3. Host-Testharness (Ebene B) mit Szenarien S1 bis S8, Nextcloud-Container und Zufallstest.
4. Emulator-CI (Ebene C) mit Smoke-Test.
5. Schnittstellen-Matrix (`docs/ANDROID-API-MATRIX.md`) mit der Zusammenfassungstabelle von Android 17 füllen, Compat-Lauf („alle Änderungen der nächsten Version erzwungen“) und Lint mit `warningsAsErrors` einrichten.
6. CI-Hygiene: ✅ neue Workflows `ci.yml` (Lint und JVM-Tests bei jedem Push) und `release.yml` (Tag `v*`), „Verify dependency chain“ samt `tj-actions` entfernt. Offen: Actions auf feste Commit-Hashes pinnen (derzeit Major-Tags der Standard-Actions), Abhängigkeiten automatisch aktualisieren lassen.

Gate: CI grün auf API 35/36/37. Die offenen „Dringend“-Punkte der Roadmap sind durch Tests belegt.

### Phase 1: Entschlacken (S bis M), größtenteils erledigt
1. ✅ Branch `explorer-final` auf Commit `da76a5d` (letzter Stand mit Explorer; ein Tag ließ sich aus der Arbeitsumgebung nicht pushen, ein Branch tut denselben Dienst).
2. ✅ Entfernt: `FileExplorerFragment`, Sharing-Oberfläche, `StreamingService`, `ThumbnailsLoadingService`, `VirtualContentProvider`, `RcloneRcd`, `RcdService`, die „Ephemeral“-Worker (Upload/Download/Verschieben/Löschen), nicht mehr benutzte Dialoge, die Einstellungsseite „Dateizugriff“. Dazu 40 Ressourcendateien und rund 200 Werte, die Android Lint als ungenutzt gemeldet hat.
3. ✅ Behalten: Remote-Ordnerauswahl (für die Task-Konfiguration), Remote-Einrichtung, Task- und Trigger-Verwaltung, `safdav`.
4. ✅ Berechtigungen: `REQUEST_INSTALL_PACKAGES` und `UPDATE_PACKAGES_WITHOUT_USER_ACTION` entfernt. Offen: `MANAGE_EXTERNAL_STORAGE` gegen den System-Ordnerwähler (SAF) abwägen, `dataSync`-Dienste auf das Nötige kürzen (Abschnitt 6).
5. ✅ Code-Paket `io.github.chandrilan.syncline`, Teilpakete kleingeschrieben (`Settings` und `settings` kollidierten auf Dateisystemen ohne Groß-/Kleinschreibung).

Messung nach dem Entschlacken (vorher in Klammern): 18.100 Zeilen Code (30.400), davon 11.400 Java (22.300) und 6.700 Kotlin (8.100); `AsyncTask` 22 Treffer in 8 Dateien (51 in 13); `onBackPressed` 13 (15); `startActivityForResult` 7 (10); `LocalBroadcastManager` 5 (10); `findViewById` 227 (354); `new Rclone(` 7 in 6 Dateien (29 in 24).

Noch offen in dieser Phase:
- App-Shortcuts und „an Drawer anheften“ für Remotes (`AppShortcutsHelper`, Drawer-Menü in `MainActivity`): Überbleibsel des Explorers, öffnen jetzt nur noch die Remote-Liste.
- `FilePicker` und `FileExplorerRecyclerViewAdapter`/`DirectoryObject` (nur noch von Ordnerauswahl und Task-Editor genutzt): ersetzen, wenn die Oberfläche in Phase 4 neu entsteht.
- Die 7 verbliebenen ungenutzten Ressourcen, die Lint meldet.

Gate: App baut, Tests grün, Tasks, Remotes, Einstellungen laufen im Emulator-Smoke-Test. Das Bauen und die JVM-Tests sind bestätigt, der Emulator-Smoke-Test gehört zu Phase 0 Punkt 4 und fehlt noch.

## 8. Umbenennung (erledigt)

**Name: Syncline.** Entschieden am 17.12.2026, Anforderung war ein englischer Name.

- **Bedeutung:** Eine *Syncline* ist in der Geologie eine muldenförmige Gesteinsfalte: Schichten von beiden Seiten laufen in der Mitte zusammen. Das ist, was zweiseitiger Abgleich tut. Dazu klingt „sync“ im Namen mit. Das Logo zeigt drei so gefaltete Schichten (`docs/BRANDING.md`).
- **Warum nicht die anderen:** *Lockstep* (Obsidian-Plugin „Lockstep Sync“ trägt den Namen fast), *Twofold* und *Parity* (zu allgemein, schwer zu finden). Der Name ist ungewöhnlich genug, dass eine Suche den Fork findet.
- **Geprüft (nur Websuche, keine Markenrecherche):** Auf F-Droid und in den Suchergebnissen fiel keine Android-Sync-App namens Syncline auf. Das ist kein Beweis der Freiheit; vor einer Veröffentlichung in einem Store eine Marken- und Namenssuche machen. Der Name enthält weder „Nextcloud“ (eingetragene Marke von Nextcloud GmbH) noch „rclone“ (Marke des rclone-Autors); die Beschreibung sagt, dass es kein offizielles rclone-Produkt ist.
- **Was geändert wurde:** Anzeigename, `applicationId` und `namespace` `io.github.chandrilan.syncline` (Debug-Build mit Suffix `.debug`), Code-Pakete, Gradle-Eigenschaften (`syncline.*`), Dateinamen (`syncline_v…`), Keystore-Datei und Schlüssel-Alias `roundsync` (bestehender Schlüssel bleibt, ein Android-Schlüssel hängt nicht an der `applicationId`), Exportdateien (`syncline.json`), Icon, README, Fastlane-Texte.
- **Folge der neuen `applicationId`:** Es ist eine **neue App**. Sie läuft neben Round Sync; Einstellungen und Tasks werden nicht übernommen (rclone-Konfiguration über „Konfiguration importieren“). Die Versionszählung beginnt bei 0.1.0 (`versionCode` 1000, ABI-Ziffer kommt dazu).
- **Herkunft bleibt sichtbar:** Die Lizenz (GPL-3.0-or-later) bleibt, `NOTICE` und `LICENSES/` führen die Kette rcloneExplorer (MIT), RCX, Round Sync; die Über-Seite nennt sie. `safdav` behält sein Paket `io.github.x0b.safdav`. Das ist keine Rechtsberatung.
- **Noch zu tun (nur du):** Tag `v0.1.0` pushen und das Release veröffentlichen, auf dem Server den alten App-Eintrag im eigenen F-Droid-Repo löschen und das neue Release holen. Den Signaturschlüssel und die Secrets kannst du behalten.

## 9. Sprachwahl

**Kotlin für alles, Go bleibt rclone.**

- Die App ist Orchestrierung und Oberfläche. Dafür sind WorkManager, SAF, Benachrichtigungen und Berechtigungen Kotlin-erster Klasse.
- Der eigentliche Sync-Motor ist bereits Go (rclone) und kommt als fertiges Binary. Eine eigene Rust- oder Go-Schicht daneben brächte JNI-Aufwand, einen zweiten Build und mehr Fehlerquellen, ohne dass sie etwas schneller oder sicherer machte, was heute schlecht ist.
- Kotlin Multiplatform lohnt nur bei Plänen für iOS oder Desktop. Die gibt es nicht.
- `rclone-core` als reines JVM-Modul gibt den Nutzen, den man von einer „anderen Sprache“ erwarten würde: Logik ohne Android, testbar auf dem Rechner.

## 10. Entscheidungen

| Nr. | Frage | Empfehlung |
|---|---|---|
| D1 | Explorer samt `VirtualContentProvider` entfernen? | ✅ Ja, Branch `explorer-final` (Commit `da76a5d`) |
| D2 | Oberfläche komplett in Compose? | Ja, die Restoberfläche ist klein genug |
| D3 | rclone-Anbindung für interaktive Aufrufe | Nach Spike S1 entscheiden |
| D4 | minSdk | 33, wenn alle deine Geräte mindestens Android 13 haben |
| D5 | Umbenennen? Name? | ✅ Syncline (Abschnitt 8) |

## 11. Fortschritt

| Phase | Stand |
|---|---|
| 0 Fundament und Messbarkeit | ███░░░░░░░ 30 % (Umbenennung, CI-Grundlage, Plan und Matrix) |
| 1 Entschlacken | █████████░ 90 % (Rest: Shortcuts, Picker) |
| 2 rclone-Schicht | ░░░░░░░░░░ 0 % |
| 3 Daten und Sync-Domäne | ░░░░░░░░░░ 0 % |
| 4 Oberfläche in Compose | ░░░░░░░░░░ 0 % |
| 5 Android 17/18 und Release | ░░░░░░░░░░ 0 % |

## Quellen

- Android 17, Änderungen für targetSdk 37: https://developer.android.com/about/versions/17/behavior-changes-17
- Android 18 Beta 1: https://developer.android.com/about/versions/18/blog-beta1 und https://developer.android.com/about/versions/18/release-notes
- Android-18-Zeitplan: https://androidauthority.com/android-18-release-schedule-timeline-3743208
- Play-Anforderungen an targetSdk: https://developer.android.com/google/play/requirements/target-sdk
- AGP 9 und eingebautes Kotlin: https://developer.android.com/build/migrate-to-built-in-kotlin
- rclone 1.76.0: https://forum.rclone.org/t/rclone-release-v1-76-0/54456, Bisync stabil seit 1.71: https://forum.rclone.org/t/rclone-v1-71-0-release/52322
