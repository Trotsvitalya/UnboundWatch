# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · **Polski**

Niezależna aplikacja na Androida do zegarka **Blackview X20**. Połącz zegarek przez Bluetooth, sprawdź baterię i aktywność, przejrzyj sen i instaluj tarcze. Synchronizacja oraz lokalna historia działają bez konta.

[**Pobierz APK**](https://github.com/Trotsvitalya/UnboundWatch/releases/download/v0.3.17-dev/UnboundWatch-0.3.17-dev.apk) · [Wydanie 0.3.17](https://github.com/Trotsvitalya/UnboundWatch/releases/tag/v0.3.17-dev) · [Makiety ekranów](docs/screenshots/README.md) · [Historia zmian](CHANGELOG.md)

## Funkcje

- Bateria, kroki, ostatnia synchronizacja, automatyczne ponowne połączenie, praca w tle i widżet Androida.
- Wykresy dnia, tygodnia, miesiąca i roku ze skalą, maksimum i średnią. Cele kroków i kalorii ustawisz w **Więcej → Cel dzienny**.
- Ekran snu z historią nocy. Dotknij fazy, aby zobaczyć jej czas i długość.
- Katalog MoYoung, lokalne pliki BIN i studio tarcz ze zdjęciem. Na tło można wybrać klatkę z GIF-a.
- Wybrane powiadomienia, pogoda, sterowanie multimediami, aparat, parowanie do rozmów przez Bluetooth w Androidzie i spacery GPS z eksportem GPX.

## Instalacja

1. Pobierz APK z sekcji **Assets**. Telefon musi obsługiwać Androida 8 lub nowszego i Bluetooth Low Energy.
2. Zachowaj dotychczasowe parowanie, zamknij drugą aplikację zegarka i przejdź do **Start → Znajdź zegarek**. W Androidzie 8–11 włącz usługi lokalizacji na czas wyszukiwania.
3. Wybierz X20 i sprawdź baterię oraz kroki. Polecenia i funkcje instalowania tarcz znajdziesz na karcie zegarka.

Odczyt baterii i kroków oraz instalację tarczy z katalogu i tarczy ze zdjęciem sprawdzono na X20 z `MOY-J602-2.0.0`. Inne rewizje sprzętu i pierwsze parowanie wymagają dalszych testów.

## Budowanie i testy

Wymagane są JDK 17, Android SDK Platform 34 i Build Tools 34.0.0. Ustaw `ANDROID_HOME` lub `sdk.dir` w `local.properties`. APK pojawi się w `app/build/outputs/apk/debug/app-debug.apk`.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

[Instrukcja instalacji](docs/installation.md) · [Dane i uprawnienia](docs/privacy.md) · [Plan rozwoju](ROADMAP.md) · [Testy zegarka](docs/device-tests.md) · [Współtworzenie](CONTRIBUTING.md) · [Zgłoś problem](https://github.com/Trotsvitalya/UnboundWatch/issues/new/choose)
