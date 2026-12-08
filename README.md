# SmartBudget

Aplikacja na Androida do zarządzania finansami osobistymi: wydatkami, budżetem, kontami i oszczędnościami.

## Funkcje

- Wydatki: dodawanie, edycja, usuwanie, wyszukiwanie i historia miesięczna.
- Budżet miesięczny, limity kategorii oraz powiadomienia o przekroczeniu limitów.
- Konta, dochody i przelewy między własnymi kontami.
- Cele oszczędnościowe i płatności cykliczne.
- Interaktywne wykresy oraz prognozy wydatków i oszczędzania.
- Eksport CSV/PDF oraz kopie zapasowe JSON z możliwością przywracania.
- Pełny interfejs w trzech językach, 13 motywów oraz tryb jasny i ciemny.
- Opcjonalna blokada aplikacji kodem PIN, wzorem lub hasłem telefonu.

## Uruchomienie

1. Otwórz projekt w Android Studio.
2. Zainstaluj Android SDK Platform 34 i wybierz JDK 17.
3. Wykonaj synchronizację Gradle.
4. Uruchom aplikację na urządzeniu lub emulatorze z Androidem 8.0 (API 26) lub nowszym.

Projekt zawiera Gradle Wrapper 8.7. Plik `local.properties` ze ścieżką do SDK jest tworzony lokalnie przez Android Studio.

## Budowanie i testy

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
.\gradlew.bat connectedDebugAndroidTest
```

Ostatnie polecenie wymaga uruchomionego emulatora lub podłączonego urządzenia. Na macOS/Linux użyj `./gradlew`. Pierwsza synchronizacja wymaga internetu do pobrania zależności.

## Technologie

Kotlin, XML Views, View Binding, ViewModel, LiveData, Room, Kotlin Coroutines, WorkManager, Material Components i MPAndroidChart.

## Dane

Dane finansowe są przechowywane lokalnie. Nowa instalacja pozwala wybrać pusty budżet (domyślne kategorie i jedno konto z saldem zero) albo demonstrację obejmującą sześć miesięcy. Aktualizacja zachowuje dane. W ustawieniach można zastąpić dane pustym budżetem lub demonstracją po potwierdzeniu ostrzeżenia; najpierw należy wyeksportować kopię. Operacje są rejestrowane ręcznie, bez integracji z bankiem i przeliczania walut. Kopie JSON nie są szyfrowane, a ich przywrócenie zastępuje bieżące dane.

## Zapis kwot i architektura

Wszystkie kwoty są przechowywane jako `Long` w najmniejszych jednostkach waluty (kolumny SQLite `INTEGER`). `BigDecimal` obsługuje dokładne parsowanie i formatowanie; współrzędne wykresów są przeliczane dopiero podczas rysowania. Migracja Room 4 → 5 zachowuje dane. Kopie JSON mają format 3 (`moneyUnit: minor`), z importem starszych formatów 1 i 2.

ViewModele otrzymują `FinanceRepository` przez fabrykę i można je testować bez bazy. `BudgetRepository` obsługuje dostęp do DAO, transakcje finansowe i kopie danych. Wpłaty na cele przenoszą środki do oddzielnej rezerwy; wypłaty zwracają je na wybrane konto. Płatności cykliczne obciążają wybrane konto. Systemowe powiadomienia dotyczą kontroli budżetu w tle; ręczne działania otrzymują potwierdzenia wewnątrz aplikacji.

Stary postęp celów jest zachowywany jako rezerwa początkowa, bez domyślania się historycznego konta źródłowego i bez wstecznego obciążenia. Należy uzgodnić te rezerwy z rzeczywistym stanem środków. Nowa wersja pokazuje objaśnienie po aktualizacji.

Blokada korzysta z systemowego potwierdzenia danych blokady ekranu i ukrywa interfejs po opuszczeniu aplikacji. Przy włączonej blokadzie działa `FLAG_SECURE`, również w oddzielnych oknach dialogowych aplikacji. Dialogi finansowe są ukrywane przy opuszczeniu aplikacji i pokazywane po udanym odblokowaniu. Nie jest to szyfrowanie bazy ani plików JSON; ustawienie blokady jest lokalne dla urządzenia i nie jest przenoszone w kopii. Automatyczna kopia systemowa jest wyłączona.

## Poprawki 1.2

Eksport CSV/PDF pobiera dane wybranego miesiąca z repozytorium i stosuje zapisane filtry. Przed wyborem pliku pokazuje okres i liczbę rekordów. Zawartość powstaje jako niezmienny plik w prywatnym katalogu cache; zapis do wskazanego dokumentu używa tego samego pliku, także po zmianie ekranu. Anulowanie usuwa kopię roboczą. Stan miesiąca, filtrów i głównych formularzy jest utrzymywany przez SavedStateHandle.

Bieżący okres jest sprawdzany po powrocie i co minutę podczas działania ekranu. Zapytania okresowe mają dolną i górną granicę. Historyczne wydatki kategorii są porównywane z **aktualnymi** limitami; nie rekonstruujemy nieistniejącej historii tych limitów. Podpis wykresu wyjaśnia to ograniczenie.

Potwierdzenia zapisu zależą od rzeczywistego wyniku operacji. Formularze czekają na bazę, blokują ponowne wysłanie i zachowują dane po błędzie. Historia finansów ma wyszukiwanie i przycisk starszych operacji; przelewy pokazują oba konta. Dochody i przelewy można edytować. Obie strony przelewu są zmieniane w jednej transakcji.

Ujemne saldo konta jest dozwolone jako dług w ręcznej ewidencji, również po zmianie lub usunięciu wcześniejszej operacji. Wpłata na cel nadal wymaga dostępnych środków. Kwoty pojedynczych operacji i limity mają własny zakres; sumy nie są ograniczane limitem pojedynczej operacji. Kontrola łącznej wartości bezwzględnej pól finansowych chroni obliczenia Long i prognozy przed przepełnieniem. Nieprawidłowy import wycofuje transakcję.

Przywracanie wyświetla wersję kopii, datę (jeśli dostępna), liczbę wpisów oraz pełną listę zastępowanych danych i ustawień. Wersja JSON pozostaje 3; metadane utworzenia i demonstracji są opcjonalne. Blokada urządzenia nie jest importowana. Reguły XML wykluczają dane z automatycznej kopii i transferu urządzenia; ręczne JSON pozostaje nieszyfrowane.

Schemat Room 5 jest eksportowany do `app/schemas`. Testy obejmują łańcuchy aktualizacji z wersji 1–4 do 5 na jawnych historycznych strukturach SQLite; dawnych plików JSON schematów Room, których projekt nie zachował, nie odtwarzano jako rzekomych oryginałów.

## Prognozy i ograniczenia

Prognoza historyczna to średnia do trzech poprzednich zakończonych miesięcy, z pominięciem pierwszego dostępnego miesiąca jako potencjalnie niepełnego. Brak wydatków w miesiącu jest traktowany jako zero. Prognoza tempa to suma od początku miesiąca pomnożona przez stosunek liczby dni miesiąca do liczby dni, które upłynęły. Błąd MAE jest oceniany na wcześniejszych miesiącach przy takim samym dniu odcięcia, bez korzystania z późniejszych danych. Prognoza celu dodaje do obecnego stanu równe planowane miesięczne wpłaty; nie zapisuje ich jako dokonanych operacji. Są to proste szacunki, bez modelowania sezonowości, inflacji, kursów walut i nieprzewidzianych wydatków.
