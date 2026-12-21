# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · **Deutsch** · [Français](README.fr.md) · [Polski](README.pl.md)

**Sicherheitshinweis zu 0.3.1** — Eine X20 startete nach der Übertragung von Wetterdaten und Benachrichtigungen neu. Lassen Sie beide Funktionen in diesem Fall ausgeschaltet. Jede Verbindung beginnt im Lesemodus. Die Weiterleitung setzt eine kompatible Verbindung und eine von der Uhr gemeldete maximale Nachrichtenlänge voraus.

In **0.3.2** können Sie unter **Uhr** die Freigabe merken und die Verbindung im Hintergrund halten. Öffnen Sie **Uhr → Kamera**, lassen Sie die Vorschau geöffnet und drücken Sie den Auslöser auf der X20. Die automatische Weiterleitung nach dem Verbinden lässt sich unter **Hinweise** aktivieren.

In **0.3.3** lässt sich das Wetter unter **Uhr → Wetter** alle 30, 60 oder 180 Minuten aktualisieren. **Hinweise** bietet Regeln pro App und Ruhezeiten. Der Startbildschirm zeigt den Verbindungsstatus. Die Kamera hat einen Timer mit 3 oder 10 Sekunden. Unter **Gesundheit** bleiben Spaziergänge lokal gespeichert und können als GPX exportiert werden.

In **0.3.4** zeigt **Uhr → Zifferblätter** die gemeldeten Plätze an und prüft nach dem Wechsel das aktive Zifferblatt. Lokale Vorschaubilder und BIN-Köpfe lassen sich auf dem Telefon ansehen. Siehe die [Notizen zu X20-Zifferblättern](docs/watch-faces.md).

In **0.3.5** lassen sich lokale BIN-Dateien auf einer erkannten X20 mit JieLi-Plattform installieren. Öffnen Sie bei verbundener Uhr **Uhr → Zifferblätter → Lokale Zifferblattdateien**. Die App prüft Variante, Vorlage und Blockgröße vor der Übertragung. Siehe die [Kompatibilitätshinweise](docs/watch-faces.md).

In **0.3.6** sind Kategorien und Vorschauen aus dem aktuellen MoYoung-Katalog für die X20 wieder verfügbar.

In **0.3.7** können Sie ein MoYoung-Zifferblatt auswählen, die BIN in der App laden und nach der Kompatibilitätsprüfung installieren.

Version **0.3.8** verarbeitet X20-Antworten, die bereits bei der ersten Kompatibilitätsabfrage die Blockgröße melden. Vor dem Senden wird weiterhin die Vorlage direkt auf der Uhr geprüft.

Version **0.3.9** liest JieLi-Vorlagen und die maximale Paketgröße der Uhr, wenn die alte Zifferblattabfrage leer bleibt.

Version **0.3.10** verwendet wie Iowofit 20 ms Abstand zwischen Dateifragmenten und meldet den Grund für Übertragungsabbrüche.

Version **0.3.11** zeigt unter **Gesundheit → Schlaf** eine Zeitleiste der Schlafphasen. Tippe auf eine Phase, um ihre Uhrzeit und Dauer zu sehen, oder blättere durch synchronisierte Nächte. Die Version korrigiert außerdem die Byte-Reihenfolge der Prüfsumme, die der X20 mit Revision `JLQFNIPC1.0` bei der Zifferblattinstallation sendet.

Version **0.3.12** fragt bis zu sechs frühere Nächte von der Uhr ab und zeigt Details zu Schlafphasen und Gesundheitsmesswerten. Lies unter **Gesundheit** das Intervall der Uhr aus, um bei unterstützten Geräten den Puls oder die SpO₂ automatisch zu messen. Synchronisiere gespeicherte Messwerte für die Diagramme.

Version **0.3.13** zeigt Messwerte und Schlafintervalle direkt an der ausgewählten Diagrammposition. Beim gemeldeten JieLi-X20-Modell sendet eine Kataloginstallation nach der CRC-Prüfung die Zifferblatt-ID, aktiviert den Katalogplatz und liest beide Werte zurück.

Version **0.3.14** ergänzt unter **Uhr → Zifferblätter** einen Editor mit runder Fotovorschau, Uhrzeitfarbe, Position und zwei optionalen Feldern. Vor der Übertragung prüft die App das von der X20 gemeldete Fotoformat. **Uhr → Bluetooth-Anrufe** öffnet die Kopplungseinstellungen in Android.

In **0.3.17** zeigen die Gesundheitsdiagramme eine Skala, den Höchstwert und den Durchschnitt. Die Tagesziele für Schritte und Kalorien legen die Obergrenze ihrer Diagramme fest.

**0.3.16** bringt eine graphitfarbene Startseite mit Verbindungsstatus, Akkustand und einem Diagramm für die Schritte des Tages. Im Schlafbereich lassen sich frühere Nächte auswählen und Schlafphasen antippen. Im Zifferblattstudio sind Hintergrund, Komposition und Text in Tabs aufgeteilt. Die Installation auf der X20 bleibt unten erreichbar.

Version **0.3.15** ergänzt Hintergrundvorlagen, Verschieben und Zoomen, Drehung um 90°, Abdunklung, einen Farbring und eigene Farben. In der GIF-Vorschau lässt sich ein Bild als Hintergrund für die X20 auswählen.

UnboundWatch 0.3 ist eine unabhängige Android-App für die Blackview X20. Bluetooth-Synchronisierung, Diagramme und Verlauf funktionieren offline ohne Konto. Wetter, Zifferblattvorschau, Updatesuche und Home Assistant benötigen eine Netzwerkverbindung.

**Gerätetest** — Die vorherige Version zeigte Akkustand und Schritte auf einer X20 mit `MOY-J602-2.0.0` an. Neue Befehle, Maßeinheiten und Ersteinrichtung müssen noch getestet werden.

## Ausprobieren

1. Ab Android 8 die Kopplung beibehalten, Iowolite beenden und die Uhr aufwecken. **Meine Uhr suchen** antippen, Bluetooth-Zugriff erlauben und die X20 auswählen. Unter Android 8–11 den Standort einschalten.
2. **Synchronisieren** lädt Akkustand und Schritte. **Gesundheit** zeigt den letzten Wert je Zeitraum. Distanz, Kalorien und Schlaf sind experimentell.
3. Lassen Sie die experimentelle Steuerung zum Auslesen ausgeschaltet. Unter **Uhr** finden Sie die Geräteinformationen.
4. **Hinweise** leitet nach Freigabe nur ausgewählte Apps weiter. **Mehr** enthält Sprache, Darstellung, optionale Synchronisierung alle fünf Minuten, Sicherungen und Diagnose.

## Daten

Messwerte liegen lokal in SQLite. JSON dient zur Wiederherstellung, CSV zur Auswertung. Exporte enthalten persönliche Daten. Netzwerkzugriffe erfolgen auf Wunsch. Die Updatesuche sendet Bluetooth-Adresse und Firmwareversion an MoYoung. Die App installiert keine Firmware.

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

[Projektplan](ROADMAP.md) · [Protokoll](docs/protocol.md) · [Gerätetest](docs/device-tests.md) · [0.3](docs/0.3.md)
