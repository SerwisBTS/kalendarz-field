# Kalendarz Polowy

Aplikacja na Androida do konfiguracji kontrolerów **Proxima KALENDARZ** przez **Uniwersalny Konfigurator Radiowy** Proxima, podłączony do telefonu przewodem OTG. Zastępuje część „Kalendarz” programu „Konfigurator Urządzeń” na PC.

## Co potrafi
- wyszukać kontrolery w zasięgu (tak jak PC: 3 poziomy mocy, odczyt nazw),
- odczytać i wysłać nastawy:
  - nazwę,
  - tryb godzinowy (12 zdarzeń na dzień) albo astro (6 zdarzeń, wschód i zachód słońca),
  - plany Pn–Nd i „Dzień wolny”,
  - przekaźniki PK1–PK4 i czasy T1/T2,
  - dni ustawowo wolne i dni wolne użytkownika,
- ustawić zegar kontrolera na czas telefonu (przy każdym wysłaniu),
- wyświetlić datę i status GPS, przeprowadzić test zasięgu,
- obsłużyć piloty: wyświetlić ich liczbę, dodać, usunąć jednego albo wszystkie,
- zmienić PIN,
- zapisać i wczytać kopię nastaw w telefonie. Po każdym odczycie aplikacja sama zapisuje kopię `auto_…`.

## Budowanie .apk (GitHub Actions)
1. Załóż nowe **prywatne** repozytorium na GitHubie i wrzuć do niego całą zawartość tego folderu, razem z ukrytym folderem `.github` i plikiem `app/kalendarz.keystore`.
2. Otwórz zakładkę **Actions** i zaczekaj na „Build APK” (ok. 3–5 min).
3. Gdy build się skończy (zielony ptaszek), wejdź w niego i w sekcji **Artifacts** pobierz **KalendarzPolowy-apk**. To zip z plikiem `.apk`.

Jeśli build nie ruszy sam: Actions → „Build APK” → **Run workflow**.

Każda kolejna wersja jest podpisana tym samym kluczem, więc instaluje się na poprzednią bez odinstalowywania.

## Instalacja i pierwsze uruchomienie
1. Skopiuj `.apk` na telefon i zainstaluj (Android zapyta o zgodę na instalację z nieznanych źródeł).
2. Podłącz konfigurator przez przejściówkę OTG (USB-C ↔ USB-A, ta sama co do GPROG).
3. Android zapyta, czy otworzyć „Kalendarz Polowy”. Zaznacz „zawsze” i zatwierdź.
4. Naciśnij „Szukaj kontrolerów”, wybierz kontroler, wpisz PIN (domyślnie 0000) i naciśnij „Odczytaj nastawy”.

## Log i diagnostyka
- Ostatnie komunikaty są widoczne na dole ekranu.
- Pełny log jest w pliku `Android/data/pl.bts.kalendarz/files/kalendarz_log.txt`.
- Opcja „Szczegółowy log USB” zapisuje do pliku każdą ramkę TX/RX. Jeśli coś nie działa, włącz ją, powtórz operację i prześlij ten plik.
- Kopie nastaw są w `Android/data/pl.bts.kalendarz/files/kopie/`.

## Skąd protokół
Protokół został przeniesiony 1:1 z bibliotek .NET programu PC (ObslugaPuszki, ObslugaUrzadzenia, KonfiguratorKalendarza, wersja 1.0.0.32). Konfigurator to urządzenie USB HID (VID 04D8, PID 55AB) z radiem SX127x. Logikę sprawdza `test/TestProtokolu.kt` (symulator konfiguratora i kontrolera, ramki budzenia porównane z oryginałem).
