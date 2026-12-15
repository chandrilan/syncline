# Roadmap (Fork mit Bisync)

Stand: 15.12.2026. Entwicklung auf `master`. Erledigtes abhaken.

## Dringend (vor der Nutzung mit echten Daten)

- [x] Signierten Build mit eigenem Schlüssel erzeugen, Schlüssel und Passwort sichern
- [ ] **Bisync mit Wegwerf-Ordnern testen.** Zweiter Lauf ohne Änderungen darf nichts übertragen
      (bis bisync.7 übersah Bisync Änderungen bei gleicher Dateigröße; behoben, am Gerät noch zu bestätigen)
- [ ] Änderung mit **gleicher Dateigröße** auf jeder Seite testen (z. B. ein Zeichen ersetzen)
- [ ] Am Gerät prüfen, ob Android das Setzen der Änderungszeit erlaubt (sonst schlägt Bisync mit Fehler fehl), auch auf SD-Karte
- [x] Bisync nur mit Remotes, die Änderungszeiten liefern (Nextcloud ja); sonst App-seitig gesperrt (Vorabprüfung)
- [ ] Bisync: Ändern, Anlegen, Löschen und Konflikt auf beiden Seiten testen; Abbruch mitten im Lauf
- [ ] Grundfunktionen testen (Remote anlegen, Copy/Sync, Dateien ansehen): rclone sprang von 1.71.0 auf 1.76.1
- [x] GitHub-Konto mit Zwei-Faktor-Anmeldung schützen (der Signaturschlüssel liegt in den Secrets)

## Bald

- [ ] Fremde GitHub Actions auf feste Commits pinnen, besonders `tj-actions/changed-files` (2025 kompromittiert);
      „Verify dependency chain“ ggf. ganz entfernen
- [x] 16-KB-Speicherseiten: `librclone.so` ist auf allen vier ABIs 16-KB-ausgerichtet (Linker-Flag in `rclone/build.gradle`)
- [ ] Konto für die Android-Entwickler-Verifizierung (begrenzte Verteilung), ab 2027 weltweit relevant
- [x] F-Droid-Repo auf dem Homeserver einrichten (Stack `fdroid` in docker-stacks)

## Bisync ausbauen

- [x] Knopf „Bisync zurücksetzen“ (Task-Menü, mit Rückfrage)
- [x] Probelauf (`--dry-run`) im Task-Menü, Ergebnis im Log
- [x] Verständliche Meldungen bei Abbruch (leerer Ordner, Löschgrenze, alle Dateien geändert, Sperrdatei, fehlende Baseline u. a.)
- [x] Optionen pro Task: Konfliktregel, Umgang mit der unterlegenen Datei, Löschgrenze
- [x] „Ohne Sicherheitsprüfungen ausführen“ (`--force`) im Task-Menü, mit Rückfrage
- [x] Vorabprüfungen: Zugriff auf alle Dateien, lokaler Ordner lesbar und beschreibbar
- [x] Pro Task nur ein Bisync-Lauf gleichzeitig
- [ ] Erst nach gründlichem Test: PR an newhinton/Round-Sync (#17), von Branch `feature/bisync`

## Android-Kompatibilität

- [x] Ziel-SDK und Compile-SDK 35, WorkManager 2.10, AppCompat 1.7, Material 1.12
- [x] Sync-Läufe als „expedited“ Work (sonst endet ein Lauf im Hintergrund nach etwa 10 Minuten)
- [x] Zeitplan-Trigger starten keinen Foreground-Service mehr (ab Android 12 aus ungenauen Alarmen nicht erlaubt)
- [x] Inhalt bleibt innerhalb der Systemleisten (Edge-to-Edge ab Android 15)
- [ ] Am Gerät prüfen: Benachrichtigung, Akku-Optimierung, Zeitpläne mit und ohne genaue Alarme, Android 15/16
- [ ] Ziel-SDK 36: Edge-to-Edge ohne Ausnahme und vorhersagendes Zurück (`onBackPressed`) prüfen, AGP 8.9+

## Später

- [ ] rclone und Go regelmäßig prüfen und anheben (`gradle.properties`)
- [ ] Android-Bibliotheken aktualisieren
