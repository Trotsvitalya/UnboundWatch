# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · **Deutsch** · [Français](README.fr.md) · [Polski](README.pl.md)

Ein unabhängiger Android-Begleiter für die **Blackview X20**. Verbinde die Uhr per Bluetooth, prüfe Akku und Aktivität, sieh dir deinen Schlaf an und installiere Zifferblätter. Bluetooth-Synchronisierung und der lokale Verlauf funktionieren ohne Konto.

[**APK herunterladen**](https://github.com/Trotsvitalya/UnboundWatch/releases/download/v0.3.17-dev/UnboundWatch-0.3.17-dev.apk) · [Version 0.3.17](https://github.com/Trotsvitalya/UnboundWatch/releases/tag/v0.3.17-dev) · [Bildschirmvorschau](docs/screenshots/README.md) · [Änderungen](CHANGELOG.md)

## Funktionen

- Akkustand, Schritte, letzte Synchronisierung, automatischer Verbindungsaufbau, Hintergrundmodus und Android-Widget.
- Diagramme nach Tag, Woche, Monat oder Jahr mit Skala, Höchstwert und Durchschnitt. **Mehr → Tagesziel** legt die Obergrenze für Schritte und Kalorien fest.
- Eigener Schlafbereich mit früheren Nächten. Tippe auf eine Phase, um die Uhrzeit und Dauer zu sehen.
- MoYoung-Katalog, lokale BIN-Dateien und ein Studio für Foto-Zifferblätter. Ein Einzelbild aus einem GIF lässt sich als Hintergrund verwenden.
- Ausgewählte Benachrichtigungen, Wetter, Mediensteuerung, Kamera, Bluetooth-Anrufsetup in Android und GPS-Spaziergänge mit GPX-Export.

## Installation

1. Lade die APK unter **Assets** herunter. Du brauchst Android 8 oder neuer und Bluetooth Low Energy.
2. Behalte die bestehende Kopplung, schließe die andere Begleit-App und öffne **Start → Uhr suchen**. Aktiviere auf Android 8–11 die Standortdienste für die Suche.
3. Wähle die X20 und prüfe Akku und Schritte. Die Registerkarte für die Uhr enthält die Einstellungen für Steuerbefehle und Zifferblätter.

Das Auslesen von Akku und Schritten sowie die Installation eines Katalog- und eines Foto-Zifferblatts wurden auf einer X20 mit `MOY-J602-2.0.0` erprobt. Weitere Hardwarevarianten und die Ersteinrichtung brauchen zusätzliche Tests.

## Build und Tests

Vorausgesetzt werden JDK 17, Android SDK Platform 34 und Build Tools 34.0.0. Setze `ANDROID_HOME` oder trage `sdk.dir` in `local.properties` ein. Die APK liegt unter `app/build/outputs/apk/debug/app-debug.apk`.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

[Installationshilfe](docs/installation.md) · [Daten und Berechtigungen](docs/privacy.md) · [Roadmap](ROADMAP.md) · [Gerätetests](docs/device-tests.md) · [Mitwirken](CONTRIBUTING.md) · [Problem melden](https://github.com/Trotsvitalya/UnboundWatch/issues/new/choose)
