# Kurzanleitung

[In English](GUIDE.md)

Syncline hält einen Ordner auf dem Handy und einen Ordner in deiner Cloud gleich. Der erste ist in etwa fünf Minuten eingerichtet.
Syncline ist eine Vorabversion: Sichere wichtige Daten zusätzlich.

## Der erste Sync

1. **Installieren** über die [Installationsseite](https://chandrilan.github.io/syncline/). Nötig ist Android 13 oder neuer.
2. **Zugriff erlauben.** Ohne „Alle Dateien“ geht nichts. Benachrichtigungen melden dir Probleme. Mit „Akku ohne Beschränkung“ starten
   Syncs pünktlich, und große Dateien werden fertig.
3. **Speicher verbinden.** Bei Nextcloud gibst du die Adresse ein und meldest dich im Browser an. Syncline bekommt ein eigenes
   App-Passwort, dein richtiges sieht es nie. Für WebDAV, SFTP, SMB und S3 gibt es ein Formular.
4. **Auf + tippen** und beide Ordner, die Richtung und den Zeitpunkt wählen. „Kamera sichern“ füllt für Fotos alles aus.
5. **Vorschau ansehen.** Sie zeigt, was passieren würde, und ändert nichts. Stimmt alles, tippst du auf „Los geht’s“.

## Welche Richtung?

| | Was passiert | Gut für |
|---|---|---|
| **Hochladen** | Das Handy wird in der Cloud gesichert | Fotos |
| **Herunterladen** | Die Cloud kommt aufs Handy | Musik, Bücher |
| **Beidseitig** | Änderungen kommen auf der anderen Seite an, auch Löschungen | Dokumente, Notizen |

Beim Hochladen und Herunterladen entscheidest du, ob Löschungen übernommen werden. Wenn nicht, löscht Syncline dort nie etwas.

## Was die Startseite sagt

Jeder Ordner ist eine Schicht. Während er abgeglichen wird, füllt sie sich. **Orange heißt: Du bist dran.** Tippe auf die Schicht, dann
sagt Syncline, was los ist, und bietet Knöpfe mit der Lösung an. Halte eine Schicht gedrückt für mehr, zum Beispiel zum Pausieren.

- **Viel würde verschwinden:** Es würden mehr Dateien gelöscht, als deine Grenze erlaubt. Bisher ist nichts gelöscht. Sieh dir die Dateien an und entscheide dann.
- **Dateien mit zwei Fassungen:** Beide Seiten haben dieselbe Datei geändert. Öffne beide und behalte eine oder beide.
- **Bitte neu anmelden:** Der Server hat die Anmeldung abgelehnt. Deine Syncs bleiben, wie sie sind.

## Eine Datei zurückholen

Beidseitige Syncs heben Gelöschtes und Überschriebenes immer 90 Tage auf, die anderen, wenn du den Schalter anlässt. Es liegt auf der Seite, auf der die Datei war.

- **Auf dem Handy** im Ordner `.syncline-backup` ganz oben im Speicher.
- **In deiner Cloud** im Sicherungsordner. Gibt es einen Ordner `Apps` oder `NextcloudApps`, ist es `Syncline-Backup` darin, sonst `.syncline` ganz oben. Bei Speichern mit Freigaben (SMB, S3) ist es `.syncline-backup` in der Freigabe.

Ordner mit einem Punkt am Anfang zeigt deine Datei-App vielleicht erst, wenn du versteckte Dateien einblendest. In der Nextcloud im Browser schaltest du sie in den Einstellungen der Dateien-App ein.

**Den Sicherungsordner ändern:** Tippe unter „Speicher“ auf deine Cloud, dann auf „Sicherungsordner“, und wähle einen Ordner. Syncline legt darin `Syncline-Backup` an; wählst du selbst einen Sicherungsordner, wird genau dieser genommen. Die bisherigen Sicherungen ziehen mit um. Ein neues Handy findet den Ordner an den üblichen Stellen selbst. Hast du einen anderen Ort gewählt, stellst du ihn dort einmal ein.

## Wenn ein Sync nicht pünktlich startet

- Wann genau, entscheidet Android. Ein paar Minuten später sind normal.
- Sieh unter Einstellungen bei „Akku ohne Beschränkung“ nach. Ohne sie kann Android Syncs um Stunden verzögern.
- Von Haus aus warten Syncs auf WLAN. Das stellst du unter „Bearbeiten“, „Erweitert“ um.
- Einstellungen, „Zuverlässigkeit“ zeigt, was zu spät kam und warum. Der „Selbsttest“ probiert alles mit Wegwerf-Dateien aus.

## Wenn du Hilfe brauchst

Einstellungen, „Fehlerbericht“ schreibt alles Nötige in eine Datei. Passwörter, Server, Ordner- und Dateinamen sind geschwärzt. Lies sie,
bevor du sie weitergibst. Syncline verschickt nie etwas von allein.
