# Marke: Syncline

## Name

**Syncline** (englisch, Aussprache „SIN-kline“). Eine Syncline ist eine muldenförmige Gesteinsfalte: Schichten von beiden Seiten laufen in der Mitte zusammen. So arbeitet zweiseitiger Abgleich. Der Name enthält „sync“, ist kurz und in Suchmaschinen gut zu finden.

- Schreibweise im Fließtext: **Syncline**. Paket und Dateien: `syncline` (klein).
- `applicationId`: `io.github.chandrilan.syncline`, Debug-Build `…syncline.debug`.
- Beschreibungstext: „Reliable two-way folder sync for Nextcloud and WebDAV, powered by rclone.“
- Nicht in den Namen: „Nextcloud“ und „rclone“ (Marken Dritter). Die Beschreibung sagt, dass Syncline kein offizielles rclone-Produkt ist.

## Logo-Konzept

Drei gefaltete Schichten übereinander, wie ein Querschnitt durch eine Syncline. Die jüngste Schicht im Kern ist bernsteinfarben: der Punkt, an dem beide Seiten zusammenkommen. Die Form ist ein „V“ mit weichem Boden, ohne Buchstaben und ohne Cloud-Symbol.

| Element | Wert |
|---|---|
| Hintergrund | tiefes Blau `#0E2238` |
| äußere Schicht | `#5B8FC7` |
| mittlere Schicht | `#8FC6FF` |
| Kern | Bernstein `#FFB347` |
| Strichstärke | 7,5 von 108 (adaptives Icon, Sicherheitszone eingehalten) |
| Debug-Variante | gleiche Form, Hintergrund `#5A2D0C`, damit man sie neben dem Release-Icon erkennt |

Quelle: `docs/brand/syncline-icon.svg`. Daraus entstehen das adaptive Icon (`ic_launcher_foreground.xml`, einfarbige Ebene für Themed Icons inklusive), die Vorab-PNGs für Android 6 bis 7 und `fastlane/metadata/android/en-US/images/icon.png`.

## Später (noch nicht gemacht)

- Animation: die drei Schichten falten sich nacheinander von außen nach innen ein, der Kern leuchtet kurz auf. Nur für den Start- und den Erfolgsbildschirm, 1 bis 2 Sekunden, mit Rücksicht auf „Animationen entfernen“.
- Wortmarke: Syncline in einer geometrischen Grotesk, kleingeschrieben, die Falte als Unterstreichung.
- Screenshots für die Store-Seite, sobald die Oberfläche in Compose steht (Phase 4).
