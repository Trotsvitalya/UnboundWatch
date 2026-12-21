# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · **Polski**

**Ważne w wersji 0.3.1** — Zgłoszono ponowne uruchomienie X20 po przesłaniu pogody i powiadomień. Jeśli zdarzyło się to na Twoim zegarku, pozostaw obie funkcje wyłączone. Każde połączenie zaczyna się w trybie odczytu. Przekazywanie powiadomień wymaga zgodnego połączenia i informacji z zegarka o limicie długości wiadomości.

W **0.3.2** karta **Zegarek** pozwala zapamiętać zgodę na sterowanie i utrzymać połączenie w tle. Otwórz **Zegarek → Aparat**, pozostaw podgląd otwarty i naciśnij spust migawki na X20. Automatyczne wznawianie przekazywania można włączyć w karcie **Alerty**.

W **0.3.3** karta **Zegarek → Pogoda** pozwala odświeżać prognozę co 30, 60 lub 180 minut. **Alerty** mają reguły dla poszczególnych aplikacji i godziny ciszy. Ekran główny pokazuje stan połączenia. Aparat ma samowyzwalacz na 3 lub 10 sekund. Trasy spacerów pozostają w telefonie i można je wyeksportować do GPX z karty **Zdrowie**.

W **0.3.4** karta **Zegarek → Tarcze** pozwala odczytać zainstalowane tarcze i sprawdzić, która stała się aktywna. Na telefonie można również otworzyć podglądy i sprawdzić nagłówki BIN. Zobacz [notatki o tarczach X20](docs/watch-faces.md).

W **0.3.5** można zainstalować lokalny plik BIN na zgodnym wariancie X20 z platformą JieLi. Po połączeniu zegarka otwórz **Zegarek → Tarcze → Lokalne pliki tarcz**. Aplikacja sprawdza wariant, szablon i rozmiar bloku przed transferem. Zobacz [notatki o zgodności](docs/watch-faces.md).

W **0.3.6** przywrócono kategorie i podglądy tarcz z aktualnego katalogu MoYoung dla X20.

W **0.3.7** można wybrać tarczę MoYoung, pobrać plik BIN w aplikacji i zainstalować go po sprawdzeniu zgodności zegarka.

W **0.3.8** obsłużono odpowiedź X20 podającą rozmiar bloku przy pierwszym sprawdzeniu zgodności. Przed wysłaniem BIN aplikacja nadal sprawdza szablon bezpośrednio na zegarku.

W **0.3.9** aplikacja odczytuje szablony JieLi i limit rozmiaru pakietu, jeśli starsze zapytanie o tarcze zwraca pustą odpowiedź.

W **0.3.10** odstęp między fragmentami wynosi 20 ms, tak jak w Iowofit, a aplikacja pokazuje przyczynę przerwania transferu.

W **0.3.11** dodano wykres faz snu w sekcji **Zdrowie → Sen**. Dotknij fazy, aby zobaczyć jej godziny i czas trwania, lub przejrzyj zsynchronizowane noce. Wersja poprawia też kolejność bajtów sumy kontrolnej przesyłanej przez X20 z rewizją `JLQFNIPC1.0` przy instalacji tarczy.

W **0.3.12** można pobrać z zegarka do sześciu poprzednich nocy i wyświetlić szczegóły faz snu oraz pomiarów. W sekcji **Zdrowie** odczytaj interwał z zegarka, aby ustawić automatyczne pomiary tętna lub SpO₂ na urządzeniu, które je obsługuje. Zsynchronizuj zapisane pomiary, aby wyświetlić je na wykresach.

W **0.3.13** pomiary i przedziały snu pojawiają się przy wybranym punkcie wykresu. W zgłoszonej wersji JieLi X20 aplikacja po sprawdzeniu CRC przesyła ID wybranej tarczy z katalogu, aktywuje jej pozycję i odczytuje obie wartości.

W **0.3.14** dodano w **Zegarek → Tarcze** edytor z okrągłym podglądem, kolorem i położeniem godziny oraz dwoma opcjonalnymi polami. Przed przesłaniem zdjęcia aplikacja sprawdza format zgłoszony przez X20. **Zegarek → Połączenia Bluetooth** otwiera ustawienia parowania w Androidzie.

W **0.3.17** wykresy w sekcji Zdrowie pokazują skalę, maksimum i średnią. Dzienne cele kroków i kalorii wyznaczają górną granicę ich wykresów.

W **0.3.16** grafitowy ekran główny pokazuje stan połączenia, baterię i wykres kroków z dnia. Na ekranie snu można wybrać noc i dotknąć fazy na wykresie. Studio tarcz rozdziela tło, kompozycję i tekst na karty, a przycisk instalacji na X20 jest dostępny na dole.

W **0.3.15** kreator zyskał gotowe tła, przesuwanie i powiększanie, obrót o 90°, przyciemnienie, kolorowy pierścień i własne kolory. W podglądzie GIF można wybrać klatkę na tło zegarka X20.

UnboundWatch 0.3 to niezależna aplikacja na Androida do zegarka Blackview X20. Synchronizacja Bluetooth, wykresy i historia działają bez konta i internetu. Pogoda, katalog tarcz, sprawdzanie aktualizacji i Home Assistant wymagają sieci.

**Test urządzenia** — poprzednia wersja odczytała baterię i kroki na X20 z oprogramowaniem `MOY-J602-2.0.0`. Nowe polecenia, jednostki i pierwsza konfiguracja wymagają sprawdzenia.

## Pierwsze kroki

1. Na Androidzie 8 lub nowszym zachowaj parowanie, zatrzymaj Iowolite i wybudź zegarek. Dotknij **Znajdź mój zegarek**, przyznaj dostęp do Bluetooth i wybierz X20. Na Androidzie 8–11 włącz lokalizację.
2. **Synchronizuj** odczytuje kroki i baterię. **Zdrowie** pokazuje ostatni pomiar z każdego przedziału. Dystans, kalorie i sen są eksperymentalne.
3. Aby sprawdzić odczyty, pozostaw polecenia eksperymentalne wyłączone. Informacje o urządzeniu znajdziesz na karcie **Zegarek**.
4. **Alerty** przekazują powiadomienia z wybranych aplikacji po uzyskaniu dostępu. **Więcej** zawiera język, motywy, opcjonalną synchronizację co pięć minut, kopie i diagnostykę.

## Dane

Pomiary są przechowywane lokalnie w SQLite. JSON pozwala odtworzyć dane, a CSV ułatwia analizę. Eksport zawiera dane osobowe. Połączenia sieciowe są inicjowane na żądanie. Sprawdzenie aktualizacji przesyła adres Bluetooth i wersję do MoYoung. Aplikacja nie instaluje oprogramowania zegarka.

## Kompilacja i testy

Użyj JDK 17, Android SDK Platform 34 i Build Tools 34.0.0. Ustaw `ANDROID_HOME` lub `sdk.dir` w `local.properties`.

**Windows (PowerShell)**

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

**Linux / macOS**

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Plik aplikacji znajdziesz w `app/build/outputs/apk/debug/app-debug.apk`.

[Plan](ROADMAP.md) · [Protokół](docs/protocol.md) · [Testy](docs/device-tests.md) · [0.3](docs/0.3.md)
