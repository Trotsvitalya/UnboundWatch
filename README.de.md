# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · **Deutsch** · [Français](README.fr.md)

Eine unabhängige Android-App für die Blackview X20, die offline funktioniert. Diese Entwicklungsversion sucht nach Bluetooth-LE-Geräten, zeigt deren Dienste an und fragt den Akkustand ab. Bei kompatiblen Geräten kann sie auch die Schrittzahl lesen.

**Erster Test mit einer X20.** UnboundWatch hat den Akkustand und die Schrittzahl einer Blackview X20 mit der Firmware `MOY-J602-2.0.0` angezeigt. Die Genauigkeit der Werte, die erneute Verbindung und die Ersteinrichtung ohne Iowolite sind noch zu prüfen.

## Ausprobieren

1. Verwende ein Smartphone mit Android 8.0 oder neuer und Bluetooth LE. Behalte die bestehende Kopplung bei, beende Iowolite und aktiviere das Display der Uhr.
2. Tippe auf **Meine Uhr suchen**, erlaube den Zugriff auf Geräte in der Nähe und wähle deine X20 aus. Unter Android 8–11 musst du für die Suche den Standortzugriff erlauben und den Standort aktivieren.
3. Prüfe den Akkustand und den Zeitpunkt der Messung. **Aktualisieren** fragt den Wert erneut ab. Wenn die Schrittzahl lesbar ist, erscheint nach der Akkuabfrage **Schritte lesen (experimentell)**.
4. Im Menü oben rechts kannst du die Sprache wechseln oder zur Systemsprache zurückkehren.

Die App trennt die BLE-Verbindung im Hintergrund. Sie hält Messwerte im Arbeitsspeicher, benötigt keinen Internetzugriff und ändert keine Einstellungen der Uhr. Verlauf, Schlaf und Herzfrequenz werden noch nicht synchronisiert.

## Erstellen und testen

Erforderlich sind JDK 17, Android SDK Platform 34 und Build Tools 34.0.0. Setze `ANDROID_HOME` oder trage `sdk.dir` in `local.properties` ein. Der Gradle Wrapper ist enthalten.

**Windows (PowerShell)**

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

**Linux / macOS**

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Die Entwicklungs-APK liegt unter `app/build/outputs/apk/debug/app-debug.apk`.

[Projektplan](ROADMAP.md) · [Protokoll](docs/protocol.md) · [Gerätetest](docs/device-tests.md)
