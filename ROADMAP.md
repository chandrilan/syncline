# Roadmap

Stand: 23.12.2026. Das große Bild steht in [docs/PLAN.md](docs/PLAN.md). Dort stehen auch Fortschritt und bekannte Fehler. Hier stehen nur Aufgaben des Betreibers, laufende Pflege und spätere Ideen.
Erledigtes wird gestrichen, nicht abgehakt gesammelt.

## Nur du (ich habe keinen Zugriff)

- [ ] Auf dem Server den alten App-Eintrag im F-Droid-Repo löschen und das neue Release holen (Befehle im Chat; `apps.txt` ist im Repo docker-stacks schon umgestellt).
- [ ] GitHub-Konto mit Zwei-Faktor-Anmeldung schützen (der Signaturschlüssel liegt in den Secrets).

## Fortlaufend

- [ ] Actions in `.github/workflows` auf feste Commit-Hashes pinnen.
- [ ] rclone und Go regelmäßig prüfen und anheben (`rclone/go.mod`).
- [ ] Android-Bibliotheken aktualisieren.

## Später

- [ ] Lässt sich eine einzelne Datei nicht übertragen, soll der Sync sie beim Namen nennen, mit Grund und Lösung. Heute steht dort nur die rohe Meldung von rclone, und der ganze Sync gilt als gescheitert, obwohl alle anderen Dateien angekommen sind (Fehlerbericht vom 23.12.2026: 5 von 140 Dateien). Ebenso Dateien, die still in der Cloud bleiben, weil das Handy schon eine Datei hat, deren Name sich nur in Groß- und Kleinschreibung unterscheidet.
- [ ] Sonderfälle auf SD-Karten prüfen: Dateien über 4 GB, Zeiten in Schritten von 2 Sekunden, Punkte am Namensende.
- [ ] Nach Etappe 4 (vom Betreiber entschieden): schlichte Remote-Ansicht. Stufe 1, nur lesen: Ordner und Dateien mit Größe und Datum, Brotkrumen, Aktualisieren, „Öffnen“, „Öffnen als“ und „Teilen“ (Datei in den Cache laden, per FileProvider und Android-Chooser weitergeben). Stufe 2, Schreiben: Hochladen („+“, Android-Dateiauswahl, `copyto`), Ordner erstellen (`mkdir`), Verschieben und Umbenennen (`moveto`), Löschen nur mit Bestätigung. Jede Schreibaktion läuft über die eine Rclone-Abstraktion als Hintergrundauftrag mit Fortschritt in Room, die Entscheidungslogik (Überschreiben, Namenskonflikte, Löschen) liegt in JVM-getesteten Klassen. Nicht dabei: Streaming, Serve, Vorschaubilder, Passwortgenerator. Rund 700 bis 900 Zeilen für Stufe 1, rund 400 bis 500 für Stufe 2.
- [ ] Optional, nach der Remote-Ansicht: lesender Android-Dokumentenanbieter (`DocumentsProvider`), damit die Remotes im Android-Dateiauswahldialog anderer Apps erscheinen („Datei anhängen“). Baut auf derselben Liste und demselben Cache wie die Remote-Ansicht auf: Ordner per `lsjson`, Datei beim Öffnen in den Cache laden. Nur lesen, kein Speichern in Remotes. Rund 500 bis 700 Zeilen dazu. Der Vorläufer (`VirtualContentProvider` mit rcd-Daemon) hatte knapp 2.800 Zeilen und war die größte Altlast, deshalb nur auf dem schlichten Unterbau.
