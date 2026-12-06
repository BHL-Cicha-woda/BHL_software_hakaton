# KryKom – łączność kryzysowa bez internetu i bez masztów

> **Cell Broadcast ostrzeże ludzi, dopóki działają maszty. My zaczynamy działać, gdy maszty padną.**

Projekt na hackathon BEST „Cyfrowa Tarcza: Systemy Odporne na Kryzys”. Dokumentacja techniczna projektu.

## Pobierz aplikację (Android)

<img src="docs/apk-qr.jpg" alt="Kod QR do pobrania pliku APK KryKom" width="220">

Zeskanuj kod aparatem telefonu z Androidem (8.0 lub nowszym), żeby pobrać plik instalacyjny **APK**.

### Instalacja

1. **Zeskanuj kod QR** aparatem (albo aplikacją do QR) i otwórz link. Pobierz plik `.apk`. Jeśli przeglądarka ostrzega, że plik może być szkodliwy, wybierz „Pobierz mimo to”.
2. **Otwórz pobrany plik:** stuknij powiadomienie „Pobrano” albo znajdź plik w aplikacji **Pliki → Pobrane**.
3. **Zezwól na instalację z nieznanych źródeł**, jeśli telefon o to zapyta: stuknij **Ustawienia** w okienku i włącz „Zezwalaj z tego źródła” dla przeglądarki lub aplikacji Pliki, potem wróć.
4. Stuknij **Zainstaluj**. Jeśli Google Play Protect pokaże ostrzeżenie o nieznanej aplikacji, wybierz **Więcej szczegółów → Zainstaluj mimo to**. Aplikacja nie pochodzi ze Sklepu Play, dlatego pojawia się to ostrzeżenie.
5. **Otwórz KryKom** i przy pierwszym uruchomieniu **zezwól na wszystkie uprawnienia**, bo bez nich sieć i alarm nie działają:
   - **Urządzenia w pobliżu** (Bluetooth): wymiana wiadomości z innymi telefonami;
   - **Lokalizacja** („Podczas używania aplikacji”, dokładna): pozycja w SOS i odległości;
   - **Powiadomienia**: alarmy i wiadomości;
   - **Aparat**: tylko do skanowania kodów QR przy rejestracji (w trybie Sztab).
6. **Zarejestruj się:** wpisz imię i telefon. Aplikacja utworzy Twój osobisty kod i kod QR.
7. W **Ustawieniach** aplikacji stuknij przyciski uprawnień **„Alarm pełnoekranowy”** (Android 14+) i **„Nie przeszkadzać”**, żeby alarm służb działał też na zablokowanym i wyciszonym telefonie.
8. Włącz **Bluetooth**. Internet i karta SIM nie są potrzebne; aplikacja działa także w trybie samolotowym z włączonym Bluetoothem.

**Telefony Xiaomi / Redmi / POCO:** Ustawienia → Aplikacje → KryKom → **Inne uprawnienia**: włącz „Wyświetlaj na ekranie blokady” i „Wyświetlaj wyskakujące okna podczas działania w tle”. Warto też w **Oszczędzanie baterii** ustawić „Bez ograniczeń”, żeby system nie wyłączał sieci w tle.

**Aktualizacja:** pobierz nowy plik APK tym samym kodem i zainstaluj go na istniejącej aplikacji. Dane i osobisty kod zostają.

**Dla programistów:** budowanie ze źródeł i instalacja przez `adb` są opisane w rozdziale [14](#14-budowanie-uruchomienie-i-testy).

## Spis treści

1. [Opis projektu](#1-opis-projektu): cel, problem, zasada działania
2. [Wykorzystane technologie](#2-wykorzystane-technologie)
3. [Architektura](#3-architektura)
4. [Format wiadomości](#4-format-wiadomości)
5. [Warstwa BLE i router mesh](#5-warstwa-ble-i-router-mesh)
6. [Bezpieczeństwo: kody osób, baza kodów, podpisy](#6-bezpieczeństwo-kody-osób-baza-kodów-podpisy)
7. [Priorytety i limity transmisji](#7-priorytety-i-limity-transmisji)
8. [Polityka baterii](#8-polityka-baterii)
9. [Alarm](#9-alarm)
10. [Funkcje: tryb Mieszkaniec](#10-funkcje-tryb-mieszkaniec)
11. [Funkcje: tryb Sztab](#11-funkcje-tryb-sztab)
12. [Ekran diagnostyczny](#12-ekran-diagnostyczny)
13. [Minimalna liczba dotknięć](#13-minimalna-liczba-dotknięć)
14. [Budowanie, uruchomienie i testy](#14-budowanie-uruchomienie-i-testy)
15. [Scenariusz demo](#15-scenariusz-demo)
16. [Mapowanie na kryteria oceny](#16-mapowanie-na-kryteria-oceny)
17. [Znane ograniczenia i plan rozwoju](#17-znane-ograniczenia-i-plan-rozwoju)
18. [Zrzuty ekranu](#18-zrzuty-ekranu)

---

## 1. Opis projektu

### Cel

Utrzymać **dwukierunkową łączność między służbami (sztabem kryzysowym) a mieszkańcami** wtedy, gdy nie ma sieci komórkowej, internetu ani prądu w sieci, korzystając wyłącznie z telefonów, które ludzie już mają w kieszeni.

### Problem

W blackoucie, powodzi czy po awarii sieci najpierw padają maszty komórkowe i internet:

- **Alert RCB i Cell Broadcast** przestają docierać, bo wymagają działającej sieci komórkowej.
- Nawet gdy działają, przekazują informację **tylko w jedną stronę**. Sztab nie wie, kto dostał komunikat, kto jest bezpieczny, kto czeka na pomoc i kto nie może się sam ewakuować (osoby starsze, leżące, bez transportu).
- Mieszkańcy nie mogą wezwać pomocy ani dowiedzieć się, że pomoc jest w drodze.
- Sąsiedzi nie wiedzą, kto w okolicy ma wodę, jedzenie czy prąd do podzielenia się.

Istniejące rozwiązania nie rozwiązują tego razem:

| Rozwiązanie | Działa bez masztów | Rola służb, podpisane komunikaty | Statusy zwrotne (kto dostał, kto potrzebuje pomocy) |
|---|---|---|---|
| Alert RCB, Cell Broadcast | ✗ | ✓ | ✗ |
| Systemy powiadomień ze statusami (np. Everbridge) | ✗ | ✓ | ✓ |
| Komunikatory mesh (Bridgefy, Briar, Berty, Bitchat) | ✓ | ✗ | ✗ |
| **KryKom** | **✓** | **✓** | **✓** |

### Zasada działania

**KryKom** to aplikacja na Androida, w której telefony tworzą **sieć typu mesh przez Bluetooth Low Energy (BLE)**. Każdy telefon odbiera wiadomość, **przechowuje ją i przekazuje dalej** kolejnym telefonom w zasięgu (store-and-forward). Wiadomość „przeskakuje” od telefonu do telefonu, aż dotrze do adresata, także wtedy, gdy nadawca i odbiorca nigdy nie są blisko siebie. Działa w trybie samolotowym, bez karty SIM, bez internetu i **bez żadnego serwera**.

Jedna aplikacja ma dwa tryby:

- **Mieszkaniec:** duży przycisk SOS, odpowiedzi na komunikaty służb jednym dotknięciem, czat z sąsiadami, ogłoszenia o zasobach do podzielenia się.
- **Sztab** (dla służb, po wczytaniu pliku klucza i PIN-u): wysyła **podpisane cyfrowo komunikaty** do wszystkich albo do obszaru, widzi **status każdej osoby** i zgłoszenia do reakcji, odpowiada „Pomoc jedzie”.

**Przebieg typowego zdarzenia:**

```
 SZTAB                                  SIEĆ MESH (telefony mieszkańców)                 MIESZKANIEC
 ─────                                  ────────────────────────────────                 ───────────
 1. Nowy komunikat „Ewakuacja”, ALARM
    → podpis kluczem sztabu ──────────► każdy telefon sprawdza podpis, zapisuje,
                                         przekazuje dalej (wg priorytetu) ─────────────► 2. syrena + migający ekran
                                                                                            (także przy wyciszonym telefonie)
                                                                                         3. „Potrzebuję pomocy” (1 dotknięcie,
 5. „Do reakcji”: zgłoszenie z lokalizacją,                                                 z lokalizacją i adresem)
    liczniki dostarczono / przeczytano / ◄── STATUS wraca tą samą siecią ◄───────────────
    bezpieczni / potrzebują pomocy rosną na żywo
 6. „Pomoc jedzie – karetka, 15 min” ──► przekazywane do autora zgłoszenia ────────────► 7. karta „Pomoc jest w drodze”
```

Bezpieczeństwo opiera się na kryptografii: każda osoba ma **osobisty kod** (skrót jej klucza publicznego), każda wiadomość jest **podpisana**, a telefony przyjmują i przekazują wiadomości **tylko od zarejestrowanych kodów**. Fałszywy „komunikat służb” albo spam od nieznanego kodu jest odrzucany już przez pierwszy telefon i nie idzie dalej.

---

## 2. Wykorzystane technologie

| Obszar | Technologia | Dlaczego |
|---|---|---|
| Platforma | **Android**, minSdk 26 (Android 8.0), targetSdk 36 | ok. 95% telefonów w Polsce, pełny dostęp do BLE |
| Język | **Kotlin 2.2**, coroutines | zwięzły kod, współbieżność bez wątków ręcznych |
| Budowanie | Gradle (Kotlin DSL), Android Gradle Plugin 8.13, KSP | standard Androida |
| Interfejs | **Jetpack Compose** + Material 3 (BOM 2025.10), Material Icons Extended | szybkie budowanie dużych, czytelnych kontrolek |
| Komunikacja offline | **Bluetooth Low Energy, natywne API Androida**: `BluetoothLeAdvertiser`, `BluetoothLeScanner`, GATT server i client | patrz niżej |
| Baza danych | **Room 2.7 (SQLite)** | wszystkie dane lokalnie na telefonie, przeżywają restart |
| Format wiadomości | własny, zwarty format binarny (≤ 240 B) | jedna wiadomość mieści się w jednym zapisie GATT |
| Kryptografia | **ECDSA P-256** (SHA256withECDSA) w **Android Keystore**; PBKDF2-SHA256 + AES-GCM dla pliku klucza sztabu | klucz osobisty nie opuszcza telefonu; podpisy są krótkie (64 B) |
| Kody QR | **ZXing** (generowanie, UTF-8), **CameraX 1.4** + **ML Kit Barcode Scanning** (model wbudowany, offline) | rejestracja osoby jednym skanem, bez internetu |
| Praca w tle | Foreground Service typu `connectedDevice` | Android nie zabija sieci mesh w tle |
| Alarm | kanał powiadomień o najwyższej ważności, `fullScreenIntent`, syrena syntezowana w kodzie przez **`AudioTrack`** na strumieniu `USAGE_ALARM`, wibracje | dzwoni przy wyciszonym telefonie, nie zależy od dzwonków producenta |
| Lokalizacja | `LocationManager` (GPS) | działa w trybie samolotowym i bez Usług Google Play |
| Mapa Sztabu | „radar” rysowany na Compose `Canvas` + lista wg odległości | działa offline, bez kafelków map |
| Testy | JUnit 4 (25 testów jednostkowych) | protokół, kryptografia, router, rejestr, priorytety |
| Narzędzia | `tools/StaffKeyGen.java` | generowanie pary kluczy sztabu |

**Dlaczego BLE, a nie Wi-Fi Direct czy Nearby Connections:**

- **Niskie zużycie energii:** advertising i skanowanie w trybie niskiego poboru mogą działać godzinami, co w blackoucie jest kluczowe.
- **Brak zależności od Usług Google Play:** Nearby Connections ich wymaga. BLE działa na każdym Androidzie, także bez konta Google, na telefonach Huawei i na tanich telefonach.
- **Przenośność:** BLE mają iOS, mikrokontrolery (ESP32, nRF52) i przyszłe przekaźniki na latarniach. Protokół (UUID usługi + 2 charakterystyki + format binarny) łatwo przenieść.

---

## 3. Architektura

**Zero serwerów, zero chmury, wszystko w telefonach.**

```
[telefony mieszkańców] ⇄ BLE mesh ⇄ [telefon w trybie Sztab]
                       ⇄ (docelowo) [przekaźniki BLE na latarniach]
```

- Jedna aplikacja Android, dwa tryby: **Mieszkaniec** (domyślny) i **Sztab** (po wczytaniu pliku klucza sztabu i podaniu PIN-u).
- Telefon Sztabu jest zwykłym węzłem sieci, który dodatkowo podpisuje komunikaty kluczem sztabu, zbiera statusy i pokazuje ekrany sztabu. Kilka telefonów Sztabu może działać naraz, każdy zbiera statusy niezależnie.
- Każdy telefon ma własną bazę SQLite (Room): wiadomości do przekazania, wiadomości do wyświetlenia, osoby, statusy.

**Przepływ wiadomości w telefonie:**

```
BLE (BleTransport) → PeerSession (protokół synchronizacji) → Router (weryfikacja, limity, duplikaty, zapis)
   → Inbox (dekodowanie do bazy, alarm, automatyczne statusy) → UI (Compose, Flow z Room)
UI → Messenger (budowa i podpis wiadomości) → Router → wszyscy połączeni sąsiedzi
```

**Moduły kodu:**

```
android/app/src/main/java/pl/krykom/
  ble/          advertising, skanowanie, GATT server/client, MTU, kolejka i limit połączeń
  mesh/         Router (duplikaty, przeskoki, priorytety, limity, store-and-forward), PeerSession, MessageFactory
  proto/        format binarny, payloady typów, kody osób, szablony PL/EN/UK, zasoby ogłoszeń
  crypto/       ECDSA P-256, Android Keystore, plik klucza sztabu
  registry/     baza kodów (whitelista), REGISTRY_UPDATE, REVOKE, klucze z HELLO
  priority/     wykrywanie słów kluczowych (PL/EN/UK) → priorytet „pilne”
  data/         Room: encje, DAO, Inbox (obsługa przychodzących wiadomości), ustawienia
  power/        polityka baterii (przekaźnik / tylko SOS)
  alarm/        AlarmController (kanały powiadomień, pełny ekran), Siren (syrena AudioTrack)
  service/      MeshForegroundService, MeshEngine, Messenger (akcje użytkownika), GPS
  ui/           Common (motyw, komponenty), resident/ (Mieszkaniec), staff/ (Sztab), diagnostics/
android/app/src/test/   testy jednostkowe
tools/StaffKeyGen.java  generator pary kluczy sztabu
docs/                   FORMAT.md (format wiadomości), podział pracy, zrzuty ekranu
```

---

## 4. Format wiadomości

Binarny, big-endian, **maks. 240 B** na wiadomość. Pełna specyfikacja: [docs/FORMAT.md](docs/FORMAT.md).

| Pole | Rozmiar | Uwagi |
|---|---|---|
| version, type, priority, hops, maxHops | 5 × 1 B | `hops` nie wchodzi do podpisu (zmienia się po drodze) |
| msgId | 16 B | losowe |
| senderCode, recipientCode | 8 + 8 B | 0 = do wszystkich |
| createdAt, expiresAt | 4 + 4 B | sekundy epoch |
| areaLat, areaLon, areaRadiusM | 4 + 4 + 2 B | ALERT: obszar docelowy. Inne typy: **pozycja nadawcy** (gdy jest znana) |
| payloadLen, payload | 2 B + ≤ 118 B | treść zależna od typu |
| sigLen, signature | 1 + 64 B | ECDSA P-256 w formacie r‖s |

| Nr | Typ | Kto wysyła | Treść |
|---|---|---|---|
| 0 | `HELLO` | każdy | klucz publiczny + imię |
| 1 | `TEXT` | mieszkaniec | wiadomość czatu (do osoby albo „Okolica”) |
| 2 | `SOS` | mieszkaniec | szablon (SOS, potrzebuję pomocy, leków…) + notatka |
| 3 | `ALERT` | Sztab | poziom, szablon, seria i wersja, treść |
| 4 | `ALERT_CANCEL` | Sztab | id odwoływanego komunikatu |
| 5 | `STATUS` | każdy / Sztab | DELIVERED, READ, RESPONDED (odpowiedź na komunikat), **HELP_COMING** (Sztab → autor SOS) |
| 6 | `STATUS_BATCH` | – | zarezerwowany |
| 7 | `REGISTRY_UPDATE` | Sztab | dodanie osoby do bazy kodów |
| 8 | `REVOKE` | Sztab | zablokowanie kodu |
| 9 | `OFFER` | mieszkaniec | ogłoszenie: zasoby (flagi) + opis, pozycja w nagłówku |
| 10 | `OFFER_CANCEL` | autor ogłoszenia | id usuwanego ogłoszenia |

---

## 5. Warstwa BLE i router mesh

- Każdy telefon jednocześnie:
  - **ogłasza się** (UUID usługi KryKom; w scan response 4 B skrótu kodu + 4 B **skrótu inwentarza**, czyli zestawu posiadanych wiadomości);
  - **skanuje** z filtrem po UUID;
  - prowadzi **GATT server** (charakterystyka RX: zapis, TX: notyfikacje).
- **Synchronizacja tylko wtedy, gdy trzeba:** jeśli skrót inwentarza sąsiada różni się od naszego, telefon łączy się jako klient GATT, negocjuje MTU i wymienia ramki:
  `META` (kto jestem) → `INV` (lista msgId, które mam, wg priorytetu) → `WANT` (których mi brakuje) → `MSG` (wiadomości w kolejności priorytetu).
  Po 20 s bez ruchu połączenie jest zamykane. Gdy oba telefony mają ten sam zestaw wiadomości, nie łączą się wcale, co oszczędza baterię.
- **Ramki** są ograniczone do min(MTU − 3, 512 B), bo Android odrzuca atrybuty GATT dłuższe niż 512 B (ważne na Androidzie 14+, który negocjuje MTU 517).
- **Limity połączeń:** maks. 4 równoczesne połączenia GATT, jedna próba łączenia naraz, karencja 15 s na sąsiada, rozstrzyganie, kto inicjuje (niższy skrót kodu), żeby dwa telefony nie łączyły się do siebie jednocześnie.
- **Cykle pracy:** skanowanie `SCAN_MODE_LOW_POWER`; przez 2 minuty `BALANCED`, gdy w sieci pojawi się SOS lub ALERT.
- **Router:**
  - zbiór widzianych msgId (LRU 5000), więc ta sama wiadomość nigdy nie jest przetwarzana dwa razy;
  - limit przeskoków (8, ALERT 15) i wygasanie wiadomości;
  - store-and-forward w Room, więc wiadomości przeżywają restart telefonu;
  - nowa wiadomość jest od razu oferowana wszystkim połączonym sąsiadom;
  - wiadomość odrzucona, bo nadawca nie był jeszcze w bazie, jest pobierana ponownie, gdy dotrze jego rejestracja.
- **Uczciwie o zasięgu:** realny zasięg BLE między telefonami to zwykle kilkadziesiąt metrów (więcej w otwartym terenie). Dlatego wiadomości przeskakują przez kolejne telefony, a docelowo także przez przekaźniki na latarniach.

---

## 6. Bezpieczeństwo: kody osób, baza kodów, podpisy

- **Klucze:** przy rejestracji telefon generuje parę kluczy **ECDSA P-256 w Android Keystore**. Klucz prywatny nigdy nie opuszcza telefonu.
- **Kod osoby** = pierwsze 8 B SHA-256 klucza publicznego. Jest wyświetlany w base32 jako `XXXX-XXXX-XXXXX` (do podyktowania) i jako kod QR.
- **Podpisy:** każda wiadomość jest podpisana kluczem nadawcy i sprawdzana przez każdy telefon, który ją odbiera.
- **Whitelista:** telefon przyjmuje, wyświetla i przekazuje dalej wiadomości **wyłącznie od kodów z lokalnej bazy**, z poprawnym podpisem.
- **Wyjątek dla SOS** (domyślnie włączony, przełącznik w Ustawieniach): SOS od nieznanego kodu jest przekazywany z oznaczeniem „NIEZNANY NADAWCA” i trafia tylko na ekran Sztabu. Osoba w niebezpieczeństwie, która nie zdążyła się zarejestrować, nie zostaje odcięta.
- **Rejestracja:**
  1. Mieszkaniec pokazuje QR (kod + klucz publiczny + imię).
  2. Sztab go skanuje albo wpisuje kod ręcznie. Wtedy klucz dociera później w wiadomości `HELLO`, a skoro kod = skrót klucza, powiązanie sprawdza się samo.
  3. Telefon Sztabu rozsyła podpisany `REGISTRY_UPDATE`, który rozchodzi się po sieci jak każda inna wiadomość.

  Weryfikacja SMS / mObywatel jest w prototypie **symulowana**.
- **Blokada:** Sztab może zablokować kod (`REVOKE`); telefony przestają go przyjmować i przekazywać.
- **Klucz sztabu:**
  - `tools/StaffKeyGen.java` generuje parę kluczy.
  - Klucz publiczny jest wbudowany w aplikację (`assets/staff_public.key`).
  - Klucz prywatny trafia tylko na telefony sztabu jako plik zaszyfrowany PIN-em (PBKDF2-SHA256 + AES-GCM). Po imporcie jest przechowywany zaszyfrowany kluczem z Android Keystore.
  - Wiadomości `ALERT`, `ALERT_CANCEL`, `REGISTRY_UPDATE`, `REVOKE` i `STATUS HELP_COMING` bez poprawnego podpisu sztabu są odrzucane.
- **Poziomy zaufania** (widoczne w trybie Sztab): `ZWERYFIKOWANY` (docelowo mObywatel), `ZAREJESTROWANY`, `NIEZNANY`.
- **Usuwanie ogłoszeń:** `OFFER_CANCEL` działa tylko dla ogłoszeń tego samego, podpisanego nadawcy. Nikt nie usunie cudzego ogłoszenia.

---

## 7. Priorytety i limity transmisji

### Priorytety

- Priorytet ustala telefon nadawcy i jest objęty podpisem: `0 SOS` → `1 ALERT / REVOKE / REGISTRY_UPDATE` → `2 pilne` → `3 STATUS` → `4 zwykłe`.
- Inwentarz i wysyłka są sortowane wg priorytetu, więc SOS i komunikaty służb wyprzedzają zwykłe wiadomości.
- **Słowa kluczowe:** treść `TEXT` jest sprawdzana według słownika [assets/keywords.txt](android/app/src/main/assets/keywords.txt) (PL/EN/UK): *ranny, nieprzytomny, krew, nie oddycha, pożar, gaz, powódź, pomocy, insulina…*
  - Dopasowanie ignoruje wielkość liter i polskie znaki i działa po rdzeniu (`rann` → ranny / ranna / rannych).
  - Po wykryciu słowa kluczowego wiadomość dostaje priorytet „pilne”, a czat proponuje **jednym dotknięciem zamianę na SOS z lokalizacją**.
  - W trybie Sztab słowa kluczowe są **podświetlane**.

### Limity transmisji

| Limit | Wartość |
|---|---|
| Rozmiar | ≤ 240 B na wiadomość, tekst ≤ 118 B (~110 znaków PL), brak zdjęć i plików |
| Na kod nadawcy (sprawdza **każdy** przekazujący telefon) | 3 SOS / 10 min, 5 pilnych / 10 min, 20 wiadomości / 10 min (statusy osobno: 40 / 10 min) |
| Na fizycznego sąsiada | 60 wiadomości / min |
| Budżet radiowy telefonu | 30 przekazanych cudzych wiadomości / min |
| Przeskoki | 8 (ALERT: 15) |
| Ważność | zwykłe 24 h, statusy 6 h, ALERT wg wyboru sztabu (1 / 6 / 24 h), ogłoszenia wg wyboru autora (2 h – 3 dni), rejestracje 30 dni |
| Duplikaty | zbiór widzianych msgId, nigdy dwa razy ta sama wiadomość |

Ochrona przed nadużyciem typu „każdy pisze ‘pomocy’, żeby być pierwszy”: wiadomości pilne mają osobny, niski limit. Limity można wyłączyć w Ustawieniach („Limity transmisji”) **wyłącznie do testów**; aplikacja pokazuje wtedy ostrzeżenie.

---

## 8. Polityka baterii

- **Bateria ≥ progu (domyślnie 50%) lub ładowanie:** telefon jest **pełnym przekaźnikiem**.
- **Poniżej progu:**
  - telefon **nie przekazuje cudzych wiadomości**;
  - **może wysyłać tylko SOS** i odpowiedź na komunikat służb, bo od niej może zależeć życie;
  - nadal **odbiera** komunikaty służb z alarmem i wiadomości do siebie;
  - nie pokazuje ani nie publikuje ogłoszeń.
- Telefony Sztabu są zawsze przekaźnikami (zakładamy powerbank).
- UI pokazuje rolę: „Twój telefon pomaga przekazywać wiadomości” / „Oszczędzanie baterii: tylko SOS”. Do demo jest przełącznik „Symuluj niską baterię”.
- **Czarny interfejs:** tło jest czysto czarne (`#000000`), a karty prawie czarne. Na ekranach OLED czarne piksele są wyłączone i nie pobierają prądu.
- Moduł BLE śpi, gdy tryb kryzysowy jest wyłączony.

---

## 9. Alarm

- **ALARM:**
  - **Syrena** generowana w aplikacji (`Siren.kt`): ton narasta i opada między ok. 600 a 1450 Hz co 2,4 s, z ostrą barwą mechanicznej syreny. Nie zależy od dzwonków telefonu, więc na każdym telefonie brzmi tak samo i nie przypomina budzika.
  - Gra w pętli na strumieniu `USAGE_ALARM`, więc słychać ją także przy wyciszonym dzwonku. Głośność alarmu jest na czas alarmu ustawiana na maksimum.
  - Powtarzane wibracje i **pełnoekranowe powiadomienie** (`fullScreenIntent`).
  - Ekran włącza się sam i pokazuje się na blokadzie, z pełną jasnością i bez wygaszania.
  - Ekran **miga** ok. 1,4 razy na sekundę (kolor alarmu ↔ czerń), czyli poniżej 3 razy na sekundę, bezpiecznego progu dla osób z padaczką.
  - Gra do „Rozumiem” albo do wyboru odpowiedzi.
- **OSTRZEŻENIE:** 5 s syreny, wibracje, migający ekran (bursztyn ↔ biel) i powiadomienie.
- **INFORMACJA:** zwykłe powiadomienie.
- Odebranie komunikatu automatycznie wysyła status **DELIVERED**, a otwarcie wysyła **READ**.
- W trybie Sztab nowe SOS lub prośba o pomoc daje krótki sygnał i wibrację.
- W Ustawieniach są przyciski do uprawnień „alarm pełnoekranowy” (Android 14+) i „Nie przeszkadzać”.

---

## 10. Funkcje: tryb Mieszkaniec

Dolny pasek: **Start · Ogłoszenia · Czat · Zgłoś · Ustawienia**.

1. **Rejestracja (raz):** imię, telefon → kod osoby + QR → ekran zgód z prostym wyjaśnieniem.
2. **Start:**
   - pasek stanu: tryb kryzysowy, „Obok: N” urządzeń, poziom baterii i rola telefonu;
   - **duży czerwony SOS** (przytrzymaj 2 s, żeby nie wysłać przypadkiem);
   - trzy szablony jednym dotknięciem: „Jestem bezpieczny”, „Potrzebuję pomocy”, „Potrzebuję leków”;
   - lista komunikatów służb.
3. **Pomoc w drodze:** gdy Sztab stuknie „Pomoc jedzie” przy zgłoszeniu, osoba, która je wysłała, dostaje wibrację, powiadomienie i dużą niebieską kartę „Pomoc jest w drodze” z notatką (np. „karetka, ok. 15 min”). Karta znika po „OK, rozumiem” albo po 6 h.
4. **Komunikat służb:** pełny ekran w kolorze poziomu, „✓ Zweryfikowany komunikat służb”, 3 duże odpowiedzi („Jestem bezpieczny” / „Potrzebuję pomocy” / „Nie mogę się ewakuować”), opcjonalnie adres i piętro. Odpowiedź idzie z lokalizacją.
5. **Ogłoszenia (pomoc sąsiedzka):**
   - „Mam wodę / jedzenie / prąd / leki / nocleg / transport do podzielenia się” + opis.
   - Ogłoszenie zawiera współrzędne autora, gdy telefon zna pozycję. Bez GPS wysyła się bez nich, a chętni umawiają się przez czat.
   - U innych lista jest posortowana od najbliższych, z **odległością w km** i przyciskiem „Napisz do…”.
   - Autor wybiera ważność (2 h, 6 h, 12 h, 1 dzień, 3 dni), a każda karta pokazuje „Ważne do…”.
   - Autor może **usunąć** ogłoszenie wcześniej; `OFFER_CANCEL` usuwa je u wszystkich.
6. **Czat:** kanał „Okolica” + kontakty z bazy kodów; status wiadomości ⏳ w drodze / ✓ przekazano / ✓✓ dostarczono.
7. **Zgłoś za kogoś:** imię + szablon + adres (np. za starszego sąsiada bez telefonu).
8. **Ustawienia:** tryb kryzysowy, próg baterii, język szablonów (PL/EN/UK), pokaż mój QR, limity transmisji (do testów), tryb Sztab (plik klucza + PIN), diagnostyka.

---

## 11. Funkcje: tryb Sztab

Dolny pasek z 5 zakładkami, duże liczby, kolor zawsze razem z ikoną i tekstem.

1. **Do reakcji:**
   - Pokazuje SOS (także od NIEZNANYCH nadawców), „potrzebuję pomocy”, „nie mogę się ewakuować”, „potrzebuję leków” i pilne wiadomości.
   - Lista jest posortowana wg priorytetu i czasu.
   - Przy każdym zgłoszeniu: podświetlone słowa kluczowe, poziom zaufania, odległość i współrzędne.
   - Przyciski:
     - **„Pomoc jedzie”**: powiadomienie do zgłaszającego, z opcjonalną notatką;
     - **„Przyjęte”**.
2. **Nowy komunikat:** szablon → poziom → **WYŚLIJ**. Opcjonalnie edycja treści, obszar (500 m / 1 km / 3 km od bieżącej lokalizacji) i ważność.
3. **Komunikaty:**
   - Liczniki *dostarczono / przeczytano / bezpieczni / pomocy / nie mogą się ewakuować* rosną na żywo. Statusy są łączone ze wszystkich wersji komunikatu, po jednym wpisie na osobę.
   - Szczegóły to lista osób: „potwierdzono”, „brak informacji (ostatni kontakt X min temu)”, „brak kontaktu od początku”.
   - Przyciski: **Aktualizuj** (nowa wersja, stara oznaczona jako nieaktualna) i **Odwołaj**.
4. **Mapa (offline):**
   - radar względem pozycji Sztabu z markerami wg odpowiedzi (zielony / żółty / czerwony / szary) i okręgami obszarów komunikatów;
   - **zasoby od mieszkańców** (ogłoszenia) jako kwadraty w kolorze zasobu, z listą wg odległości;
   - lista osób wg odległości.
5. **Osoby:** wyszukiwarka, dodanie przez **skan QR** lub wpisanie kodu (→ `REGISTRY_UPDATE`), **Zablokuj kod** (→ `REVOKE`).

---

## 12. Ekran diagnostyczny

Ustawienia → Diagnostyka BLE (w obu trybach):

- stan Bluetooth;
- sąsiedzi: skrót kodu, RSSI, stan synchronizacji;
- połączenia GATT z MTU;
- rola telefonu wg baterii;
- liczniki wysłanych / odebranych / przyjętych / przekazanych / **odrzuconych z podaniem powodu**: zły podpis, fałszywy komunikat służb, nieznany kod, zablokowany kod, limit, duplikat, wygasła;
- dziennik zdarzeń.

Są tu też **przyciski testów bezpieczeństwa**: „Wyślij FAŁSZYWY komunikat służb” i „Wyślij od kodu spoza bazy”.

---

## 13. Minimalna liczba dotknięć

| Akcja | Dotknięcia |
|---|---|
| Wysłanie SOS z lokalizacją | **1** (przytrzymanie 2 s, żeby nie wysłać przypadkiem) |
| „Jestem bezpieczny” / „Potrzebuję pomocy” / „Potrzebuję leków” | **1** |
| Odpowiedź na komunikat służb (ekran otwiera się sam) | **1** |
| Wyciszenie alarmu | **1** („Rozumiem”) |
| Zamiana pilnej wiadomości na SOS | **1** |
| Sztab: wysłanie ALARMU | **3** w zakładce „Nowy” (szablon → poziom → Wyślij) |
| Sztab: „Pomoc jedzie” | **2** (Pomoc jedzie → Wyślij) |
| Sztab: oznaczenie zgłoszenia jako obsługiwane | **1** („Przyjęte”) |
| Sztab: rejestracja osoby | **2** (Osoby → Skanuj QR) |

---

## 14. Budowanie, uruchomienie i testy

**Wymagania:** JDK 17+ (np. JBR z Android Studio), Android SDK 36. Telefony z Androidem 8.0+ i Bluetooth LE.

```bash
cd android
./gradlew assembleDebug           # APK: android/app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest       # 25 testów jednostkowych: proto, crypto, registry, mesh, priority
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n pl.krykom/.ui.MainActivity
```

**Testy jednostkowe** sprawdzają m.in.:
- kodowanie i dekodowanie wszystkich typów wiadomości;
- podpisy i odrzucanie podrobionych komunikatów sztabu;
- whitelistę i blokowanie kodów;
- deduplikację, limity przeskoków i limity transmisji (oraz ich wyłączanie);
- ponowne pobranie wiadomości po rejestracji nadawcy;
- wykrywanie słów kluczowych;
- ogłoszenia z pozycją.

**Klucz sztabu (produkcyjnie):**

```bash
java tools/StaffKeyGen.java <PIN> tools/out
cp tools/out/staff_public.key android/app/src/main/assets/staff_public.key   # wbudowany w aplikację
rm android/app/src/main/assets/demo_staff_key.krykom                          # usuń klucz demo
# przebuduj APK; plik tools/out/staff_key.krykom przekaż tylko na telefony sztabu
```

**Przełączenie w tryb Sztab:** Ustawienia → Tryb Sztab → „Wybierz plik klucza” (`staff_key.krykom`) → PIN → „Przełącz w tryb Sztab”.
Na demo: **„Użyj klucza demo (PIN 1234)”**. ⚠️ Klucz demo jest jawnie w repozytorium i służy wyłącznie do prezentacji.

**Baza kodów:** budowana na żywo. Mieszkaniec pokazuje QR (Ustawienia → Pokaż QR), Sztab skanuje (Osoby → Skanuj QR). Rejestracja rozchodzi się po sieci w podpisanym `REGISTRY_UPDATE`.

**Uwaga dla telefonów Xiaomi:** aby alarm pokazywał się na zablokowanym ekranie, w ustawieniach aplikacji („Inne uprawnienia”) włącz „Wyświetlaj na ekranie blokady” i „Wyświetlaj wyskakujące okna podczas działania w tle”.

---

## 15. Scenariusz demo

Telefony A, B, C (mieszkańcy) i S (Sztab), wszystkie w trybie samolotowym z włączonym Bluetoothem.
Przygotowanie: na S tryb Sztab, w zakładce Osoby skan QR telefonów A, B, C. Limity transmisji włączone.

1. A i C poza zasięgiem, B pośrodku. Czat A → C dociera przez B (diagnostyka C: przeskoki 1), u A „✓✓ dostarczono”.
2. S: Nowy → Ewakuacja → ALARM → WYŚLIJ. Wszystkie telefony włączają syrenę i migający pełny ekran, także wyciszone.
3. A: „Potrzebuję pomocy”. Na S pojawia się w „Do reakcji” z sygnałem, a w „Komunikaty” liczniki rosną na żywo.
4. S: „Pomoc jedzie – karetka, 15 min”. Na A pojawia się karta „Pomoc jest w drodze”.
5. Wiadomość „jest ranny sąsiad” wyprzedza zwykłe wiadomości (priorytet 2, podświetlenie u Sztabu).
6. C: ogłoszenie „Woda, prąd”. A widzi je z odległością w km i pisze do C; S widzi zasób na mapie.
7. B: „Symuluj niską baterię”. B przestaje przekazywać (A → C nie dochodzi), ale SOS z B wciąż wychodzi.
8. Diagnostyka → „Wyślij FAŁSZYWY komunikat służb” i „Wyślij od kodu spoza bazy”. Sąsiedzi odrzucają, licznik „Odrzucone” rośnie, nic nie idzie dalej.

---

## 16. Mapowanie na kryteria oceny

| Kryterium | Co odpowiada |
|---|---|
| Pomysłowość (30%) | dwukierunkowy kanał sztab ⇄ mieszkańcy bez masztów; statusy zwrotne i „Pomoc jedzie”; ogłoszenia sąsiedzkie; whitelista kodów z podpisami; synchronizacja sterowana skrótem inwentarza w advertisingu; wizja mObywatel + latarnie |
| Offline i ograniczenia kryzysowe (20%) | zero serwerów; BLE w trybie samolotowym; polityka baterii; czarny interfejs OLED; limity transmisji; 240 B na wiadomość; GPS bez Usług Google Play |
| Pełny proces od zgłoszenia do reakcji (20%) | SOS / szablon → Do reakcji → „Pomoc jedzie” → karta u zgłaszającego; ALERT → syrena → odpowiedź → liczniki i lista osób → aktualizacja / odwołanie |
| Design i łatwość obsługi (20%) | czarny motyw o wysokim kontraście, przyciski ≥ 64 dp, 1 dotknięcie dla kluczowych akcji, kolor zawsze z ikoną i tekstem, syrena z migającym ekranem, szablony PL/EN/UK |
| Stabilność, synchronizacja, wdrożenie (10%) | store-and-forward w Room; inwentarz + deduplikacja; limit i kolejka połączeń; ekran diagnostyczny; 25 testów jednostkowych; przetestowane na 3 telefonach (Samsung S26, Samsung S22, Xiaomi); projekt pod integrację z mObywatelem |

---

## 17. Znane ograniczenia i plan rozwoju

- **Zasięg BLE:** kilkadziesiąt metrów między telefonami. Gęstość sieci ma znaczenie, dlatego przekaźniki na latarniach.
- **Szyfrowanie wiadomości prywatnych:** wiadomości są podpisane (autentyczność, integralność), ale nie szyfrowane. Plan: ECDH + AES-GCM dla `TEXT` do konkretnej osoby.
- **`STATUS_BATCH`:** typ jest zarezerwowany, ale niezaimplementowany. Przy limicie 240 B i osobnym podpisie każdego statusu łączenie nie daje zysku. Plan: zbiorcze potwierdzenia podpisywane przez przekaźnik zaufany przez sztab.
- **Czat w trybie Sztab:** Sztab komunikuje się komunikatami i „Pomoc jedzie”; czatu z pojedynczą osobą jeszcze nie ma.
- **LE Coded PHY (Long Range)** i pełna mapa kafelkowa (osmdroid) nie są zrobione. W prototypie jest mapa-radar offline.
- **Weryfikacja SMS** jest w prototypie symulowana.
- **Pomiar zużycia baterii** w trybach przekaźnik / tylko SOS nie został jeszcze wykonany.
- **Integracja z mObywatelem:** projektujemy z myślą o niej. Moduł offline wbudowany w aplikację, z której korzystają miliony osób, rozwiązuje problem „pustej sieci”, a kod osoby byłby powiązany ze zweryfikowanym mDowodem (poziom `ZWERYFIKOWANY`).
- **Przekaźniki BLE na latarniach:** szacunkowo **ok. 500 zł/szt.** (ESP32 / nRF52 + akumulator + panel słoneczny, bo w blackoucie latarnie nie mają zasilania). Tworzą „kręgosłup” sieci w mieście i używają tego samego protokołu.
- **iOS:** protokół jest przenośny (CoreBluetooth), ale iOS ogranicza advertising w tle.

---

## 18. Zrzuty ekranu

| Mieszkaniec | Komunikat służb | Sztab | Diagnostyka |
|---|---|---|---|
| ![Start](docs/screenshots/02-mieszkaniec-start.png) | ![Alarm](docs/screenshots/03-komunikat-alarm.png) | ![Komunikaty](docs/screenshots/05-sztab-komunikaty.png) | ![Diagnostyka](docs/screenshots/07-diagnostyka.png) |
