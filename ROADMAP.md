# Roadmap

Stand: 17.12.2026. Das große Bild steht in [docs/PLAN.md](docs/PLAN.md). Hier stehen nur die offenen Punkte.
Erledigtes wird gestrichen, nicht abgehakt gesammelt.

## Nur du (ich habe keinen Zugriff)

- [ ] Neuen Signaturschlüssel mit Alias `syncline` anlegen, `KEYSTORE_BASE64` und `KEYSTORE_PASSWORD` in den GitHub-Secrets setzen (Befehle in `CONTRIBUTING.md`). Schlüssel und Passwort sichern.
- [ ] Im eigenen App-Repo den alten Eintrag (`de.felixnuesse.extract`) löschen und den neuen (`io.github.chandrilan.syncline`) anlegen.
- [ ] GitHub-Repo von `Round-Sync` in `syncline` umbenennen (der Token in der Arbeitsumgebung war ungültig, daher nicht automatisch möglich).
- [ ] GitHub-Konto mit Zwei-Faktor-Anmeldung schützen (der Signaturschlüssel liegt in den Secrets).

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
