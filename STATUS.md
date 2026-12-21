# Wie weit ist Syncline?

**1 von 6 Schritten zum Daily Driver geschafft.** Als Nächstes: bekannte Fehler beheben.

| 1 | 2 | 3 | 4 | 5 | 6 | Ziel |
|:-:|:-:|:-:|:-:|:-:|:-:|:-:|
| ✅ | 👉 | ⬜ | ⬜ | ⬜ | ⬜ | 🏁 |
| Fundament | **Fehler beheben** | Sync beweisen | Android testen | Sicherheitsnetz | Probebetrieb | Daily Driver |

> ⚠️ **Bis zum Ziel:** Für wichtige Daten nur „Kopieren“ benutzen und ein Backup behalten.

**So liest du die Tabellen**

| Zeichen | Bedeutung |
|---|---|
| ✅ 🔨 ⬜ | fertig, in Arbeit, offen |
| 🟦 | klein: eine einzelne Änderung |
| 🟦🟦 | mittel: mehrere Änderungen mit Tests |
| 🟦🟦🟦 | groß: ein ganzer Umbau |

Die Größen sind geschätzt. Stand: 21.12.2026, veröffentlichte Version: 0.1.0.

---

## ✅ Schritt 1: Fundament (4 von 4)

**Ergebnis:** Syncline ist eine eigene, schlanke App, die sich installieren lässt.

| | Aufgabe | Was es bedeutet | Arbeit | Wer |
|:-:|---|---|---|---|
| ✅ | Eigene App mit eigenem Namen | Lässt sich neben Round Sync installieren | 🟦🟦 | Claude |
| ✅ | Ballast entfernt | Datei-Explorer, Streaming und Absturzberichte sind raus, der Code ist rund 40 % kleiner | 🟦🟦🟦 | Claude |
| ✅ | Beidseitiger Sync eingebaut | Vorhanden, aber noch nicht in der Praxis bewiesen | 🟦🟦🟦 | Claude |
| ✅ | Version 0.1.0 veröffentlicht | Jede Änderung auf `main` wird automatisch gebaut und geprüft | 🟦 | Claude und du |

## 👉 Schritt 2: Bekannte Fehler beheben (0 von 5)

**Ergebnis:** Ein leerer Ordner löscht nichts mehr, und Zeitpläne laufen pünktlich. Wird Version 0.1.1.

| | Aufgabe | Was es bedeutet | Arbeit | Wer |
|:-:|---|---|---|---|
| ⬜ | Löschschutz beim einseitigen Sync | Ein leerer oder gesperrter Ordner darf nie die andere Seite leeren | 🟦🟦 | Claude |
| ⬜ | Zeitpläne zur richtigen Uhrzeit | Heute kann ein Plan für 23:15 um 14:15 starten | 🟦 | Claude |
| ⬜ | Ohne Netz später nachholen | Heute fällt der Lauf bis zum nächsten Termin aus | 🟦 | Claude |
| ⬜ | Keine doppelten Läufe | Derselbe Task darf nicht zweimal gleichzeitig laufen | 🟦 | Claude |
| ⬜ | Zeitpläne auch nachts | Läuft im Ruhezustand und ohne die Berechtigung für genaue Alarme | 🟦 | Claude |

## ⬜ Schritt 3: Beweisen, dass nichts verloren geht (0 von 3)

**Ergebnis:** Echte Syncs gegen eine echte Nextcloud, automatisch bei jeder Änderung. Das ist der wichtigste Schritt.

| | Aufgabe | Was es bedeutet | Arbeit | Wer |
|:-:|---|---|---|---|
| ⬜ | Teststrecke mit echtem rclone | Dieselbe rclone-Version wie in der App, dazu eine Test-Nextcloud | 🟦🟦 | Claude |
| ⬜ | Acht feste Prüfungen | Ändern, löschen, Konflikt, Umlaute, große Dateien, Abbruch mitten im Lauf | 🟦🟦 | Claude |
| ⬜ | Zufallstest | Verändert wahllos Dateien auf beiden Seiten und prüft, dass kein Inhalt verschwindet | 🟦🟦 | Claude |

## ⬜ Schritt 4: Auf Android testen (0 von 4)

**Ergebnis:** Auch das ist geprüft, was nur auf einem Android-System schiefgehen kann.

| | Aufgabe | Was es bedeutet | Arbeit | Wer |
|:-:|---|---|---|---|
| ⬜ | Virtuelles Handy im automatischen Test | Installiert und startet die App auf mehreren Android-Versionen | 🟦🟦 | Claude |
| ⬜ | Zeitplan, Neustart und Abbruch | Der Sync macht danach sauber weiter | 🟦🟦 | Claude |
| ⬜ | Sehr lange Syncs | Android stoppt Hintergrund-Syncs nach 6 Stunden. Der nächste Lauf muss sauber weitermachen | 🟦🟦 | Claude |
| ⬜ | Änderungszeiten von Dateien | Daran erkennt der Sync, was neu ist | 🟦 | Claude |

## ⬜ Schritt 5: Sicherheitsnetz einbauen (0 von 3)

**Ergebnis:** Selbst wenn etwas schiefgeht, sind Dateien geschützt oder wiederherstellbar. Wird Version 0.2.

| | Aufgabe | Was es bedeutet | Arbeit | Wer |
|:-:|---|---|---|---|
| ⬜ | Probelauf vor dem ersten beidseitigen Sync | Du siehst, was passieren würde, bevor es passiert | 🟦🟦 | Claude |
| ⬜ | Strengere Löschgrenze | Heute stoppt der beidseitige Sync erst, wenn mehr als die Hälfte gelöscht würde | 🟦 | Claude |
| ⬜ | Sicherungsordner | Gelöschtes und Überschriebenes wird aufgehoben. Ob rclone das hier kann, wird zuerst geprüft | 🟦🟦 | Claude |

## ⬜ Schritt 6: Zwei Wochen Probebetrieb (0 von 2)

**Ergebnis:** Kein Datenverlust, kein verpasster Lauf: Syncline ist dein Daily Driver. 🏁

| | Aufgabe | Was es bedeutet | Arbeit | Wer |
|:-:|---|---|---|---|
| ⬜ | SD-Karte und Akku-Optimierung prüfen | Das kann nur ein echtes Handy zeigen | 🟦 | **Du** |
| ⬜ | Zwei Wochen mit einer Kopie deiner Daten | Wenig Arbeit, aber Wartezeit | 🟦 | **Du** |

---

## Danach: der Umbau bis 1.0

**Darauf musst du nicht warten.** Die App soll vorher schon zuverlässig laufen. Der Umbau macht sie moderner und leichter zu pflegen, und die Tests aus Schritt 3 passen dabei auf.

| | Umbau | Was du davon hast | Arbeit |
|:-:|---|---|---|
| ⬜ | Aufräumen und moderne Werkzeuge | Du merkst nichts, spätere Änderungen werden einfacher | 🟦🟦 |
| ⬜ | Verbindung zu rclone neu | Fehler werden klarer erklärt | 🟦🟦 |
| ⬜ | Sync-Steuerung und Datenbank neu | Übersteht Abstürze, jeder Task bekommt einen Verlauf. Tasks musst du einmal neu anlegen | 🟦🟦🟦 |
| ⬜ | Komplett neue Oberfläche | Moderne Bildschirme, einfache Nextcloud-Anmeldung. Der größte sichtbare Unterschied | 🟦🟦🟦 |
| ⬜ | Android 17 und 18 | Läuft auch mit den neuen Android-Regeln | 🟦🟦 |
| ⬜ | Feinschliff und Version 1.0 | Anleitung, Store-Seite, Sicherheitsdurchsicht und eine letzte Beta | 🟦🟦 |

Technische Details: [docs/PLAN.md](docs/PLAN.md). Offene Fehler mit Fundstellen: [ROADMAP.md](ROADMAP.md).
