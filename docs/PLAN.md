# Plan: Round Sync zur schlanken Sync-App 2027

Stand: 17.12.2026. Gilt für den Fork `chandrilan/Round-Sync`. Offene Fehler und Praxistests bleiben in `ROADMAP.md`; dieses Dokument beschreibt den Umbau.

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
0. Umbenennung vorbereiten (Abschnitt 8): neuer Name und neue `applicationId`, solange noch keine echten Daten in der App liegen.
1. Version-Catalog, Kotlin-DSL, AGP 9 mit eingebautem Kotlin, Kotlin 2.x, KSP, aktuelles Gradle. Core-Library-Desugaring statt `android-retrostreams`. `legacy-support-v4` und JitPack-Abhängigkeiten, wo möglich, entfernen. Ziel-SDK 36.
2. Modul `rclone-core` anlegen. Kommando-Bau, Fehlerdeutung, Preflight und Parser aus `Rclone.java`, `SyncWorker` und `util` dorthin verschieben (Verhalten unverändert).
3. Host-Testharness (Ebene B) mit Szenarien S1 bis S8, Nextcloud-Container und Zufallstest.
4. Emulator-CI (Ebene C) mit Smoke-Test.
5. Schnittstellen-Matrix (`docs/ANDROID-API-MATRIX.md`) mit der Zusammenfassungstabelle von Android 17 füllen, Compat-Lauf („alle Änderungen der nächsten Version erzwungen“) und Lint mit `warningsAsErrors` einrichten.
6. CI-Hygiene: übrige Actions auf feste Commits pinnen (der Workflow „Verify dependency chain“ samt `tj-actions` ist bereits entfernt), Abhängigkeiten automatisch aktualisieren lassen.

Gate: CI grün auf API 35/36/37. Die offenen „Dringend“-Punkte der Roadmap sind durch Tests belegt.

### Phase 1: Entschlacken (S bis M)
1. Git-Tag `explorer-final` setzen.
2. Entfernen: `FileExplorerFragment` und Adapter, `ShareFragment`, `ShareRemotesFragment`, `SharingActivity`, `FilePropertiesDialog`, `StreamingService`, `ThumbnailsLoadingService` und Hilfsklassen, dazu (Entscheidung D1) `VirtualContentProvider`, `RcloneRcd`, `RcdService`. Zusammen rund 7.400 Zeilen. Dabei verschwinden mindestens 29 der 51 `AsyncTask`-Fundstellen von selbst.
3. Behalten: Remote-Ordnerauswahl (für die Task-Konfiguration), Remote-Einrichtung, Task- und Trigger-Verwaltung, `safdav`.
4. Berechtigungen und Services bereinigen (Abschnitt 6).
5. Code-Paket `io.github.chandrilan.syncline` in einem reinen Umbenennungs-Commit auf den neuen Namen setzen (Abschnitt 8).

Gate: App baut, Tests grün, Tasks, Remotes, Einstellungen laufen im Emulator-Smoke-Test.

### Phase 2: rclone-Schicht neu (L)
1. `RcloneClient` als Schnittstelle, `FakeRcloneClient` für Tests.
2. `ProcessRunner` mit Coroutines: stdout und stderr gleichzeitig lesen (verhindert Hänger bei viel stderr), Zeitlimits, saubere Abbruchlogik.
3. Remote-Konfiguration, Anbieterliste, interaktive OAuth-Einrichtung, Config-Import/Export als eigene kleine Klassen.
4. **Spike S1:** Für interaktive Aufrufe (Anbieter, Verbindungstest, Ordnerliste, Speicherplatz): Prozess pro Aufruf messen und mit einem kurzlebigen `rclone rcd` (Unix-Socket, mit Authentifizierung) vergleichen. Ergebnis als kurze Entscheidungsnotiz. Sync und Bisync bleiben bei „ein Prozess pro Lauf“.
5. `Rclone.java` und Jackson entfernen.

Gate: Alle Host-Szenarien laufen über den neuen Client, kein Zugriff mehr auf `Rclone.java`.

### Phase 3: Daten und Sync-Domäne (L)
1. Room mit Migrationstest (Datenbank der aktuellen Version als Testdatei).
2. SyncEngine als Zustandsautomat: Vorabprüfung, Lauf, Deutung, Bericht. Läuft im Prozess `:sync`, kein statischer Zustand, sauberes Verhalten bei `onStopped`/Zeitlimit.
3. **Bisync ausbauen:** Erststart-Ablauf (Probelauf, Baseline), Sicherungsordner, Konfliktregeln, Reset, Lauf-Verlauf in der Datenbank, Gesundheitsstatus pro Task („letzter Erfolg“, „Baseline vorhanden“), Meldungen nur bei Problemen.
4. **Nextcloud-Profil:** Einrichtung per Login Flow v2 (App-Passwort ohne Tippen), `vendor=nextcloud`, Verbindungs- und Änderungszeit-Prüfung, passende Chunk-Größe, LAN/Internet-Hinweis.

Gate: Zufallstest und alle Szenarien laufen gegen die neue SyncEngine, Migration von der alten Datenbank verlustfrei.

### Phase 4: Oberfläche neu in Compose (L)
1. Material 3 mit dynamischen Farben, adaptiv (Fenstergrößenklassen), vorhersagendes Zurück, Kante-zu-Kante, Sprache pro App, Barrierefreiheit.
2. Bildschirme in dieser Reihenfolge: Task-Liste, Task-Editor, Lauf-Details und Log, Remotes mit Nextcloud-Assistent, Einstellungen, Onboarding. Eingebettet über `ComposeView`, am Ende eine einzige Activity.
3. Entfernen: XML-Layouts, ViewBinding, AppIntro, speed-dial, recyclerview-animators, Toasty, markdownj, `findViewById`.
4. Screenshot-Tests für jeden Bildschirm.

Gate: Kein Java mehr in der App, keine Views-Bibliotheken, Screenshot-Tests grün.

### Phase 5: Android 17/18 und Veröffentlichung (S bis M)
1. targetSdk 37 mit allen Punkten aus Abschnitt 6. Danach targetSdk 38, sobald Plattform-Stabilität erreicht ist (ab Februar 2027) und der Beta-Emulator grün ist.
2. Release-Pipeline: Versionsschema und Release Notes sind vorhanden. Ergänzen: reproduzierbarer Build, R8-Vollmodus, Baseline-Profil.
3. 10-Minuten-Checkliste am Handy.

Gate: Release-Kandidat, alle CI-Ebenen grün, Handy-Checkliste einmal durchlaufen.

### Später (optional)
- rclone in-process über `librclone` statt eigenem Prozess (nur falls Prozessstart zum Problem wird).
- Dokumenten-Anbieter für Remotes als eigenes, optionales Modul.
- Weitere Backend-Assistenten.

## 8. Umbenennung

**Empfehlung: ja, einmal und früh.**

- **Warum:** Das README des Upstream-Projekts bittet Forks um einen anderen Namen, ein anderes Icon und eine andere Paket-ID sowie um saubere Namensnennung. Der Fork erfüllt Icon und Paket-ID bereits (Suffix `.chandrilan`), den Namen noch nicht („Round Sync“). Nach dem Umbau ist es außerdem ein anderes Produkt (Sync statt Explorer), und der gleiche Name würde mit der Upstream-App verwechselt.
- **Was „umbenennen“ heißt:**

| Ebene | Heute | Aufwand und Folge |
|---|---|---|
| Anzeigename | „Round Sync“ (`app_name`, `resValue`, Texte im Onboarding) | klein; Übersetzungen mitziehen |
| `applicationId` | `io.github.chandrilan.syncline` mit Suffix `.chandrilan` | klein, aber es entsteht eine **neue App**: parallel installierbar, Einstellungen und Tasks werden nicht übernommen. Heute kostet das nichts, weil keine echten Daten drin liegen. |
| Code-Paket | `io.github.chandrilan.syncline` | mechanisch, ein Commit; sinnvoll **nach Phase 1**, wenn rund 7.400 Zeilen weg sind |
| Dateinamen, Doku, Repo | `roundsync_v…`, README, About | klein |

- **Zeitpunkt:** Name und `applicationId` zuerst (Phase 0), Code-Paket nach Phase 1. Der Schlüssel-Alias im Keystore und die Signatur bleiben unverändert.
- **Herkunft bleibt sichtbar:** Die Lizenz (GPL v3) und die Urheberhinweise bleiben. README und Über-Seite führen die Kette rcloneExplorer, RCX, Round Sync, dieser Fork. Die Bibliothek `safdav` behält ihr Paket `io.github.x0b.safdav`. Das ist keine Rechtsberatung.
- **Namenswahl:** kurz, aussprechbar, in Suchmaschine und auf GitHub frei, und ohne den Eindruck, ein offizielles rclone- oder Round-Sync-Produkt zu sein (die Namensregeln des rclone-Projekts vor der Festlegung ansehen). Ideen, ungeprüft: „Gleichlauf“, „Twinsync“.
- **Eigenes Repo:** Die neue `applicationId` erscheint dort als neue App. Der alte Eintrag kann nach dem Wechsel entfernt werden.

## 9. Sprachwahl

**Kotlin für alles, Go bleibt rclone.**

- Die App ist Orchestrierung und Oberfläche. Dafür sind WorkManager, SAF, Benachrichtigungen und Berechtigungen Kotlin-erster Klasse.
- Der eigentliche Sync-Motor ist bereits Go (rclone) und kommt als fertiges Binary. Eine eigene Rust- oder Go-Schicht daneben brächte JNI-Aufwand, einen zweiten Build und mehr Fehlerquellen, ohne dass sie etwas schneller oder sicherer machte, was heute schlecht ist.
- Kotlin Multiplatform lohnt nur bei Plänen für iOS oder Desktop. Die gibt es nicht.
- `rclone-core` als reines JVM-Modul gibt den Nutzen, den man von einer „anderen Sprache“ erwarten würde: Logik ohne Android, testbar auf dem Rechner.

## 10. Entscheidungen

| Nr. | Frage | Empfehlung |
|---|---|---|
| D1 | Explorer samt `VirtualContentProvider` entfernen? | Ja, mit Tag `explorer-final`, jederzeit wiederherstellbar |
| D2 | Oberfläche komplett in Compose? | Ja, die Restoberfläche ist klein genug |
| D3 | rclone-Anbindung für interaktive Aufrufe | Nach Spike S1 entscheiden |
| D4 | minSdk | 33, wenn alle deine Geräte mindestens Android 13 haben |
| D5 | Umbenennen? Name? | Ja, früh (Abschnitt 8). Der Name ist deine Wahl. |

## 11. Fortschritt

| Phase | Stand |
|---|---|
| 0 Fundament und Messbarkeit | ░░░░░░░░░░ 0 % |
| 1 Entschlacken | ░░░░░░░░░░ 0 % |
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
