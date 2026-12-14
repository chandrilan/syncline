# Roadmap (Fork mit Bisync)

Stand: 14.12.2026. Entwicklung auf `master`. Erledigtes abhaken.

## Dringend (vor der Nutzung mit echten Daten)

- [ ] Signierten Build mit eigenem Schlüssel erzeugen, Schlüssel und Passwort sichern
- [ ] **Bisync mit Wegwerf-Ordnern testen.** Zweiter Lauf ohne Änderungen darf nichts übertragen
      (bis bisync.7 übersah Bisync Änderungen bei gleicher Dateigröße; behoben, am Gerät noch zu bestätigen)
- [ ] Änderung mit **gleicher Dateigröße** auf jeder Seite testen (z. B. ein Zeichen ersetzen)
- [ ] Prüfen, ob Android das Setzen der Änderungszeit erlaubt (sonst schlägt Bisync mit Fehler fehl), auch auf SD-Karte
- [ ] Bisync nur mit Remotes, die Änderungszeiten liefern (Nextcloud ja); sonst App-seitig sperren
- [ ] Bisync: Ändern, Anlegen, Löschen und Konflikt auf beiden Seiten testen; Abbruch mitten im Lauf
- [ ] Grundfunktionen testen (Remote anlegen, Copy/Sync, Dateien ansehen): rclone sprang von 1.71.0 auf 1.76.1
- [x] GitHub-Konto mit Zwei-Faktor-Anmeldung schützen (der Signaturschlüssel liegt in den Secrets)

## Bald

- [ ] Fremde GitHub Actions auf feste Commits pinnen, besonders `tj-actions/changed-files` (2025 kompromittiert);
      „Verify dependency chain“ ggf. ganz entfernen
- [ ] 16-KB-Speicherseiten: `librclone.so` in der APK prüfen
- [ ] Konto für die Android-Entwickler-Verifizierung (begrenzte Verteilung), ab 2027 weltweit relevant
- [ ] F-Droid-Repo auf dem Homeserver einrichten (Stack `fdroid` in docker-stacks)

## Bisync ausbauen

- [ ] Knopf „Bisync zurücksetzen“ (heute: Task neu anlegen)
- [ ] Probelauf (`--dry-run`) vor dem ersten Abgleich
- [ ] Verständliche Meldungen bei Konflikten und Abbruch (z. B. zu viele Löschungen)
- [ ] Erst nach gründlichem Test: PR an newhinton/Round-Sync (#17), von Branch `feature/bisync`

## Später

- [ ] rclone und Go regelmäßig prüfen und anheben (`gradle.properties`)
- [ ] Ziel-SDK von 34 anheben (Oberfläche und Hintergrunddienste prüfen)
- [ ] Android-Bibliotheken aktualisieren
