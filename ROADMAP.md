# Roadmap

Stand: 21.12.2026. Das große Bild steht in [docs/PLAN.md](docs/PLAN.md). Dort stehen auch Fortschritt und bekannte Fehler. Hier stehen nur Aufgaben des Betreibers, laufende Pflege und spätere Ideen.
Erledigtes wird gestrichen, nicht abgehakt gesammelt.

## Nur du (ich habe keinen Zugriff)

- [ ] Release `v0.1.0` neu anstoßen (die Historie wurde umgeschrieben, der alte Tag zeigt auf die alte): `gh api -X DELETE repos/chandrilan/syncline/git/refs/tags/v0.1.0`, dann im frischen Klon `git tag v0.1.0 && git push origin v0.1.0`. Der Alias `roundsync` und die Secrets `KEYSTORE_BASE64`/`KEYSTORE_PASSWORD` sind im Workflow eingetragen. Den Entwurf auf GitHub veröffentlichen.
- [ ] Auf dem Server den alten App-Eintrag im F-Droid-Repo löschen und das neue Release holen (Befehle im Chat; `apps.txt` ist im Repo docker-stacks schon umgestellt).
- [ ] GitHub-Konto mit Zwei-Faktor-Anmeldung schützen (der Signaturschlüssel liegt in den Secrets).

## Fortlaufend

- [ ] Actions in `.github/workflows` auf feste Commit-Hashes pinnen.
- [ ] rclone und Go regelmäßig prüfen und anheben (`gradle.properties`).
- [ ] Android-Bibliotheken aktualisieren; Ziel-SDK 36 und 37 nach `docs/ANDROID-API-MATRIX.md`.

## Später

- [ ] Voreinstellungen im Task-Editor (Etappe 4), nur andere Vorbelegung der vorhandenen Betriebsarten: „Sicherung“ (nur kopieren, nie löschen) und „Kamera-Upload“ (Ordner `DCIM/Camera`, hochladen und lokal verschieben, nur WLAN oder Laden).
- [ ] Nach Etappe 4 (vom Betreiber entschieden): schlichte Remote-Ansicht. Stufe 1, nur lesen: Ordner und Dateien mit Größe und Datum, Brotkrumen, Aktualisieren, „Öffnen“, „Öffnen als“ und „Teilen“ (Datei in den Cache laden, per FileProvider und Android-Chooser weitergeben). Stufe 2, Schreiben: Hochladen („+“, Android-Dateiauswahl, `copyto`), Verschieben und Umbenennen (`moveto`), Löschen nur mit Bestätigung. Jede Schreibaktion läuft über die eine Rclone-Abstraktion als Hintergrundauftrag mit Fortschritt in Room, die Entscheidungslogik (Überschreiben, Namenskonflikte, Löschen) liegt in JVM-getesteten Klassen. Nicht dabei: Streaming, Serve, Vorschaubilder, Passwortgenerator. Rund 700 bis 900 Zeilen für Stufe 1, rund 400 bis 500 für Stufe 2.
- [ ] Optional, nach der Remote-Ansicht: lesender Android-Dokumentenanbieter (`DocumentsProvider`), damit die Remotes im Android-Dateiauswahldialog anderer Apps erscheinen („Datei anhängen“). Baut auf derselben Liste und demselben Cache wie die Remote-Ansicht auf: Ordner per `lsjson`, Datei beim Öffnen in den Cache laden. Nur lesen, kein Speichern in Remotes. Rund 500 bis 700 Zeilen dazu. Der Vorläufer (`VirtualContentProvider` mit rcd-Daemon) hatte knapp 2.800 Zeilen und war die größte Altlast, deshalb nur auf dem schlichten Unterbau.
