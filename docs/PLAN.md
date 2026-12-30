# Plan: Syncline

Stand: 30.12.2026 · veröffentlicht: 0.8.2

**Das Ziel:** Ordner auf dem Handy und in der Nextcloud bleiben gleich. Von allein, ohne Datenverlust, und man versteht jederzeit, was passiert ist.

**Der Weg:** Die App wird neu gebaut. Der Motor bleibt rclone. Aus dem alten Code übernehmen wir das Wissen, nicht das Gerüst.

## 1. Wo stehen wir?

**3 von 6 Etappen geschafft.** Die neue Oberfläche ist gebaut und auf dem Handy ausprobiert. Jetzt läuft der Probebetrieb: die App zwei Wochen lang normal benutzen.

| | Etappe | Was du danach hast | Version | Arbeit | Erledigt |
|:-:|---|---|---|---|---|
| ✅ | **1. Fundament** | Eigene, schlanke App, die sich installieren lässt | 0.1.0 | 🟦🟦🟦 | 4 von 4 |
| ✅ | **2. Neuer Motor** | Bewiesen: Der Sync verliert nichts | intern | 🟦🟦🟦 | 6 von 6 |
| ✅ | **3. Neuer Android-Teil** | Läuft pünktlich im Hintergrund, übersteht Abbruch und Neustart | intern | 🟦🟦🟦 | 7 von 7 |
| 🔨 | **4. Neue Oberfläche** | Eine richtig schicke, einfache App, in der alles bedienbar ist. Der alte Code ist weg | 0.5 | 🟦🟦🟦 | 11 von 11 |
| 🔨 | **5. Probebetrieb** | 🏁 **Daily Driver** | 0.9 | 🟦🟦 + 2 Wochen | 2 von 4 |
| 🔨 | **6. Feinschliff** | Fertige App, auch für andere | 1.0 | 🟦🟦 | 5 von 6 |

✅ fertig und geprüft · 🔨 in Arbeit · 👉 als Nächstes · ⬜ offen.
🟦 klein: eine einzelne Änderung · 🟦🟦 mittel: mehrere Änderungen mit Tests · 🟦🟦🟦 groß: ein ganzer Umbau. Größen sind geschätzt.

> ⚠️ **Version 0.1.0 nicht mehr benutzen.** Sie hat gefährliche Fehler (Abschnitt 5). 0.5.0 ersetzt sie.

## 2. Die Etappen im Einzelnen

### ✅ Etappe 1: Fundament

| | Aufgabe | Arbeit |
|:-:|---|---|
| ✅ | Eigener Name, eigene App-ID, neben Round Sync installierbar | 🟦🟦 |
| ✅ | Datei-Explorer, Streaming und Absturzberichte entfernt (rund 40 % weniger Code) | 🟦🟦🟦 |
| ✅ | Beidseitiger Sync (Bisync) als erste, unbewiesene Fassung | 🟦🟦🟦 |
| ✅ | Automatischer Bau und Release | 🟦🟦 |

### ✅ Etappe 2: Neuer Motor

Reines Kotlin ohne Android. Läuft und testet sich auf jedem Rechner.

| | Aufgabe | Was es bedeutet | Arbeit |
|:-:|---|---|---|
| ✅ | Neues Projektgerüst | Aktuelle Bauwerkzeuge, Module `engine` und neue `app` neben dem alten Code | 🟦🟦 |
| ✅ | Bau-Skript für rclone neu | Kurz, reproduzierbar, bricht bei falscher Go-Version ab (Abschnitt 5) | 🟦 |
| ✅ | Eine einzige rclone-Schnittstelle | Baut Befehle, startet und stoppt rclone, liest dessen Meldungen | 🟦🟦 |
| ✅ | Regeln: Darf dieser Lauf starten, darf er löschen? | Für alle Betriebsarten, nicht nur für Bisync | 🟦🟦 |
| ✅ | Prüfungen S1 bis S10 gegen eine echte Nextcloud | Bei jeder Änderung automatisch (Abschnitt 6) | 🟦🟦 |
| ✅ | Zufallstest | Verändert wahllos beide Seiten und prüft, dass kein Inhalt verschwindet | 🟦🟦 |

**Fertig, wenn:** Alle Prüfungen und der Zufallstest sind gegen Nextcloud grün, und die Laufzeit mit 10.000 Dateien ist gemessen.

**Nachweis (22.12.2026):** 140 Prüfungen und 8 Zufallsfälle grün bei jedem Push, 60 von 60 Zufallsfällen im Nachtlauf. Gegenprobe: Ein absichtlich eingebauter Fehler wird gefunden, und sein Startwert wiederholt ihn. Laufzeiten in Abschnitt 5.

### ✅ Etappe 3: Neuer Android-Teil

| | Aufgabe | Was es bedeutet | Arbeit |
|:-:|---|---|---|
| ✅ | Neue Datenbank | Tasks, Zeitpläne, Verlauf. Alte Tasks werden nicht übernommen | 🟦🟦 |
| ✅ | Neuer Sync-Ablauf | rclone läuft auf Android, lässt sich sauber stoppen und hält die Speichergrenzen aus (gemessen). Übersteht Abbruch, Neustart und das 6-Stunden-Limit. Ohne Netz wird nachgeholt | 🟦🟦🟦 |
| ✅ | Zeitpläne | Uhrzeit, Intervall, nur WLAN, nur beim Laden | 🟦🟦 |
| ✅ | Sync bei neuen Dateien | Fotos gehen kurz nach der Aufnahme hoch, nicht erst nachts | 🟦🟦 |
| ✅ | Sicherheitsnetz | Pflicht-Probelauf vor dem ersten Bisync, strenge Löschgrenze, Sicherungsordner für Gelöschtes und Überschriebenes | 🟦🟦 |
| ✅ | Neue Benachrichtigungen | Leise bei Erfolg, laut bei Problemen, mit funktionierendem „Wiederholen“ | 🟦 |
| ✅ | Virtuelle Handys im automatischen Test | Android 13 bis 17, dazu die Beta von 18. Nachts und vor einer neuen Version | 🟦🟦 |

**Nachweis (23.12.2026)**

- Android 13 bis 17 und die Beta von 18, [Nachtlauf 51233252208](https://github.com/chandrilan/syncline/actions/runs/51233252208): Ein geplanter Lauf mit 10.000 Dateien wird hart beendet, das Handy neu gestartet, danach sind beide Seiten gleich. Ebenso nach Netzverlust, ohne Netz, bei „nur WLAN“ und „nur beim Laden“, ab Android 15 auch nach dem Zeitlimit und ab 17 über der Speichergrenze. rclone brauchte höchstens rund 120 MB.
- Beendet Android nur die App, läuft es ohne Neustart von allein weiter: 24 von 24 Mal auf Android 14, 16, 17 und der Beta von 18, [Kurztest 51225675346](https://github.com/chandrilan/syncline/actions/runs/51225675346).
- Uhrzeiten, neue Dateien, Pflicht-Probelauf, Löschgrenze, Benachrichtigungen und „Wiederholen“: Prüfungen auf jedem dieser Handys. Intervalle: Prüfung ohne Handy.
- Noch auf keinem echten Handy gelaufen, das kommt in Etappe 5.

**Fertig, wenn:** Ein geplanter Lauf wird im Emulator mitten drin beendet, das Gerät neu gestartet, und danach sind beide Seiten gleich.

### 🔨 Etappe 4: Neue Oberfläche (0.5)

**Anspruch:** Sie soll wirken wie aus 2028, nicht wie ein rclone-Formular. Was das heißt:

- **Ein Blick genügt.** Die Startseite antwortet auf eine Frage: Ist alles sicher? Der Zustand ist groß und lebendig gezeichnet, nicht in Tabellen versteckt.
- **Bewegung erklärt.** Laufende Syncs fließen sichtbar in ihre Richtung, Karten wachsen beim Antippen zur Detailansicht, dazu feines Vibrieren. Weich gefedert, abschaltbar, ohne spürbaren Akkuverbrauch.
- **Eigener Charakter.** Die Mulde aus dem Icon wird zum Leitmotiv. Dazu Material 3 Expressive. Farben, Hell/Dunkel, Schriftgröße und Bewegung kommen von Android, auf Wunsch das Blau aus dem Icon. Orange heißt immer: Du bist dran.
- **Überall zu Hause.** Fortschritt live in der Benachrichtigung, Widget, Schnelleinstellungs-Kachel, Tablet und Faltgerät.
- **Alles ist bedienbar.** Jede Funktion des Motors hat einen Platz in der Oberfläche, nichts geht nur über Dateien oder Befehle.
- **Drei Ebenen.** Oben einfach, darunter „Erweitert“, ganz unten „Alle Details“. Wer nichts davon braucht, sieht es nie.

| | Aufgabe | Was es bedeutet | Arbeit |
|:-:|---|---|---|
| ✅ | Klickbarer Entwurf | Du siehst und änderst die App, bevor sie programmiert wird. [prototype.html](design/prototype.html), am 22.12.2026 von dir angenommen | 🟦🟦 |
| ✅ | Designsystem | Farben, Schrift, Formen, Bewegung und Bausteine, hell und dunkel, einmal festgelegt. Bei jedem Test werden alle Seiten gezeichnet und mit [gespeicherten Bildern](../app/src/test/pictures) verglichen | 🟦🟦 |
| ✅ | Startseite | Eine Zeile pro Ordner: alles gut, läuft gerade, braucht dich. Belegt mit Bildern für hell, dunkel, Systemfarben, große Schrift, viele Ordner und jeden Zustand | 🟦🟦 |
| ✅ | Nextcloud verbinden | Anmelden im Browser, kein Passwort in der App. WebDAV per Formular. Gebaut, der Ablauf ist gegen einen nachgebauten Server getestet. Am 23.12.2026 auf einem Pixel 9a mit einer echten Nextcloud angemeldet. Dabei fehlte die Rückmeldung beim Suchen, und die Suche blieb manchmal hängen. Mit 0.7.1 öffnet sich der Browser beim ersten Mal, braucht aber noch rund 10 Sekunden. Mit 0.7.2 ist es genauso. Die App misst jetzt, was so lange dauert, und schreibt es in den Fehlerbericht. Die 10 Sekunden bleiben so (von dir entschieden am 29.12.2026) | 🟦🟦 |
| ✅ | SFTP, SMB, S3 und Ähnliche verbinden | Die App baut die Formulare aus rclones eigener Anbieterliste. Google Drive, OneDrive und Dropbox sind ausgegraut: „noch nicht unterstützt“. Gebaut, die Formulare sind getestet. Der Betreiber hat keinen solchen Speicher (23.12.2026), deshalb bleibt es bei den Testservern, gegen die Sync und Selbsttest laufen | 🟦🟦 |
| ✅ | Sync einrichten | In drei Schritten: Ordner, Richtung, wann. „Erweitert“: Filter, Löschgrenze, Konfliktregel, Sicherungsordner, WLAN, Laden, Folge-Sync. Gebaut und auf dem Handy benutzt. Ein Sync, dessen Vorschau löschen wollte, ließ sich nicht einrichten. Das ist behoben und klappt auf dem Handy (23.12.2026, Hochladen mit Löschen). Beim ersten Start lassen sich Speicher und Ordner mit „Später einrichten“ überspringen | 🟦🟦 |
| ✅ | Verlauf und Fehler | Was wurde kopiert, geändert, gelöscht. Fehler mit Lösung statt Code. Jeder Fehler des Motors hat einen Text und mindestens einen Knopf, das erzwingt der Compiler | 🟦🟦 |
| ✅ | Konflikte lösen | Beide Fassungen nebeneinander, jede mit einem Tipp zu öffnen, auch in einer anderen App. Du wählst eine oder behältst beide. Gebaut, das Lösen ist mit echtem rclone getestet. Auf dem Handy des Betreibers ausprobiert, auch das Öffnen in anderen Apps (23.12.2026) | 🟦🟦 |
| ✅ | Fehlerbericht als Datei | Alles zur Fehlersuche in einer Datei, die du vor dem Teilen lesen kannst. Passwörter, Server, Benutzer, Ordner- und Dateinamen sind geschwärzt. Gleiche Namen bekommen denselben Platzhalter, damit man Abläufe nachvollziehen kann. Die App verschickt nie etwas von allein. Tests prüfen, dass nichts durchrutscht. Nur Wörter, die rclone selbst benutzt, bleiben stehen, alles andere wird ersetzt | 🟦🟦 |
| ✅ | Einstellungen und „Alle Details“ | Probelauf, Neuabgleich, Import und Export. Dazu offen einsehbar: genauer rclone-Befehl, vollständiges Protokoll, letzter gemeinsamer Stand, nächster Start und Grund für jedes Warten. Kopierbar, Zugangsdaten geschwärzt. Export und Import klappen auf dem Handy des Betreibers (23.12.2026) | 🟦🟦 |
| ✅ | Umschalten | Neue App ersetzt die alte, alter Code und `safdav` sind gelöscht. Verbindungen bleiben erhalten, auch dafür gibt es Tests. Releases entstehen jetzt aus der neuen App und landen von selbst bei F-Droid. Ein Update über die alte App wurde auf keinem Handy probiert, der Betreiber hält es für unwichtig (23.12.2026). Der alte Code bleibt in der Git-Historie (entschieden am 23.12.2026) | 🟦🟦 |

**Fertig, wenn:** Keine alte Datei ist übrig, du richtest ohne Anleitung einen Sync ein, jede Funktion des Motors ist in der Oberfläche erreichbar, und du findest sie schick.

### 🔨 Etappe 5: Probebetrieb (0.9) 🏁

Du benutzt die App einfach. Prüfen und Protokollieren macht sie selbst.

| | Aufgabe | Was es bedeutet | Wer | Arbeit |
|:-:|---|---|---|---|
| ✅ | Selbsttest in der App | Ein Knopf testet auf deinem Handy mit einem Wegwerf-Ordner alles: Änderungszeiten, SD-Karte, Löschen, Konflikt, Abbruch, Hintergrundlauf. Am Ende steht ein Bericht. Gebaut. Er findet absichtlich eingebaute Fehler und besteht mit echter Nextcloud, SFTP, SMB und S3 ([CI-Lauf 51212428695](https://github.com/chandrilan/syncline/actions/runs/51212428695)). Auf virtuellen Handys mit Android 13 und 17 besteht er auch bei geschlossener App ([CI-Lauf 51226491694](https://github.com/chandrilan/syncline/actions/runs/51226491694)). Nur der Abbruch ließ sich auf Android 17 nicht prüfen, die Übertragung war zu schnell. Auf deinem Handy hast du ihn mit einer früheren Version gemacht, alles war grün (von dir gemeldet am 24.12.2026) | Claude | 🟦🟦 |
| ✅ | Selbstüberwachung | Die App vergleicht regelmäßig beide Seiten und meldet verpasste Läufe mit Grund, etwa die Akku-Optimierung. Verglichen werden einmal am Tag nach einem Lauf Namen, Größen und Änderungszeiten, nicht der Inhalt. Zu spät heißt: mehr als eine Stunde. Gebaut und getestet. Auf deinem Handy laut Fehlerbericht vom 29.12.2026: 80 von 80 Starts pünktlich, Wartezeiten mit Grund vermerkt, 3 Vergleiche beider Seiten | Claude | 🟦🟦 |
| ⬜ | Zwei Wochen mit einer Kopie deiner Daten | Der Selbsttest ist bestanden, jetzt normal benutzen | **Du** | rund 5 Minuten |
| ⬜ | Gefundene Fehler beheben | Jeder bekommt einen automatischen Test | Claude | offen |

**Fertig, wenn:** Zwei Wochen ohne Datenverlust und ohne unerklärten verpassten Lauf, laut Bericht der App. Dann ist Syncline dein Daily Driver.

### 🔨 Etappe 6: Feinschliff (1.0)

| | Aufgabe | Arbeit |
|:-:|---|---|
| ✅ | Design-Durchgang: Bewegung, Tablet, Vorlesefunktion, große Schrift. Alle Seiten sind mit doppelter Schriftgröße, auf Tablet-Breite und die Startseite im Querformat durchgesehen. Was abgeschnitten, verrutscht oder falsch vorgelesen war, ist behoben und mit Bildern und einem Test abgesichert (24.12.2026). Bewegung und TalkBack werden nicht eigens auf deinem Handy geprüft (entschieden am 30.12.2026) | 🟦🟦 |
| ✅ | `docs/ANDROID-API-MATRIX.md` vollständig, Android 18 berücksichtigt. Alles, was sich mit der Doku und auf dem Rechner klären lässt, ist geklärt. Auf dem virtuellen Handy läuft die App auch dann, wenn ihr alle neuen Regeln von Android 18 aufgezwungen werden ([Handylauf 51487380410](https://github.com/chandrilan/syncline/actions/runs/51487380410), 24.12.2026). Versuche auf deinem Handy gibt es dafür nicht (entschieden am 30.12.2026). 1.0 wartet nicht auf das fertige Android 18, was sich dort noch ändert, kommt mit einem späteren Update (von dir entschieden am 30.12.2026) | 🟦🟦 |
| ✅ | Sicherheitsdurchsicht. Der ganze neue Code ist durchgesehen, jede gefundene Lücke mit Test behoben. Die Tests mit echten Servern und auf virtuellen Handys mit Android 13 und 17 sind grün ([CI-Lauf 51273517738](https://github.com/chandrilan/syncline/actions/runs/51273517738)). Verliert Android den Schlüssel für die Zugangsdaten, startet die App trotzdem, behält alle Syncs und bittet um eine neue Anmeldung (`ConfigStoreTest`). Ein entfernter Speicher gibt sein App-Passwort an die Nextcloud zurück (`RefusalTest`) | 🟦 |
| ✅ | Kurzanleitung und F-Droid-Seite, Deutsch und Englisch: [Anleitung](ANLEITUNG.md), [Guide](GUIDE.md), neue Texte und je fünf Bilder (24.12.2026). Auf der F-Droid-Seite erscheinen sie mit dem nächsten Release | 🟦 |
| ✅ | Sicherungsordner in der Cloud wählbar: neu in `Apps/Syncline-Backup`, sonst `.syncline`. Beim Ändern zieht das Aufbewahrte mit um. Mit Tests gebaut. Beim Versuch auf dem Handy fiel auf: Der neue Ordner war in der Cloud nicht zu sehen und Sicherungsordner fehlten in der Auswahl. Mit 0.8.1 behoben und am 29.12.2026 auf dem Handy bestätigt | 🟦🟦 |
| ⬜ | Keine bekannten Datenverlust-Fehler offen, Tag `v1.0.0` | 🟦 |

## 3. Was die App kann, und was nicht

**In 1.0:** Hochladen, Herunterladen, Beidseitig, jeweils mit klarer Wahl, ob gelöscht werden darf. Nextcloud und WebDAV mit eigener Einrichtung, dazu alle rclone-Speicher mit Zugangsdaten (SFTP, SMB, S3 und Ähnliche) über erzeugte Formulare. Getestet werden Nextcloud, WebDAV, SFTP, SMB und S3, die übrigen heißen „ungetestet“. Import einer `rclone.conf`.

**Danach:** Speicher mit Browser-Anmeldung (Google Drive, OneDrive, Dropbox), bis dahin ausgegraut sichtbar. Dazu eine kleine Remote-Ansicht (siehe [ROADMAP.md](../ROADMAP.md)).

**Nie:** Streaming, Serve, Vorschaubilder, Passwortgenerator, Telemetrie, In-App-Updater, iOS, Desktop.

## 4. Architektur

```
app/      Android. Oberfläche (Compose), Datenbank (Room), Hintergrundarbeit, Benachrichtigungen
engine/   Reines Kotlin. Modell, Regeln, rclone-Befehle, Meldungen lesen, Ablauf. Kein Android
rclone/   Bau-Skript für das rclone-Programm
```

- **Neubau neben Altbau.** Die neue App entstand als eigenes Modul, die alte blieb zum Nachschlagen baubar. Seit dem 23.12.2026 ist der alte Code gelöscht. Er steht nur noch in der Git-Historie.
- **Eine Schnittstelle zu rclone:** `RcloneClient` mit echter und Test-Fassung. Ein Lauf ist ein rclone-Prozess. Kein Daemon, kein statischer Zustand.
- **Entscheidungen sind Daten.** Regeln liefern Werte wie `Blocked(LocalFolderEmpty)`, keine Texte. Erst die Oberfläche macht daraus Deutsch oder Englisch.
- **Unveränderliches Modell** mit Typen statt Zahlen: `TwoWay`, `Upload(delete = false)` statt `6` und `3`.
- **Eine Wahrheit:** Zustand, Fortschritt und Verlauf stehen in Room. Oberfläche und Benachrichtigungen lesen dort, niemand liest Logzeilen.
- **Ein App-Prozess.** rclone ist ohnehin ein eigener Prozess. Ein zusätzlicher Prozess `:sync` kommt nur, wenn die Messung der Speichergrenzen ihn verlangt.
- **Hintergrund:** WorkManager für alles Geplante. Von Hand gestartete Läufe als nutzerinitiierte Datenübertragung, die Android ab Version 14 dafür vorsieht. Keine exakten Alarme, also auch keine Sonderberechtigung; ein Lauf darf einige Minuten später starten.
- **Zugangsdaten:** Nextcloud-App-Passwort statt Hauptpasswort. `rclone.conf` wird verschlüsselt, der Schlüssel liegt im Android-Keystore. Passwörter gehen nie als Befehlsargument an rclone.
- **Wenig Fremdcode:** kotlinx.serialization und Coroutines, kein Jackson, keine DI-Bibliothek.
- **Kein Java.** Kotlin für alles, Go nur für rclone. `safdav` entfällt: Es bedient nur einen eigenen Speichertyp, kann keine Änderungszeiten setzen und wird bei einem Sync gar nicht gestartet.

## 5. Was wir aus dem alten Code lernen

### Prüfung der Teile, die bleiben sollten

| Teil | Urteil | Warum |
|---|---|---|
| rclone 1.76.1 | ✅ bleibt | Verhält sich in den Tests wie dokumentiert |
| Bau-Skript für rclone | 🔁 neu, klein | Nutzt `exec`, das es in Gradle 9 nicht mehr gibt (AGP 9 verlangt mindestens Gradle 9.1). Meldet eine falsche Go-Version nur, statt abzubrechen. Baut immer alles neu. Die Compiler-Einstellungen sind gut und werden übernommen |
| Regeln für den lokalen Ordner | 🔁 neu, Regeln übernehmen | Inhaltlich richtig, aber nur für Bisync benutzt und fest mit Android-Texten verbunden. Die eigenen App-Ordner werden per Teilstring erkannt, `…syncline.debug` gilt so als `…syncline` |
| Fehlertexte für Bisync | 🔁 neu, Liste übernehmen | Vier Meldungen mit echtem rclone bestätigt, weitere im rclone-Quellcode gefunden. Der Fall „Änderungszeit“ ist unbelegt. Meldungen enthalten Farbcodes, die entfernt werden müssen |
| Datenmodell | ❌ neu | Tasks mit gleicher ID gelten als gleich, auch wenn sich der Inhalt unterscheidet. Eine reaktive Oberfläche könnte Änderungen übersehen |
| Benachrichtigungen | ❌ neu | „Wiederholen“ nach Abbruch startet einen Empfänger als Dienst und dürfte nichts tun |

### Wissen, das übernommen wird

| Erkenntnis | Im Neubau |
|---|---|
| Android startet Programme nur aus dem Bibliotheksordner, deshalb heißt rclone dort `librclone.so` | Übernehmen, auf Android 17 prüfen |
| Ohne `TMPDIR` schreibt Go nach `/data/local/tmp`, das ist verboten | Übernehmen (Cache-Ordner) |
| Geräte mit 16-KB-Speicherseiten brauchen passend ausgerichtete Programme | Übernehmen, im Bau automatisch prüfen |
| Hartes Beenden hinterlässt Sperren und halbe Listen | Erst freundlich stoppen (`SIGTERM`), kurz warten, dann hart |
| Liegengebliebene Sperren blockieren Bisync | `--max-lock 2m`, `--resilient`, `--recover` übernehmen |
| Der letzte gemeinsame Stand darf nicht im Cache liegen | Übernehmen. Neuer Stand bei anderen Pfaden oder Filtern |
| Nach einem kritischen Fehler nie von allein neu abgleichen | Übernehmen, der Nutzer entscheidet |
| Leere Listen nach dem ersten Lauf brauchen einen neuen Abgleich | Übernehmen, löscht nichts |
| Konfliktverlierer „löschen“ kann beide Fassungen entfernen | Weiter nicht anbieten |
| Ein gesperrter Ordner sieht aus wie ein leerer | Prüfung vor **jedem** Lauf |
| Ungenaue Alarme dürfen keinen Vordergrunddienst starten | Entfällt mit WorkManager |
| Manche Speicher lehnen das Setzen der Änderungszeit ab | Einmal pro Ordner testen und offen melden, statt still nur die Größe zu vergleichen |
| Sonderfälle für Android 6 bis 12 | Entfallen mit minSdk 33 |

### Mit echtem rclone gemessen (21.12.2026)

Version 1.76.1 unter Linux, Gegenstelle war rclones eigener WebDAV-Server. Die Messung mit Nextcloud steht darunter.

| Versuch | Ergebnis |
|---|---|
| Bisync ohne Änderung | ✅ überträgt nichts |
| Bisync, Änderung bei gleicher Größe | ✅ wird erkannt |
| Bisync, Konflikt | ✅ beide Fassungen bleiben (`conflict1`, `conflict2`) |
| Bisync, zu viele Löschungen oder leerer Ordner | ✅ bricht ab, löscht nichts |
| Sicherungsordner bei Bisync (`--backup-dir1`, `--backup-dir2`) | ✅ funktioniert auf beiden Seiten |
| Einseitiger Lauf mit den Optionen der App, gleiche Größe | ❌ Änderung wird übersehen, beim Hoch- und Herunterladen |
| Einseitiger Sync aus einem leeren Ordner | ❌ alle 10 von 10 Dateien auf dem Server gelöscht |
| Stufe der Hinweise im JSON-Log | ❌ `notice`, die App wartet auf `warning`. Dadurch bleiben Probelauf und Fortschritt leer |

### Mit echter Nextcloud gemessen (22.12.2026)

Nextcloud 35.0.4 im Container, rclone 1.76.1. Alles hier hat einen automatischen Test.

| Gefunden | Folge |
|---|---|
| Wird rclone hart beendet, kann Bisync den letzten gemeinsamen Stand verlieren, und die Probeläufe danach scheitern | Der Motor sichert den Stand vor jedem Lauf und kehrt nach einem Absturz selbst dorthin zurück |
| Nach einem harten Ende blieb ein beidseitiger Sync bis zu 2 Minuten gesperrt, weil rclone noch laufen könnte | Behoben: Die App sieht nach, ob das alte rclone noch lebt. Wenn nicht, geht es sofort weiter |
| Android merkt sich nur ab und zu, dass eine App benutzt wird. Geht das Handy am Tag der Installation einfach aus, gilt die App danach als nie benutzt, und nichts läuft, bis man sie öffnet (auf den Google-Images gefunden) | Beim normalen Neustart passiert das nicht. **Etappe 4:** um die Ausnahme von der Akku-Optimierung bitten. Sie schützt davor (gemessen auf Android 17 und der Beta von 18) |
| Beim Abbrechen schließt Java die Leitung zu rclone. rclone stirbt dann, bevor es aufräumt | Der Motor schickt nur das Stoppsignal. Android hat dafür eine eigene Fassung, geprüft auf virtuellen Handys |
| Bisync lässt nach dem Stoppsignal laufende Übertragungen bis zu 30 Sekunden zu Ende laufen und räumt erst dann auf (im Android-Emulator gefunden) | Die App wartet 45 Sekunden statt 10, bevor sie hart beendet. Sonst wäre ein gestoppter Lauf mit großen Dateien 2 Minuten gesperrt |
| Starteten zwei Aufträge im selben Moment, konnte die App hängen bleiben: Sie wartete auf Androids Auftragsverwaltung und hielt dabei die Arbeitsfäden besetzt, die diese selbst braucht. Nach einer Minute beendete Android die App, danach holte sie den Lauf nach. Je weniger Prozessorkerne, desto wahrscheinlicher (virtuelles Handy mit zwei Kernen, [CI-Lauf 51236157153](https://github.com/chandrilan/syncline/actions/runs/51236157153)) | Die App wartet jetzt, ohne einen Arbeitsfaden zu besetzen. `SafetyNetTest` stellt den Fall nach |
| Auf Android 13 durfte der Ablauftest die App nicht beenden und merkte es nicht. Der Schritt „Android beendet die App mitten im Lauf“ war dort grün, ohne etwas zu beweisen. Der Neustart des Geräts hat Läufe trotzdem mittendrin abgebrochen | `scenario.sh` beendet die App dort mit den Rechten des virtuellen Handys und prüft, ob sie wirklich weg ist |
| Android verbietet Vordergrunddienste aus dem Hintergrund, ohne einen Fehler zu melden. WorkManager hält den Lauf dann trotzdem für geschützt und stoppt ihn nicht mehr, wenn WLAN oder Netz wegfallen (im Android-Emulator gefunden) | Die App fordert den Dienst nur an, wenn sie sichtbar ist oder von der Akku-Optimierung ausgenommen. Mit Dienst überwacht sie „nur WLAN“ und „nur beim Laden“ selbst. Ohne Dienst läuft ein Sync in Stücken von etwa 10 Minuten. **Etappe 4:** Beim Einrichten um die Akku-Ausnahme bitten, sonst wird eine einzelne Datei, die länger als 10 Minuten braucht, nie fertig |
| Ab Android 15 verliert eine App im Hintergrund nach Sekunden das Netz, wenn Android sie nicht selbst für einen Auftrag geweckt hat. WorkManager startet fällige Läufe aber auch dann, wenn die App aus anderem Grund wach ist, und verdoppelt nach jedem Abbruch die Pause | Die Pause wächst nur noch um 10 Sekunden je Abbruch. Der Test weckt die App beim Warten nicht mehr |
| Beendet Android die App mitten im Lauf, hält es den Lauf manchmal weiter für aktiv und startet ihn nicht neu (über 15 Minuten, gefunden auf Android 14, 16, 17 und der Beta von 18) | Während eines Laufs stellt sich die App einen Wecker. Er klingelt nach 3 bis 13 Minuten. Ist die App dann nicht mehr da, wacht sie auf und setzt den Lauf fort |
| Die Beta 2 von Android 18 vergisst manchmal Arbeit, die erst später starten soll. Zweimal wartete der letzte Teil des Selbsttests über 13 Minuten, weil Android sich dafür keinen Wecker gestellt hatte. Auch geplante Syncs trifft es: In zwei Läufen war der Sync 16 Minuten nach seiner Zeit noch nicht gestartet ([Test 51309005374](https://github.com/chandrilan/syncline/actions/runs/51309005374)) | Die App stellt sich für den nächsten geplanten Sync selbst einen ungenauen Wecker, 5 bis 15 Minuten nach der Zeit. Hat Android den Sync dann nicht gestartet, holt sie ihn nach. Eine Berechtigung braucht das nicht |
| Kann rclone einen Zielordner kurz nicht auflisten, hält es dessen Dateien für fehlend und überschreibt sie ohne Sicherungskopie. Vom Zufallstest gefunden | Fehler in rclone. Unser Bau ändert die Stelle (`rclone/build.gradle.kts`) und bricht ab, wenn sie in einer neuen Version anders aussieht. Gemeldet als [rclone/rclone#10704](https://github.com/rclone/rclone/issues/10704). Ist er dort behoben, fällt unsere Änderung weg |
| Nextcloud meldet beim Verschieben in den Sicherungsordner manchmal einen Fehler, obwohl es geklappt hat. rclone verschob dann noch einmal, fand nichts mehr und ließ die neue Fassung weg. Ein Server, der vorher das Ziel leert, verlöre dabei sogar die Datei ([CI-Lauf 51228359702](https://github.com/chandrilan/syncline/actions/runs/51228359702)) | Fehler in rclone. Unser Bau ändert auch diese Stelle: rclone sieht erst nach, ob die Datei schon angekommen ist. Noch nicht an rclone gemeldet |
| Für das Handy sind `foto.jpg` und `Foto.jpg` dieselbe Datei, für die Cloud zwei. rclone wusste das nicht. Änderte jemand in der Cloud nur Groß- und Kleinschreibung, verschwand die Datei auf beiden Seiten und lag nur noch im Sicherungsordner. Betrifft 0.5.0 (gefunden bei der Suche nach Sonderfällen, Abschnitt 6) | Unser Bau von rclone vergleicht Namen jetzt so wie Android, auch `Straße` mit `STRASSE`. Von zwei solchen Dateien in der Cloud bleibt die zweite dort und wird nicht mitgenommen |
| Android erlaubt in Dateinamen kein `" * : < > ? \` und keinen senkrechten Strich, die Cloud schon. Solche Dateien ließen den ersten Sync scheitern („operation not permitted“, Fehlerbericht vom 23.12. mit 0.5.0, alle betroffenen Namen enthielten ein `"`). Auf virtuellen Handys mit Android 13 und 17 bestätigt | Unser Bau von rclone ersetzt sie auf dem Handy durch ähnliche Zeichen, aus `:` wird `：`. In der Cloud bleibt der Name, wie er ist |
| Wird ein Lauf mit einem Konflikt freundlich gestoppt, vergisst Bisync manche Löschungen, die noch ausstehen. Der nächste Lauf brachte die gelöschten Dateien zurück (vom Zufallstest gefunden) | Der Motor geht nach jedem unfertigen Lauf auf den Stand davor zurück. Auf Android ist das wichtig, weil Läufe im Hintergrund etwa alle 10 Minuten gestoppt werden |
| Nach jedem Fehler mitten im Lauf verlangt Bisync einen neuen Abgleich (vom Zufallstest gefunden) | Das ist nicht nötig, der Motor hat den Stand von vor dem Lauf. Er meldet solche Läufe jetzt als gescheitert statt als abgelehnt, und der nächste Lauf macht weiter |
| Beim Wechsel zwischen WLAN und Mobilfunk enden Verbindungen mit eigenen Meldungen. Unbekannte Meldungen galten nicht als Netzfehler | Liste ergänzt. Dazu wiederholt die App geplante Läufe auch nach unbekannten Fehlern zweimal |
| „403 Forbidden“ heißt bei Nextcloud meist: dieser Ordner ist schreibgeschützt | Gilt nicht mehr als abgelehnte Anmeldung. Sonst hielte eine einzige Freigabe alle Syncs dieses Servers an |
| Bei SMB und S3 besteht die oberste Ebene aus Freigaben oder Buckets | Der Sicherungsordner liegt dort in der Freigabe. Kein Sync nimmt Ordner namens `.syncline-backup`, `Syncline-Backup` oder `.syncline` mit |
| Android 17 begrenzt den Speicher von Apps. Darüber bremst es sie erst und beendet sie nur, wenn das nicht reicht. Die ersten Tests dazu bewiesen nichts: Die Grenze war nicht gesetzt, oder die Erwartung war falsch | rclone braucht rund 120 MB, erlaubt sind im Hintergrund etwa 1000. Der Test verlangt, dass die Grenze überschritten wird und der Lauf trotzdem fertig wird |
| Ohne Netz versucht rclone es über vier Minuten weiter | Weniger Wiederholungen, Ende nach rund einer Minute. Der nächste Lauf holt alles nach |
| Beim ersten beidseitigen Lauf wird bei gleichem Namen die ältere Fassung überschrieben | Sicherungsordner sind für beidseitige Syncs Pflicht |
| Einseitige Läufe, die löschen dürfen, kennen keine Löschgrenze in Prozent | Vor jedem solchen Lauf plant ein Probelauf die Löschungen. Erlaubt ist danach höchstens die geplante Zahl |
| Nach etwa zehn falschen Anmeldungen sperrt Nextcloud die Adresse für eine halbe Stunde, auch mit richtigem Passwort | Eigene Meldung. Nach einer abgelehnten Anmeldung läuft für diesen Server nichts mehr von allein |

**Laufzeit mit 10.000 kleinen Dateien** (Testrechner der CI, Nextcloud auf demselben Rechner; ein Handy im WLAN braucht länger)

| Lauf | Dauer |
|---|---|
| Beidseitig, erster Lauf, lädt alles hoch | 17,6 Minuten |
| Beidseitig, nichts geändert | 3 Sekunden |
| Beidseitig, 100 Änderungen | 22 Sekunden |
| Hochladen, nichts geändert | 6 Sekunden |
| Herunterladen, nichts geändert | 6 Sekunden |

Beim ersten Lauf bremst die Nextcloud: rund 9 Dateien pro Sekunde.

**Bekannte Grenzen**

- Nextcloud speichert Änderungszeiten auf die Sekunde genau. Wird eine Datei in derselben Sekunde noch einmal geändert und bleibt gleich groß, fällt das nicht auf.
- Lokaler und entfernter Pfad dürfen bei beidseitigen Syncs zusammen höchstens rund 235 Bytes lang sein. Sonst lehnt der Motor mit verständlichem Grund ab.
- Verschiebt der Motor mehrere alte Fassungen gleichzeitig in den Sicherungsordner, scheitert das selten an einem Fehler in Nextclouds Versionsverwaltung. Verloren geht nichts, aber die Datei kann bis zu einer Stunde gesperrt bleiben. Danach bringt der nächste Lauf es in Ordnung.
- Dateinamen mit zerlegten Umlauten (macOS-Schreibweise) kommen richtig an, stehen im Bericht aber teils als „neu“ statt „geändert“.

Dazu im alten Code gefunden: Zeitpläne vergleichen nur die Minute (ein Plan für 23:15 kann um 14:15 starten), und einseitige Läufe können sich überlappen. **Diese Fehler werden im alten Code nicht mehr behoben.** Jeder wird zu einem Test, den der Neubau bestehen muss (S2, S7, S10 und Tests für Zeitplan und Doppelstart).

## 6. Tests

| Ebene | Was | Wann |
|---|---|---|
| **A. Regeln** | Befehle, Regeln, Meldungen lesen, Ablauf mit Test-rclone. Sekunden | bei jedem Push |
| **B. Echtes rclone** | S1 bis S10 und Zufallstest gegen einen Nextcloud-Container, dazu S1 bis S4 gegen SFTP, SMB und S3. Der Zufallstest läuft auch auf einem Speicher mit den Regeln des Handys (S11). Der Startwert steht im Log, jeder Fehlschlag ist wiederholbar | bei jedem Push, der Zufallstest nur nachts. Nachts länger und mit der neuesten rclone-Version |
| **C. Emulator** | Zeitplan, Neustart, Abbruch, Berechtigungen, Änderungszeiten auf `/sdcard`. Die Oberfläche wird automatisch durchgeklickt und mit gespeicherten Bildern verglichen: hell, dunkel, große Schrift, Tablet | nachts und vor einer neuen Version |
| **D. Echtes Handy** | Der Selbsttest der App. Ein Tipp, der Rest läuft allein | vor größeren Releases |

| Nr. | Prüfung | Erwartung |
|---|---|---|
| S1 | Zweiter Lauf ohne Änderung | nichts wird übertragen |
| S2 | Gleiche Größe, anderer Inhalt, **in jeder Betriebsart** | wird erkannt |
| S3 | Anlegen, Ändern, Löschen auf je einer Seite | beide Seiten gleich |
| S4 | Konflikt | beide Fassungen bleiben erhalten |
| S5 | Lauf hart beendet, dann neuer Lauf | erholt sich ohne Verlust |
| S6 | Zu viele Löschungen | Abbruch mit verständlichem Fehler |
| S7 | Sperre, fehlender letzter Stand, leere Seite, **in jeder Betriebsart** | richtig gedeutet, nichts gelöscht |
| S8 | Umbenennen, Umlaute, Leerzeichen, tiefe Pfade, große Datei | korrekt |
| S9 | Netz fällt mitten im Lauf aus | wird nachgeholt, keine halben Dateien |
| S10 | Probelauf | zeigt genau das, was der echte Lauf danach tut |
| S11 | Speicher mit eigenen Regeln: Groß- und Kleinschreibung, verbotene Zeichen, lange und seltsame Namen | nichts geht verloren |

**So finden wir Sonderfälle:** Erstens auflisten, worin sich Handy und Cloud unterscheiden. Zweitens das Handy selbst fragen: `SharedStorageTest` probiert die Regeln auf jeder Android-Version aus, statt sie anzunehmen. Drittens den Zufallstest auch auf einem Speicher laufen lassen, der wie der des Handys Groß- und Kleinschreibung nicht trennt. Viertens echte Nutzung: Selbsttest, Selbstüberwachung und Fehlerberichte. Aus jedem Fund wird ein Test.

Ohne Verlust, aber nur von Hand zu lösen: Ein Name über 255 Bytes passt nicht aufs Handy, und wird in der Cloud aus einer Datei ein Ordner gleichen Namens, scheitert der Sync. Die App nennt dann die Dateien und den Ausweg, ebenso Dateien, die wegen ihres Namens in der Cloud bleiben. SD-Karten merken sich Zeiten nur auf 2 Sekunden genau und lassen Punkte am Namensende weg. Auf solchen Karten scheiterte der erste beidseitige Sync, gefunden mit einer nachgebildeten Karte. Beides ist behoben und läuft auf einer echten Kartenformatierung in den Tests mit (`NamesTest`, „an SD card“). Zu große Dateien nennt die App.

## 7. Android 17 und 18

Vollständige Liste mit Nachweisen: [ANDROID-API-MATRIX.md](ANDROID-API-MATRIX.md). Die neue App zielt von Anfang an auf die aktuelle Version, nachgerüstet wird nichts. Am wichtigsten:

- **Hintergrund-Syncs enden nach 6 Stunden** pro Tag (`dataSync`). Der Lauf muss sauber stoppen und weitermachen.
- **Speichergrenzen für Hintergrundarbeit** (Android 17 und 18). Mit rclone als Kindprozess messen.
- **Zugriff auf das Heimnetz** braucht ab Ziel-SDK 37 eine Berechtigung (`ACCESS_LOCAL_NETWORK`). Betrifft eine Nextcloud zu Hause. Gemessen: Ohne sie sieht es aus, als wäre der Server aus. **Etappe 4:** danach fragen, bevor so eine Adresse eingerichtet wird, und die Berechtigung als möglichen Grund nennen.
- **Oberfläche:** randlos, vorhersagende Zurück-Geste, keine Sperre der Ausrichtung auf großen Bildschirmen.
- **Zugriff auf alle Dateien** bleibt nötig, weil rclone echte Pfade braucht.
- **Android kann Kindprozesse beenden.** Im Emulator prüfen, dass ein langer Lauf das übersteht.

## 8. Entscheidungen

| | Frage | Entscheidung |
|:-:|---|---|
| ✅ | Name, Explorer entfernen, Oberfläche in Compose, alte Datenbank nicht übernehmen | entschieden |
| ✅ | Umbauen oder neu bauen? | Neu bauen, Wissen übernehmen |
| ✅ | Mindestversion | Android 13 (minSdk 33) |
| ✅ | Prozessoren | Nur 64 Bit: `arm64-v8a`, dazu `x86_64` für den Emulator |
| ✅ | Andere Speicher in 1.0 | Formulare für alle mit Zugangsdaten; Browser-Anmeldung ausgegraut |
| ✅ | Wie lange bleiben Sicherungskopien? | 90 Tage. Danach löscht die App sie nach einem gelungenen Sync. Ordner, die sie nicht selbst angelegt hat, rührt sie nicht an |
| ✅ | Alte App reparieren? | Nein, sie wird nicht benutzt und ersetzt |
| ✅ | Tests von Hand | So wenig wie möglich: Selbsttest in der App statt Checkliste |

## 9. Regeln für diesen Plan

- Er ist die einzige Stelle für den Fortschritt. Beginnt oder endet eine Aufgabe, ändern sich im selben Commit ihr Zeichen, die Zahl in Abschnitt 1, der Satz darüber und das Datum.
- ✅ gibt es nur mit Nachweis, zum Beispiel einem grünen Test.
- Neue Erkenntnisse aus dem alten Code kommen in Abschnitt 5, bevor die Datei gelöscht wird.

## Quellen

- Android 17: https://developer.android.com/about/versions/17/behavior-changes-17
- Android 18 Beta 1: https://developer.android.com/about/versions/18/blog-beta1
- Datenübertragung im Hintergrund: https://developer.android.com/develop/background-work/background-tasks/data-transfer-options
- Nutzerinitiierte Datenübertragung: https://developer.android.com/develop/background-work/background-tasks/uidt
- AGP 9: https://developer.android.com/build/releases/agp-9-0-0-release-notes
- Bisync: https://rclone.org/bisync/
