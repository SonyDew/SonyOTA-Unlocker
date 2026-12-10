# SonyOTA Unlocker 1.0.0

**ROOT ACCESS IS REQUIRED FOR UNLOCKING.**  
No rootless unlocking methods are supported.  
Carrier detection and diagnostic features are available without root.

**Zum Freischalten ist Root-Zugriff erforderlich.** Die Diagnose funktioniert ohne Root. [English](README.md) · [Русский](README.ru.md)

SonyOTA Unlocker ist ein kostenloses Open-Source-Werkzeug von [SonyDev](https://sonydev.de). Die OTA-Betreiberbindung betrifft den Update-Kanal. Ein SIM-Lock beschränkt die SIM-Nutzung. Die Bootloader-Sperre steuert die Freigabe von Boot-Images.

1. App öffnen und OTA-Kanal sowie Kompatibilität prüfen.
2. **Root-Zugriff prüfen** wählen und den Zugriff im Root-Manager erlauben.
3. **Freischalten** wählen und bestätigen. Die App sichert die Originalwerte, ändert zwei OTA-Eigenschaften und prüft das Ergebnis.
4. Die Speicherung per Neustart prüfen oder den Xiaomi-Updater öffnen. Die Originalsicherung lässt sich als JSON exportieren und mit Root auf der passenden Gerätekonfiguration wiederherstellen.

Nach einer bestätigten Änderung muss Root für die bestehende Konfiguration nicht aktiv bleiben. Nach einem Werksreset, erneuter Provisionierung oder späteren Updates können sich die Werte ändern. Xiaomi entscheidet, welche OTA-Updates angeboten werden.

Der Root-Befehlstest wurde auf einem Xiaomi 14 Global (houji) mit Telefónica Deutschland und KernelSU durchgeführt. Andere Geräte, Betreiber und Firmwarestände gelten als experimentell. [Kompatibilität](README.md#compatibility) · [Build und Signierung](BUILD.md) · [Datenschutz](PRIVACY.md) · [Mitwirkende](CREDITS.md)
