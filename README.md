# KryKom – łączność kryzysowa bez internetu i bez masztów

> **Cell Broadcast ostrzeże ludzi, dopóki działają maszty. My zaczynamy działać, gdy maszty padną.**

Projekt na hackathon BEST „Cyfrowa Tarcza: Systemy Odporne na Kryzys”.

## Problem

W blackoucie, powodzi czy po awarii sieci padają maszty komórkowe i internet. Alert RCB i Cell Broadcast przestają docierać, a nawet gdy działają, przekazują informację **tylko w jedną stronę**. Służby nie wiedzą, kto dostał komunikat, kto jest bezpieczny, a kto czeka na pomoc i nie może się ewakuować.

## Rozwiązanie

**KryKom** to aplikacja na Androida do krótkich wiadomości przesyłanych **z telefonu na telefon przez Bluetooth Low Energy** (mesh, store-and-forward). Działa w trybie samolotowym, bez karty SIM, bez internetu i bez żadnego serwera.

Ta sama aplikacja ma **tryb Sztab** dla służb:

- sztab wysyła **podpisane cyfrowo komunikaty** do wszystkich albo do wybranego obszaru; poziom **ALARM** włącza na telefonach mieszkańców **głośny alarm, także przy wyciszonym telefonie**;
- mieszkaniec odpowiada **jednym dotknięciem** („Jestem bezpieczny” / „Potrzebuję pomocy” / „Nie mogę się ewakuować”), a odpowiedź idzie z lokalizacją;
- sztab widzi na swoim telefonie **status każdej osoby**: dostarczono, przeczytano, odpowiedź, lokalizację i ostatni kontakt.

Każda osoba ma **osobisty kod** (skrót klucza publicznego). Telefony przyjmują i przekazują wiadomości **tylko od kodów z lokalnej bazy zarejestrowanych osób**, z poprawnym podpisem. Fałszywy „komunikat służb” albo spam od nieznanego kodu jest odrzucany i nie idzie dalej.

**Czym się wyróżniamy:** komunikatory mesh (Bitchat, Bridgefy, Briar, Berty) nie mają roli służb ani statusów zwrotnych. Systemy powiadomień ze statusami (np. Everbridge) wymagają sieci. Cell Broadcast i Alert RCB są jednokierunkowe. KryKom łączy oba światy: **dwukierunkowy kanał sztab ⇄ mieszkańcy działający bez masztów, na zwykłych telefonach**.

## Architektura: zero serwerów, zero chmury, wszystko w telefonach

```
[telefony mieszkańców] ⇄ BLE mesh ⇄ [telefon w trybie Sztab]
                       ⇄ (docelowo) [przekaźniki BLE na latarniach]
```

- Jedna aplikacja Android, dwa tryby: **Mieszkaniec** (domyślny) i **Sztab** (po wczytaniu pliku klucza sztabu i podaniu PIN-u).
- Telefon Sztabu jest zwykłym węzłem sieci, który dodatkowo podpisuje komunikaty kluczem sztabu, zbiera statusy i pokazuje ekrany sztabu. Kilka telefonów Sztabu może działać naraz i każdy zbiera statusy niezależnie.
- Wszystkie dane w lokalnej bazie SQLite (Room) na każdym telefonie.

```
android/app/src/main/java/pl/krykom/
  ble/         advertising, skanowanie, GATT server/client, MTU, kolejka i limit połączeń
  mesh/        router: duplikaty, przeskoki, priorytety, limity, store-and-forward, sesja synchronizacji
  priority/    wykrywanie słów kluczowych (PL/EN/UK) → priorytet „pilne”
  registry/    baza kodów (whitelista), REGISTRY_UPDATE, REVOKE, klucze z HELLO
  proto/       format binarny, payloady typów, kody osób, szablony PL/EN/UK
  crypto/      ECDSA P-256, Android Keystore, plik klucza sztabu
  data/        Room: encje, DAO, obsługa przychodzących wiadomości (Inbox)
  power/       polityka baterii (przekaźnik / tylko SOS)
  alarm/       alarm dźwiękowy, kanały powiadomień, pełny ekran
  service/     MeshForegroundService, silnik mesh, akcje (Messenger), GPS
  ui/resident  ekrany mieszkańca     ui/staff  ekrany Sztabu     ui/diagnostics  ekran diagnostyczny
tools/StaffKeyGen.java   generator pary kluczy sztabu
docs/                    format wiadomości, podział pracy
```

## Użyte technologie

| Element | Wybór | Dlaczego |
|---|---|---|
| Platforma | Android, Kotlin, minSdk 26, targetSdk 36 | ~95% telefonów w Polsce, pełny dostęp do BLE |
| UI | Jetpack Compose (Material 3), czarny motyw (OLED – wygaszone piksele oszczędzają baterię) o wysokim kontraście | szybkie budowanie czytelnych, dużych kontrolek |
| Komunikacja offline | **Bluetooth Low Energy, natywne API Androida** (`BluetoothLeAdvertiser`, `BluetoothLeScanner`, GATT server/client) | patrz niżej |
| Baza | Room (SQLite) | lokalnie, bez serwera |
| Format wiadomości | własny zwarty format binarny (≤ 240 B) | jedna wiadomość = jeden zapis GATT |
| Kryptografia | Android Keystore, ECDSA P-256 (SHA256withECDSA) | klucz osobisty nie opuszcza telefonu |
| Mapa (Sztab) | offline „radar” rysowany na Canvas + lista wg odległości | zero kafelków i zależności |
| QR | ZXing core (generowanie), CameraX + ML Kit Barcode (bundled, offline) | rejestracja osoby jednym skanem |
| Praca w tle | Foreground Service `connectedDevice`, powiadomienie „Tryb kryzysowy aktywny” | Android nie zabija mesh w tle |
| Alarm | kanał powiadomień o najwyższej ważności + syrena generowana w kodzie (`AudioTrack`) na strumieniu `USAGE_ALARM` + wibracje + `fullScreenIntent` | dzwoni przy wyciszonym telefonie |
| Lokalizacja | `LocationManager` (GPS) | działa w trybie samolotowym, bez Usług Google Play |

**Dlaczego BLE:**
- **niskie zużycie energii:** advertising i skanowanie w trybie niskiego poboru mogą działać godzinami, co w blackoucie ma znaczenie;
- **brak zależności od Usług Google Play:** Nearby Connections ich wymaga, a BLE działa na każdym Androidzie, także bez konta Google, na telefonach z Huawei AppGallery i na tanich telefonach;
- **łatwiejsza przyszła integracja:** BLE mają iOS, mikrokontrolery (ESP32/nRF52) i przyszłe przekaźniki na latarniach, a protokół (UUID usługi + 2 charakterystyki + format binarny) jest prosty do przeniesienia.

## Format wiadomości

Binarny, big-endian, **maks. 240 B** (mieści się w jednym zapisie GATT po negocjacji MTU 247). Szczegóły: [docs/FORMAT.md](docs/FORMAT.md).

| Pole | Rozmiar | Uwagi |
|---|---|---|
| version, type, priority, hops, maxHops | 5 × 1 B | `hops` nie wchodzi do podpisu |
| msgId | 16 B | losowe |
| senderCode, recipientCode | 8 + 8 B | 0 = do wszystkich |
| createdAt, expiresAt | 4 + 4 B | sekundy epoch |
| areaLat, areaLon, areaRadiusM | 4 + 4 + 2 B | ALERT: obszar. Inne typy: **pozycja nadawcy** (każda wiadomość niesie współrzędne, jeśli są dostępne) |
| payloadLen, payload | 2 B + ≤ 118 B | |
| sigLen, signature | 1 + 64 B | ECDSA P-256 w formacie r‖s |

Typy: `HELLO`, `TEXT`, `SOS`, `ALERT`, `ALERT_CANCEL`, `STATUS`, `REGISTRY_UPDATE`, `REVOKE` (+ zarezerwowany `STATUS_BATCH`).

## Warstwa BLE i router mesh

- Każdy telefon jednocześnie **ogłasza się** (UUID usługi KryKom; w scan response 4 B skrótu kodu + 4 B **skrótu inwentarza**), **skanuje** z filtrem po UUID i prowadzi **GATT server** (charakterystyka RX: zapis, TX: notyfikacje).
- **Synchronizacja tylko gdy trzeba:** jeśli skrót inwentarza sąsiada różni się od naszego, łączymy się jako klient GATT → `requestMtu(247)` → wymiana ramek:
  `META` (kto jestem) → `INV` (lista msgId, które mam, wg priorytetu) → `WANT` (których mi brakuje) → `MSG` (wiadomości w kolejności priorytetu).
  Po 20 s bez ruchu połączenie jest zamykane. Gdy zestaw wiadomości jest taki sam, telefony się nie łączą, co oszczędza baterię.
- Maks. **4 równoczesne połączenia GATT**, jedna próba połączenia naraz, okres karencji 15 s na sąsiada i rozstrzyganie, kto inicjuje (niższy skrót kodu), żeby dwa telefony nie łączyły się do siebie jednocześnie.
- **Cykle pracy:** skanowanie `SCAN_MODE_LOW_POWER`; przez 2 minuty `BALANCED`, gdy w sieci pojawi się SOS lub ALERT.
- **Router:** zbiór widzianych msgId (LRU 5000), limit przeskoków (8, ALERT 15), wygasanie, store-and-forward w Room (wiadomości przeżywają restart), nowa wiadomość od razu oferowana wszystkim połączonym sąsiadom.
- Uczciwie: **realny zasięg BLE między telefonami to zwykle kilkadziesiąt metrów** (więcej w otwartym terenie). Dlatego mesh, przekazywanie przez kolejne telefony i docelowo przekaźniki na latarniach.

## Osobiste kody, baza kodów, podpisy

- Przy rejestracji telefon generuje parę kluczy **ECDSA P-256 w Android Keystore**. **Kod osoby** = pierwsze 8 B SHA-256 klucza publicznego, wyświetlany w base32 jako `XXXX-XXXX-XXXXX` (do podyktowania) i jako QR.
- Każda wiadomość jest podpisana kluczem nadawcy.
- **Whitelista:** telefon przyjmuje, wyświetla i przekazuje dalej wiadomości **wyłącznie od kodów z lokalnej bazy**, z poprawnym podpisem.
- **Wyjątek bezpieczeństwa (domyślnie WŁ., przełącznik w Ustawieniach):** SOS od nieznanego kodu jest przekazywany z oznaczeniem „NIEZNANY NADAWCA” i trafia tylko na ekran Sztabu. Osoba w niebezpieczeństwie, która nie zdążyła się zarejestrować, nie zostaje odcięta.
- **Rejestracja:** mieszkaniec pokazuje QR (kod + klucz publiczny + imię), Sztab go skanuje (lub wpisuje kod ręcznie, a klucz dociera wtedy w wiadomości `HELLO`, bo kod = skrót klucza, więc powiązanie sprawdza się samo) → telefon Sztabu rozsyła podpisany `REGISTRY_UPDATE`, który synchronizuje się po mesh jak każda inna wiadomość. Weryfikacja SMS/mObywatel jest w prototypie **symulowana**.
- **Blokada:** Sztab może zablokować kod (`REVOKE`), a telefony przestają go przyjmować i przekazywać.
- **Klucz sztabu:** `tools/StaffKeyGen.java` generuje parę. Klucz publiczny jest wbudowany w aplikację (`assets/staff_public.key`), a prywatny trafia tylko na telefony sztabu jako plik zaszyfrowany PIN-em (PBKDF2-SHA256 + AES-GCM). Po imporcie jest przechowywany zaszyfrowany kluczem z Android Keystore. `ALERT`, `ALERT_CANCEL`, `REGISTRY_UPDATE` i `REVOKE` bez poprawnego podpisu sztabu są odrzucane.
- **Poziomy zaufania** (widoczne w trybie Sztab): `ZWERYFIKOWANY` (docelowo mObywatel), `ZAREJESTROWANY`, `NIEZNANY`.

## Priorytetyzacja słowami kluczowymi

- Priorytet ustala telefon nadawcy i jest objęty podpisem: `0 SOS` → `1 ALERT/REVOKE/REGISTRY_UPDATE` → `2 pilne` → `3 STATUS` → `4 zwykłe`.
- Treść `TEXT` jest sprawdzana według słownika [assets/keywords.txt](android/app/src/main/assets/keywords.txt) (PL/EN/UK): *ranny, nieprzytomny, krew, nie oddycha, pożar, gaz, powódź, pomocy, insulina…* Dopasowanie ignoruje wielkość liter i polskie znaki i działa po rdzeniu (`rann` → ranny/ranna/rannych).
- Po wykryciu słowa kluczowego czat proponuje **jednym dotknięciem zamianę na SOS z lokalizacją**.
- W trybie Sztab słowa kluczowe są **podświetlane** w treściach.
- Kolejność wysyłki i przekazywania wynika z priorytetu (inwentarz i wysyłka są sortowane).

## Limity transmisji

| Limit | Wartość |
|---|---|
| Rozmiar | ≤ 240 B na wiadomość, tekst ≤ 118 B (~110 znaków PL), brak zdjęć i plików |
| Na kod nadawcy (sprawdza **każdy** przekazujący telefon) | 3 SOS / 10 min, 5 pilnych / 10 min, 20 wiadomości / 10 min (statusy osobno: 40 / 10 min) |
| Na fizycznego sąsiada | 60 wiadomości / min |
| Budżet radiowy telefonu | 30 przekazanych cudzych wiadomości / min |
| Przeskoki | 8 (ALERT: 15) |
| Ważność | zwykłe 24 h, statusy 6 h, ALERT wg wyboru sztabu (1/6/24 h), rejestracje 30 dni |
| Duplikaty | zbiór widzianych msgId, nigdy dwa razy ta sama wiadomość |

Ochrona przed nadużyciem typu „każdy pisze ‘pomocy’, żeby być pierwszy”: wiadomości pilne mają osobny, niski limit.

## Polityka baterii

- **Bateria ≥ progu (domyślnie 50%) lub ładowanie:** telefon jest **pełnym przekaźnikiem**.
- **Poniżej progu:** telefon **nie przekazuje cudzych wiadomości** i **może wysyłać tylko SOS** (oraz odpowiedź na komunikat służb, bo od niej może zależeć życie). Nadal **odbiera** komunikaty służb z alarmem i wiadomości do siebie.
- Telefony Sztabu są zawsze przekaźnikami (zakładamy powerbank).
- UI pokazuje rolę: „Twój telefon pomaga przekazywać wiadomości” / „Oszczędzanie baterii: tylko SOS”. Na demo jest przełącznik „Symuluj niską baterię”.
- Moduł BLE śpi, gdy tryb kryzysowy jest wyłączony.

## Alarm dźwiękowy

- **ALARM:** syrena (narastający i opadający ton 600–1450 Hz, generowany w aplikacji, więc nie zależy od dzwonków telefonu) w pętli na strumieniu `USAGE_ALARM` (gra przy wyciszonym dzwonku; głośność alarmu jest na czas alarmu ustawiana na maksimum), powtarzane wibracje, **pełnoekranowe powiadomienie** (`fullScreenIntent`, działa na zablokowanym ekranie). Ekran pokazuje się na blokadzie, z pełną jasnością, i miga (ok. 1,4 razy na sekundę) w kolorze alarmu. Gra do „Rozumiem” albo do wyboru odpowiedzi. OSTRZEŻENIE: 5 s syreny.
- **OSTRZEŻENIE:** pojedynczy sygnał + wibracje. **INFORMACJA:** zwykłe powiadomienie.
- Otwarcie komunikatu automatycznie wysyła status **READ**, a odebranie wysyła **DELIVERED**.
- W trybie Sztab nowe SOS lub prośba o pomoc daje krótki sygnał i wibrację.
- W Ustawieniach są przyciski do uprawnień „alarm pełnoekranowy” (Android 14+) i „Nie przeszkadzać”.

## Tryb Mieszkaniec

1. **Rejestracja (raz):** imię, telefon → kod osoby + QR → ekran zgód z prostym wyjaśnieniem.
2. **Start:** pasek stanu (tryb kryzysowy, „Urządzenia obok: N”, rola wg baterii), **duży czerwony SOS** (przytrzymaj 2 s), trzy duże szablony, lista komunikatów służb.
3. **Czat:** kanał „Okolica” + kontakty z bazy kodów; status wiadomości ⏳ w drodze / ✓ przekazano / ✓✓ dostarczono.
4. **Komunikat służb:** pełny ekran w kolorze poziomu, „✓ Zweryfikowany komunikat służb”, 3 duże odpowiedzi, opcjonalne „adres / piętro”.
5. **Zgłoś za kogoś:** imię + szablon + adres.
   **Ogłoszenia (pomoc sąsiedzka):** „mam wodę / jedzenie / prąd / leki / nocleg / transport do podzielenia się” + opis. Ogłoszenie zawiera współrzędne autora (gdy telefon zna pozycję; bez GPS wysyła się bez nich); u innych lista jest posortowana od najbliższych, z odległością w km i przyciskiem „Napisz” do autora. Sztab widzi ogłoszenia na mapie (kwadraty) i w liście „Zasoby od mieszkańców”. Autor wybiera ważność (2 h – 3 dni) i może usunąć ogłoszenie wcześniej (wiadomość OFFER_CANCEL usuwa je u wszystkich). Telefon w trybie oszczędzania baterii nie publikuje ani nie pokazuje ogłoszeń (i ich nie przekazuje).
6. **Pomoc w drodze:** gdy Sztab stuknie „Pomoc jedzie” przy zgłoszeniu, osoba, która wysłała SOS, dostaje powiadomienie i dużą niebieską kartę „Pomoc jest w drodze” (z notatką, np. „karetka, ok. 15 min”).
7. **Ustawienia:** tryb kryzysowy, próg baterii, język szablonów (PL/EN/UK), tryb Sztab (plik klucza + PIN), diagnostyka.

## Tryb Sztab

Dolny pasek z 5 zakładkami, duże liczby, kolor zawsze razem z ikoną i tekstem.

1. **Do reakcji:** SOS (także od NIEZNANYCH), „potrzebuję pomocy”, „nie mogę się ewakuować”, „potrzebuję leków” i pilne wiadomości, posortowane wg priorytetu i czasu, z podświetlonymi słowami kluczowymi, poziomem zaufania, odległością i współrzędnymi. Jedno dotknięcie: **„Przyjęte”**.
2. **Nowy komunikat:** szablon → poziom → **WYŚLIJ**; opcjonalnie edycja treści, obszar (500 m / 1 km / 3 km od bieżącej lokalizacji) i ważność.
3. **Komunikaty:** liczniki *dostarczono / przeczytano / bezpieczni / pomocy / nie mogą się ewakuować* rosnące na żywo. Szczegóły: lista osób („potwierdzono”, „brak informacji (ostatni kontakt X min temu)”, „brak kontaktu od początku”), **Aktualizuj** (nowa wersja, stara oznaczona jako nieaktualna) i **Odwołaj**.
4. **Mapa (offline):** radar względem pozycji Sztabu z markerami wg odpowiedzi (zielony/żółty/czerwony/szary) i okręgami obszarów komunikatów, a pod nim lista wg odległości.
5. **Osoby:** wyszukiwarka, dodanie przez **skan QR** lub wpisanie kodu (→ `REGISTRY_UPDATE`), **Zablokuj kod** (→ `REVOKE`).

## Ekran diagnostyczny

Ustawienia → Diagnostyka BLE (w obu trybach): stan Bluetooth, sąsiedzi (skrót kodu, RSSI, stan synchronizacji), połączenia GATT z MTU, rola wg baterii, liczniki wysłanych / odebranych / przyjętych / przekazanych / **odrzuconych z powodem** (zły podpis, fałszywy komunikat służb, nieznany kod, zablokowany kod, limit, duplikat, wygasła), dziennik zdarzeń. Są tu też **przyciski testów bezpieczeństwa**: „Wyślij FAŁSZYWY komunikat służb” i „Wyślij od kodu spoza bazy”.

## Minimalna liczba kliknięć

| Akcja | Dotknięcia |
|---|---|
| Wysłanie SOS z lokalizacją | **1** (przytrzymanie 2 s, żeby nie wysłać przypadkiem) |
| „Jestem bezpieczny” / „Potrzebuję pomocy” / „Potrzebuję leków” | **1** |
| Odpowiedź na komunikat służb (ekran otwiera się sam) | **1** |
| Wyciszenie alarmu | **1** („Rozumiem”) |
| Zamiana pilnej wiadomości na SOS | **1** |
| Sztab: wysłanie ALARMU | **3** w zakładce „Nowy” (szablon → poziom → Wyślij) |
| Sztab: oznaczenie zgłoszenia jako obsługiwane | **1** („Przyjęte”) |
| Sztab: rejestracja osoby | **2** (Osoby → Skanuj QR) |

## Uruchomienie

**Wymagania:** JDK 17+ (np. JBR z Android Studio), Android SDK 36. Telefony z Androidem 8.0+ i BLE.

```bash
cd android
./gradlew assembleDebug           # APK: android/app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest       # testy jednostkowe proto/crypto/registry/mesh/priority
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

**Klucz sztabu (produkcyjnie):**

```bash
java tools/StaffKeyGen.java <PIN> tools/out
cp tools/out/staff_public.key android/app/src/main/assets/staff_public.key   # wbudowany w aplikację
rm android/app/src/main/assets/demo_staff_key.krykom                          # usuń klucz demo
# przebuduj APK; plik tools/out/staff_key.krykom przekaż tylko na telefony sztabu
```

**Przełączenie w tryb Sztab:** Ustawienia → Tryb Sztab → „Wybierz plik klucza” (`staff_key.krykom`) → PIN → „Przełącz w tryb Sztab”.
Na demo: **„Użyj klucza demo (PIN 1234)”**. ⚠️ Klucz demo jest jawnie w repozytorium i służy wyłącznie do prezentacji.

**Baza kodów:** budowana na żywo. Mieszkaniec pokazuje QR (Ustawienia → Pokaż QR), Sztab skanuje (Osoby → Skanuj QR). Rejestracja rozchodzi się po sieci podpisanym `REGISTRY_UPDATE`.

## Scenariusz demo (5 min)

Telefony A, B, C (mieszkańcy) i S (Sztab), wszystkie w trybie samolotowym z włączonym Bluetoothem.
Przygotowanie: na S tryb Sztab, a w zakładce Osoby skan QR telefonów A, B, C.

1. A i C poza zasięgiem, B pośrodku. Czat A → C dociera przez B (diagnostyka C: przeskoki 1), u A „✓✓ dostarczono”.
2. S: Nowy → Ewakuacja → ALARM → WYŚLIJ. Wszystkie telefony włączają alarm i pełny ekran, także wyciszone.
3. A: „Potrzebuję pomocy”. Na S pojawia się w „Do reakcji” z sygnałem, a w „Komunikaty” liczniki rosną na żywo.
4. Wiadomość „jest ranny sąsiad” wyprzedza zwykłe wiadomości (priorytet 2, podświetlenie u Sztabu).
5. B: „Symuluj niską baterię”. Przestaje przekazywać (A → C nie dochodzi), ale SOS z B wciąż wychodzi.
6. Diagnostyka → „Wyślij FAŁSZYWY komunikat służb” i „Wyślij od kodu spoza bazy”. Sąsiedzi odrzucają, licznik „Odrzucone: fałszywy komunikat służb / nieznany kod” rośnie, nic nie idzie dalej.

## Mapowanie na kryteria oceny

| Kryterium | Co odpowiada |
|---|---|
| Pomysłowość (30%) | dwukierunkowy kanał sztab ⇄ mieszkańcy bez masztów; statusy zwrotne; whitelista kodów z podpisami; synchronizacja inwentarzem sterowana skrótem w advertisingu; wizja mObywatel + latarnie |
| Offline i ograniczenia kryzysowe (20%) | zero serwerów; BLE w trybie samolotowym; polityka baterii; limity transmisji; 240 B na wiadomość; GPS bez Usług Google Play |
| Pełny proces od zgłoszenia do reakcji (20%) | SOS / szablon → Do reakcji → „Przyjęte”; ALERT → alarm → odpowiedź → liczniki i lista osób → aktualizacja / odwołanie |
| Design i łatwość obsługi (20%) | ciemny motyw o wysokim kontraście, przyciski ≥ 64 dp, 1 dotknięcie dla kluczowych akcji, kolor zawsze z ikoną i tekstem, czarne tło (OLED), alarm jako syrena z migającym ekranem, szablony PL/EN/UK |
| Stabilność, synchronizacja, wdrożenie (10%) | store-and-forward w Room; inwentarz + deduplikacja; limit i kolejka połączeń; ekran diagnostyczny; 22 testy jednostkowe; projekt pod integrację z mObywatelem |

## Znane ograniczenia i plan rozwoju

- **Zasięg BLE:** kilkadziesiąt metrów między telefonami. Gęstość sieci ma znaczenie, dlatego przekaźniki na latarniach.
- **Szyfrowanie wiadomości prywatnych:** wiadomości są podpisane (autentyczność, integralność), ale nie szyfrowane. Plan: ECDH + AES-GCM dla `TEXT` do konkretnej osoby.
- **`STATUS_BATCH`:** typ jest zarezerwowany, ale niezaimplementowany. Przy limicie 240 B i osobnym podpisie każdego statusu łączenie nie daje zysku. Plan: zbiorcze potwierdzenia podpisywane przez przekaźnik zaufany przez sztab.
- **LE Coded PHY (Long Range)** i pełna mapa kafelkowa (osmdroid) nie są zrobione. W prototypie jest mapa-radar offline.
- **Weryfikacja SMS** jest w prototypie symulowana.
- **Pomiar zużycia baterii** w trybach przekaźnik / tylko SOS nie został jeszcze wykonany.
- **Integracja z mObywatelem:** projektujemy z myślą o integracji. Moduł offline wbudowany w aplikację, z której korzystają miliony osób, rozwiązuje problem „pustej sieci”, a kod osoby byłby powiązany ze zweryfikowanym mDowodem (poziom `ZWERYFIKOWANY`).
- **Przekaźniki BLE na latarniach:** szacunkowo **ok. 500 zł/szt.** (ESP32/nRF52 + akumulator + panel słoneczny, bo w blackoucie latarnie nie mają zasilania). Tworzą „kręgosłup” sieci w mieście i używają tego samego protokołu.
- **iOS:** protokół jest przenośny (CoreBluetooth), ale iOS ogranicza advertising w tle.

## Zrzuty ekranu

| Mieszkaniec | Komunikat służb | Sztab | Diagnostyka |
|---|---|---|---|
| ![Start](docs/screenshots/02-mieszkaniec-start.png) | ![Alarm](docs/screenshots/03-komunikat-alarm.png) | ![Komunikaty](docs/screenshots/05-sztab-komunikaty.png) | ![Diagnostyka](docs/screenshots/07-diagnostyka.png) |
