# Roadmap

Stand: 17.12.2026. Das große Bild steht in [docs/PLAN.md](docs/PLAN.md). Hier stehen nur die offenen Punkte.
Erledigtes wird gestrichen, nicht abgehakt gesammelt.

## Nur du (ich habe keinen Zugriff)

- [ ] Release `v0.1.0` neu anstoßen (die Historie wurde umgeschrieben, der alte Tag zeigt auf die alte): `gh api -X DELETE repos/chandrilan/syncline/git/refs/tags/v0.1.0`, dann im frischen Klon `git tag v0.1.0 && git push origin v0.1.0`. Der Alias `roundsync` und die Secrets `KEYSTORE_BASE64`/`KEYSTORE_PASSWORD` sind im Workflow eingetragen. Den Entwurf auf GitHub veröffentlichen.
- [ ] Auf dem Server den alten App-Eintrag im F-Droid-Repo löschen und das neue Release holen (Befehle im Chat; `apps.txt` ist im Repo docker-stacks schon umgestellt).
- [ ] GitHub-Konto mit Zwei-Faktor-Anmeldung schützen (der Signaturschlüssel liegt in den Secrets).

## Bekannte Fehler (für 0.1.1)

Beim Lesen des Codes gefunden, noch nicht am Gerät nachgestellt:

- [ ] Einseitiger Sync hat keine Vorabprüfung des lokalen Ordners und keine Löschgrenze (`Rclone.java`, `sync()`). Ein leerer oder unlesbarer Ordner kann die Gegenseite leeren.
- [ ] Zeitplan vergleicht nur die Minute, nicht die Stunde (`TriggerService.java`, `queueSingleScheduleTrigger()`): falsche Startzeit beim Anlegen, Verschiebung nach der Zeitumstellung.
- [ ] Ohne Netz endet der Lauf als Fehler, ohne neuen Versuch (`SyncWorker.kt`, `SyncManager.kt`).
- [ ] Einseitige Läufe desselben Tasks können sich überlappen (`SyncManager.kt`, `queue()`).
- [ ] Läufe im Ruhezustand sind standardmäßig aus; ohne Berechtigung für genaue Alarme wird ein Uhrzeit-Plan gar nicht gesetzt (`TriggerService.java`).

## Vor der Nutzung mit echten Daten

Diese Punkte sollen nach Phase 0 durch automatische Tests belegt sein (Szenarien S1 bis S8, `docs/PLAN.md`). Bis dahin gelten sie als ungeprüft:

- [ ] Zweiter Bisync-Lauf ohne Änderung überträgt nichts.
- [ ] Änderung mit gleicher Dateigröße auf jeder Seite wird erkannt.
- [ ] Ändern, Anlegen, Löschen und Konflikt auf beiden Seiten; Abbruch mitten im Lauf.
- [ ] Setzen der Änderungszeit auf internem Speicher und SD-Karte (Emulator und einmal am Gerät).
- [ ] Grundfunktionen nach dem Sprung von rclone 1.71.0 auf 1.76.1 (Remote anlegen, Copy, Sync).
- [ ] Benachrichtigung, Akku-Optimierung, Zeitpläne mit und ohne genaue Alarme am Gerät.

## Phase 1 abschließen

- [ ] App-Shortcuts und „an Drawer anheften“ für Remotes entfernen (`AppShortcutsHelper`, `MainActivity`, `RemotesFragment`).
- [ ] `MANAGE_EXTERNAL_STORAGE` gegen den System-Ordnerwähler abwägen; `dataSync`-Dienste kürzen.
- [ ] Die letzten 7 ungenutzten Ressourcen entfernen (`./gradlew lintDebug`, Bericht `UnusedResources`).

## Fortlaufend

- [ ] Actions in `.github/workflows` auf feste Commit-Hashes pinnen.
- [ ] rclone und Go regelmäßig prüfen und anheben (`gradle.properties`).
- [ ] Android-Bibliotheken aktualisieren; Ziel-SDK 36 und 37 nach `docs/ANDROID-API-MATRIX.md`.

## Später

- [ ] Voreinstellungen im Task-Editor (Phase 4), nur andere Vorbelegung der vorhandenen Betriebsarten: „Sicherung“ (nur kopieren, nie löschen) und „Kamera-Upload“ (Ordner `DCIM/Camera`, hochladen und lokal verschieben, nur WLAN oder Laden).
- [ ] Nach Phase 4 (vom Betreiber entschieden): schlichte Remote-Ansicht. Stufe 1, nur lesen: Ordner und Dateien mit Größe und Datum, Brotkrumen, Aktualisieren, „Öffnen“, „Öffnen als“ und „Teilen“ (Datei in den Cache laden, per FileProvider und Android-Chooser weitergeben). Stufe 2, Schreiben: Hochladen („+“, Android-Dateiauswahl, `copyto`), Verschieben und Umbenennen (`moveto`), Löschen nur mit Bestätigung. Jede Schreibaktion läuft über die eine Rclone-Abstraktion als Hintergrundauftrag mit Fortschritt in Room, die Entscheidungslogik (Überschreiben, Namenskonflikte, Löschen) liegt in JVM-getesteten Klassen. Nicht dabei: Streaming, Serve, Vorschaubilder, Passwortgenerator. Rund 700 bis 900 Zeilen für Stufe 1, rund 400 bis 500 für Stufe 2.
- [ ] Optional, nach der Remote-Ansicht: lesender Android-Dokumentenanbieter (`DocumentsProvider`), damit die Remotes im Android-Dateiauswahldialog anderer Apps erscheinen („Datei anhängen“). Baut auf derselben Liste und demselben Cache wie die Remote-Ansicht auf: Ordner per `lsjson`, Datei beim Öffnen in den Cache laden. Nur lesen, kein Speichern in Remotes. Rund 500 bis 700 Zeilen dazu. Der Vorläufer (`VirtualContentProvider` mit rcd-Daemon) hatte knapp 2.800 Zeilen und war die größte Altlast, deshalb nur auf dem schlichten Unterbau.
