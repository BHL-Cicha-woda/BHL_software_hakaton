## 0. Kontekst i ograniczenia czasowe

Budujesz działający prototyp na 24-godzinny hackathon BEST „Cyfrowa Tarcza: Systemy Odporne na Kryzys”.

- Koniec pracy: **niedziela 6.12.2026, 12:00**. Prezentacja multimedialna musi być wysłana do **11:45**.
- Ocena: pomysłowość (30%), praca offline i ograniczenia kryzysowe (20%), praktyczne zastosowanie i pełny proces od zgłoszenia do reakcji (20%), design i łatwość obsługi (20%), stabilność, synchronizacja i potencjał wdrożenia (10%).
- Kryterium designu z regulaminu, które traktujemy jako nadrzędną zasadę UX: **„minimalna liczba kliknięć w sytuacji stresowej”**, maksymalna czytelność (wysoki kontrast, jasna hierarchia), obsługa bez instrukcji.
- Wymagana dokumentacja w repozytorium z opisem użytych technologii i rozwiązań.
- Zespół: 3
- Nazwa projektu: KryKom
- aplikacja po polsku
- przy wysyłaniu wiadomości aplikacja w miarę możliwości wysyła także współrzędne

**Produktem jest wyłącznie aplikacja na Androida.** Nie ma panelu webowego, serwera ani aplikacji na laptopa.

**Priorytet absolutny: działające demo na 3–4 telefonach z Androidem.** Lepiej mniej funkcji, które działają stabilnie, niż dużo niedokończonych.

---

## 1. Pomysł

**Aplikacja na Androida** do wymiany krótkich wiadomości tekstowych **bez internetu i bez zasięgu sieci komórkowej**. Telefony komunikują się przez **Bluetooth Low Energy (BLE)** i przekazują wiadomości dalej („z telefonu na telefon”, store-and-forward), aż dotrą do adresata.

Ta sama aplikacja ma **tryb Sztab** dla służb. Z telefonu w tym trybie sztab wysyła **podpisane cyfrowo komunikaty** do wszystkich lub do wybranego obszaru – komunikat ALARM uruchamia **alarm dźwiękowy** na telefonach mieszkańców. Sztab widzi na swoim telefonie **status każdej osoby**: dostarczono, przeczytano, odpowiedź z szablonu, lokalizacja.

Każda osoba ma **osobisty kod**. Telefony przyjmują i przekazują wiadomości tylko od kodów obecnych w lokalnej **bazie zarejestrowanych użytkowników**.

**Wyróżnik:** dwukierunkowy kanał kryzysowy sztab ⇄ mieszkańcy, działający bez internetu i masztów, na zwykłych telefonach, ze statusami zwrotnymi dla sztabu. Istniejące komunikatory mesh (Bitchat, Bridgefy, Briar, Berty) nie mają roli służb ani statusów; systemy powiadomień ze statusami (Everbridge) wymagają sieci; Cell Broadcast i Alert RCB są jednokierunkowe.

**Wizja docelowa (tylko README i prezentacja, nie implementujemy):**
- **integracja z mObywatelem** – moduł offline wbudowany w aplikację, z której korzystają miliony osób (rozwiązuje problem „pustej sieci”), tożsamość i kod osoby powiązane ze zweryfikowanym mDowodem;
- **stałe przekaźniki BLE na latarniach ulicznych** – szacunkowo ok. 500 zł za sztukę, z własnym akumulatorem/panelem słonecznym (w blackoucie latarnie nie mają zasilania), tworzące „kręgosłup” sieci w mieście.

---

## 2. Architektura – „zero serwerów, zero chmury”

```
[telefony mieszkańców] ⇄ BLE mesh ⇄ [telefon w trybie Sztab]
                       ⇄ (docelowo) [przekaźniki BLE na latarniach]
```

- **Jedna aplikacja Android** z dwoma trybami: *Mieszkaniec* (domyślny) i *Sztab*.
- Telefon w trybie Sztab jest zwykłym węzłem sieci mesh, który dodatkowo:
  - posiada klucz prywatny sztabu i podpisuje nim komunikaty,
  - zbiera statusy i zgłoszenia ze wszystkich telefonów,
  - pokazuje ekrany sztabu (sekcja 13).
- Może działać kilka telefonów w trybie Sztab jednocześnie (np. różne ekipy); każdy zbiera statusy niezależnie z sieci.
- Wszystkie dane w lokalnej bazie SQLite (Room) na każdym telefonie. Brak serwera, chmury i laptopa.

---

## 3. Stos technologiczny (lekki – nie dodawaj innych zależności bez wyraźnej potrzeby)

| Element | Wybór |
|---|---|
| Platforma | **Android**, Kotlin, minSdk 26, targetSdk aktualny |
| UI | Jetpack Compose (Material 3), wysoki kontrast |
| Komunikacja offline | **Bluetooth Low Energy – natywne API Androida** (`BluetoothLeAdvertiser`, `BluetoothLeScanner`, GATT server/client), bez zewnętrznych bibliotek mesh i bez Usług Google Play |
| Baza | Room (SQLite) |
| Format wiadomości | własny zwarty format binarny (sekcja 5) – bez JSON w sieci mesh |
| Kryptografia | Android Keystore, ECDSA P-256 (SHA256withECDSA) |
| Mapa offline (tryb Sztab) | osmdroid z kafelkami tylko dla obszaru demo w assets; fallback: lista z adresami/odległością |
| Skanowanie QR (rejestracja w trybie Sztab) | CameraX + ML Kit Barcode Scanning (bundled, działa offline); fallback: ręczne wpisanie kodu |
| Praca w tle | Foreground Service (`connectedDevice`) ze stałym powiadomieniem „Tryb kryzysowy aktywny” |
| Alarm | `NotificationChannel` o najwyższej ważności + odtwarzanie przez strumień `USAGE_ALARM` + wibracje |

---

## 4. Struktura repozytorium

```
/android/
  app/src/main/java/.../
    ble/                  # advertising, skanowanie, GATT server/client, MTU, kolejka połączeń
    mesh/                 # router: duplikaty, przeskoki, priorytety, limity, store-and-forward
    priority/             # wykrywanie słów kluczowych i nadawanie priorytetu
    registry/             # baza kodów zarejestrowanych osób (whitelist), REGISTRY_UPDATE, REVOKE
    proto/                # kodowanie/dekodowanie formatu binarnego
    crypto/               # klucze, podpisy, weryfikacja
    data/                 # Room: encje, DAO
    power/                # polityka baterii (przekaźnik / tylko SOS)
    alarm/                # alarm dźwiękowy
    service/              # MeshForegroundService
    ui/resident/          # ekrany mieszkańca
    ui/staff/             # ekrany trybu Sztab
    ui/diagnostics/       # ekran diagnostyczny BLE
  app/src/main/assets/tiles/   # kafelki mapy dla obszaru demo
/docs/                    # architektura, format wiadomości, zrzuty ekranu
/tools/                   # generator pary kluczy sztabu, generator przykładowej bazy kodów
README.md
```

---

## 5. Format wiadomości (binarny, big-endian)

| Pole | Rozmiar | Uwagi |
|---|---|---|
| version | 1 B | = 1 |
| type | 1 B | patrz niżej |
| priority | 1 B | 0 = SOS/krytyczne, 1 = ALERT służb, 2 = pilne (słowa kluczowe), 3 = status, 4 = zwykła |
| hops | 1 B | zwiększane przy przekazaniu; **nie wchodzi do podpisu** |
| maxHops | 1 B | domyślnie 8 |
| msgId | 16 B | losowe UUID |
| senderCode | 8 B | osobisty kod nadawcy (sekcja 7) |
| recipientCode | 8 B | same zera = do wszystkich |
| createdAt | 4 B | sekundy epoch |
| expiresAt | 4 B | po tym czasie nie przekazuj i usuń |
| areaLat, areaLon | 4 B + 4 B | int (stopnie × 1e6); 0 = brak obszaru |
| areaRadiusM | 2 B | 0 = cały obszar |
| payloadLen | 2 B | |
| payload | zmienny | UTF-8 lub dane typu |
| sigLen | 1 B | |
| signature | zmienny | ECDSA nad wszystkimi polami poza `hops` |

**Limit rozmiaru: 240 B na wiadomość** (mieści się w jednym zapisie GATT po negocjacji MTU ≥ 247). Tekst wiadomości ograniczony w UI do ok. 120 znaków.

**Typy:**
- `0 HELLO` – ogłoszenie obecności: kod osoby (klucz publiczny jest w bazie kodów).
- `1 TEXT` – wiadomość prywatna (recipientCode ≠ 0) lub ogłoszenie do okolicy (recipientCode = 0).
- `2 SOS` – kod szablonu/krótka treść + lokalizacja.
- `3 ALERT` – komunikat sztabu: poziom (INFO/WARNING/ALARM), tekst, opcjonalnie kod szablonu, `alertVersion`. **Wymaga podpisu kluczem sztabu.**
- `4 ALERT_CANCEL` – odwołanie komunikatu (ref msgId). Podpis sztabu.
- `5 STATUS` – status osoby: refMsgId, stan (DELIVERED/READ/RESPONDED), kod odpowiedzi, opcjonalnie lat/lon, adres/piętro.
- `6 STATUS_BATCH` – wiele statusów naraz (zbierane przez przekazujący telefon, wysyłane co ~10 s).
- `7 REGISTRY_UPDATE` – dodanie osób do bazy kodów (kod + klucz publiczny + imię). Podpis sztabu.
- `8 REVOKE` – usunięcie/zablokowanie kodu (spamer). Podpis sztabu.

**Kody szablonów** (wyświetlane w języku telefonu – PL, EN, UK):
`01` Jestem bezpieczny · `02` Potrzebuję pomocy · `03` Nie mogę się ewakuować · `04` Potrzebuję leków · `05` Mam wodę/prąd do podzielenia się · `10` Ewakuacja · `11` Punkt wody · `12` Punkt ładowania · `13` Zagrożenie na drodze.

---

## 6. Warstwa BLE

- Każdy telefon jednocześnie:
  - **ogłasza się** (advertising) własnym UUID usługi aplikacji + 4 B skrótu swojego kodu w danych serwisowych,
  - **skanuje** z filtrem po UUID usługi,
  - prowadzi **GATT server** z charakterystyką do zapisu wiadomości (write) i charakterystyką powiadomień (notify).
- Po wykryciu sąsiada: połączenie GATT jako klient → `requestMtu(247)` (lub więcej) → wymiana „inwentarza” (lista msgId, które mam) → wysyłka brakujących wiadomości w kolejności priorytetu → rozłączenie lub utrzymanie, jeśli trwa ruch.
- Maks. 4 równoczesne połączenia GATT na telefon; kolejka połączeń, żeby nie przeciążać stosu Bluetooth.
- **Cykle pracy dla oszczędzania baterii:** skanowanie w trybie `SCAN_MODE_LOW_POWER` z oknami co kilkanaście sekund; tryb `BALANCED`, gdy w okolicy jest ruch, SOS lub ALERT.
- Jeśli telefon obsługuje **LE Coded PHY (Bluetooth 5 Long Range)**, użyj go do advertisingu dla większego zasięgu (opcjonalnie, P2) – inaczej domyślne 1M PHY.
- Uprawnienia Android 12+: `BLUETOOTH_SCAN` (z `neverForLocation`, jeśli nie potrzebujemy lokalizacji z BLE), `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`; lokalizacja tylko do dołączania pozycji przy SOS/odpowiedziach.
- Uczciwie w README: realny zasięg BLE między telefonami to zwykle kilkadziesiąt metrów (więcej w otwartym terenie) – dlatego mesh, przekazywanie i docelowo przekaźniki na latarniach.

---

## 7. Osobisty kod, baza kodów i bezpieczeństwo

**Osobisty kod osoby**
- Przy rejestracji telefon generuje parę kluczy w Android Keystore.
- **Kod osoby** = pierwsze 8 B SHA-256 klucza publicznego, wyświetlany użytkownikowi w czytelnej formie, np. `K7P2-QX9M` (base32, do podyktowania lub pokazania jako QR).
- Każda wiadomość jest podpisana kluczem nadawcy.

**Baza kodów (whitelist)**
- Każdy telefon ma lokalną bazę: kod → klucz publiczny, imię, numer telefonu, poziom zaufania.
- **Telefon przyjmuje, wyświetla i przekazuje dalej wiadomości wyłącznie od kodów obecnych w bazie**, z poprawnym podpisem. Wiadomości od nieznanych kodów są odrzucane i nie są przekazywane.
- **Wyjątek bezpieczeństwa (konfigurowalny, domyślnie WŁ):** `SOS` od nieznanego kodu jest przekazywany dalej z oznaczeniem „NIEZNANY NADAWCA”, ale nie jest wyświetlany zwykłym użytkownikom – trafia tylko na telefony w trybie Sztab. Uzasadnienie: osoba w niebezpieczeństwie, która nie zdążyła się zarejestrować, nie może zostać odcięta. Zespół może wyłączyć wyjątek jednym ustawieniem.
- Skąd baza w prototypie:
  - rejestracja (docelowo weryfikacja SMS/mObywatel – **tylko symulacja**): nowy użytkownik pokazuje swój kod jako QR, telefon w trybie Sztab go skanuje (lub kod jest wpisywany ręcznie) i dodaje do bazy;
  - telefon Sztabu rozsyła podpisane `REGISTRY_UPDATE`, które synchronizują się po mesh jak inne wiadomości;
  - na demo dopuszczalny wstępnie wgrany plik bazy z `tools/`.
- Sztab może **zablokować kod** (`REVOKE`) – telefony przestają go przyjmować i przekazywać.

**Klucz sztabu**
- `tools/` generuje parę kluczy. Klucz publiczny wbudowany na sztywno w aplikację; klucz prywatny importowany tylko na telefony sztabu (plik + PIN przy przełączeniu w tryb Sztab).
- ALERT, ALERT_CANCEL, REGISTRY_UPDATE i REVOKE bez poprawnego podpisu sztabu są odrzucane.

**Poziomy zaufania (widoczne w trybie Sztab):** `ZWERYFIKOWANY` (docelowo mObywatel), `ZAREJESTROWANY` (w bazie kodów), `NIEZNANY` (tylko przy wyjątku SOS).

---

## 8. Priorytetyzacja (słowa kluczowe)

- Priorytet ustala **telefon nadawcy** przy tworzeniu wiadomości i jest objęty podpisem.
- Typy SOS i ALERT mają priorytet z definicji. Dla wiadomości `TEXT` aplikacja **skanuje treść pod kątem słów kluczowych** i podnosi priorytet do „pilne” (2), np.:
  - zagrożenie życia: *ranny, nieprzytomny, krew, zawał, nie oddycha, uwięziony, tonie, dziecko, poród*;
  - zagrożenia: *pożar, ogień, dym, gaz, woda, zalane, powódź, zawalony, prąd*;
  - prośby: *pomocy, ratunku, SOS, ewakuacja, leki, insulina*.
- Słownik w pliku konfiguracyjnym (PL + EN + UK), dopasowanie bez polskich znaków i bez wielkości liter, z obsługą odmiany (dopasowanie po rdzeniu, np. `ran` → ranny/ranna/rannych).
- Przy wykryciu słowa kluczowego UI proponuje jednym dotknięciem zamianę na SOS z lokalizacją.
- Kolejność wysyłki i przekazywania: **SOS → ALERT/ALERT_CANCEL/REVOKE/REGISTRY_UPDATE → pilne (słowa kluczowe) → STATUS → zwykłe TEXT**.
- Ochrona przed nadużyciem („każdy pisze ‘pomocy’, żeby być pierwszy”): wiadomości pilne liczą się do osobnego, niskiego limitu (sekcja 9).
- W trybie Sztab słowa kluczowe są podświetlane w treściach.

---

## 9. Limity transmisji

- **Rozmiar:** maks. 240 B na wiadomość; tekst do ~120 znaków; brak zdjęć i plików.
- **Na kod nadawcy** (egzekwowane przez każdy przekazujący telefon): maks. 3 SOS / 10 min, maks. 5 wiadomości pilnych / 10 min, maks. 20 wiadomości łącznie / 10 min. Nadmiar nie jest przekazywany.
- **Na fizycznego sąsiada** (adres BLE połączenia): maks. ok. 60 wiadomości / min – nadmiar odrzucany, nawet jeśli pochodzi z wielu kodów.
- **Na telefon (budżet radiowy):** maks. ok. 30 przekazanych wiadomości / min, statusy łączone w `STATUS_BATCH`.
- **Przeskoki:** `maxHops` = 8 (ALERT sztabu może mieć 15).
- **Ważność:** zwykłe wiadomości 24 h, statusy 6 h, ALERT wg ustawienia sztabu; po wygaśnięciu usuwane i nieprzekazywane.
- **Duplikaty:** zbiór widzianych msgId (LRU) – nigdy dwa razy ta sama wiadomość.

---

## 10. Polityka baterii (przekaźnik vs tylko SOS)

- **Bateria pełna / wysoka** (≥ progu, domyślnie 50%, wartość w ustawieniach; lub telefon ładuje się): telefon jest **pełnym przekaźnikiem** – przekazuje cudze wiadomości, wysyła wszystko.
- **Bateria poniżej progu:** telefon **nie przekazuje cudzych wiadomości** i **może wysyłać tylko sygnały SOS**. Nadal **odbiera** komunikaty służb (z alarmem dźwiękowym) i wiadomości adresowane do niego. Skanowanie w trybie najniższego poboru.
- Telefony w trybie Sztab są zawsze przekaźnikami (zakładamy powerbank/zasilanie).
- UI pokazuje rolę: „Twój telefon pomaga przekazywać wiadomości” / „Oszczędzanie baterii: tylko SOS”.
- Moduł BLE śpi, gdy tryb kryzysowy jest wyłączony.

---

## 11. Alarm dźwiękowy

- Komunikat ALERT o poziomie **ALARM**: głośny, powtarzający się dźwięk przez strumień alarmowy (`USAGE_ALARM`) + wibracje + pełnoekranowe powiadomienie (`fullScreenIntent`), **także przy wyciszonym telefonie** (kanał powiadomień o najwyższej ważności; jeśli trzeba – prośba o dostęp do trybu „Nie przeszkadzać” przy rejestracji).
- Alarm gra do momentu potwierdzenia jednym dużym przyciskiem („Rozumiem”) lub wybrania odpowiedzi.
- WARNING: pojedynczy sygnał + wibracje; INFO: zwykłe powiadomienie.
- Potwierdzenie przeczytania automatycznie wysyła status READ.
- W trybie Sztab: nowe SOS uruchamia krótki sygnał dźwiękowy i wibrację.

---

## 12. Tryb Mieszkaniec – ekrany (minimum kliknięć)

Zasady UX: wysoki kontrast, duże przyciski (min. 56 dp), **każda kluczowa akcja w maks. 1–2 dotknięciach**, czytelność bez instrukcji, także dla seniorów.

1. **Rejestracja (jednorazowa):** imię, numer telefonu → wygenerowanie kodu osoby (wyświetlony + QR) → ekran uprawnień z prostym wyjaśnieniem każdego.
2. **Ekran główny:**
   - pasek stanu: tryb kryzysowy, „Urządzenia obok: N”, rola wg baterii;
   - duży czerwony przycisk **SOS** (przytrzymaj 2 s → wysłane z lokalizacją, bez dodatkowych pytań);
   - trzy duże przyciski szablonów: Jestem bezpieczny / Potrzebuję pomocy / Potrzebuję leków (1 dotknięcie = wysłane);
   - lista ostatnich komunikatów służb.
3. **Czat:** kontakty z bazy kodów, rozmowa, kanał „Okolica”; status wiadomości: w drodze / przekazano / dostarczono.
4. **Komunikat służb (pełny ekran + alarm):** kolor wg poziomu, znaczek „✓ Zweryfikowany komunikat służb”, treść, 3 duże przyciski odpowiedzi (01/02/03) – jedno dotknięcie wysyła odpowiedź z lokalizacją; opcjonalne pole „adres / piętro”.
5. **„Zgłoś za kogoś”:** imię osoby + szablon + adres.
6. **Tryb krytyczny:** ciemny ekran, tylko SOS i komunikaty służb.
7. **Ustawienia:** tryb kryzysowy, próg baterii, przełączenie w tryb Sztab (plik klucza + PIN), język.

---

## 13. Tryb Sztab – ekrany na telefonie

Ten sam telefon i ta sama aplikacja, po przełączeniu w tryb Sztab (plik klucza + PIN). Dolny pasek nawigacji z 5 zakładkami, duże liczby, kolory statusów zawsze z ikoną i tekstem.

1. **Do reakcji (ekran startowy):** SOS (w tym od NIEZNANYCH), „potrzebuję pomocy”, „nie mogę się ewakuować” i wiadomości pilne – sortowane wg priorytetu i czasu, z podświetlonymi słowami kluczowymi, poziomem zaufania, adresem/odległością. Akcja jednym dotknięciem: „Przyjęte” (oznacza zgłoszenie jako obsługiwane).
2. **Nowy komunikat (maks. 3 dotknięcia):** szablon → poziom (INFO/WARNING/ALARM) → duży przycisk **Wyślij**; opcjonalnie edycja treści, obszar (promień od bieżącej lokalizacji lub punkt na mapie) i ważność.
3. **Komunikaty:** lista wysłanych komunikatów z licznikami *dostarczono / przeczytano / bezpieczni / potrzebują pomocy / nie mogą się ewakuować*; wejście w komunikat → lista osób ze stanami: „potwierdzono”, „brak informacji (ostatni kontakt X min temu)”, „brak kontaktu od początku”; przyciski Aktualizuj / Odwołaj.
4. **Mapa offline:** markery wg odpowiedzi (zielony/żółty/czerwony + ikona), okręgi obszarów komunikatów, własna pozycja. Fallback: lista posortowana wg odległości.
5. **Osoby / baza kodów:** wyszukiwarka, dodanie osoby przez skan QR lub wpisanie kodu (→ `REGISTRY_UPDATE`), blokada kodu (→ `REVOKE`).

---

## 14. Ekran diagnostyczny

Dostępny z ustawień (w obu trybach): widoczni sąsiedzi BLE, MTU, rola wg baterii, liczba wiadomości wysłanych/odebranych/przekazanych/odrzuconych z powodem odrzucenia (zły podpis, nieznany kod, limit, duplikat, wygasła). Przydatny do debugowania i efektowny na demo.

---

## 15. Priorytety i plan pracy

**P0 – musi działać na demo (do ok. 04:00):**
- format binarny + podpisy + osobiste kody + baza kodów (odrzucanie nieznanych);
- warstwa BLE (advertising, skanowanie, GATT, MTU) + router (duplikaty, przeskoki, priorytety, store-and-forward, inwentarz przy połączeniu);
- 3 telefony: A → C przez B;
- rejestracja, ekran główny mieszkańca, SOS, szablony jednym dotknięciem;
- tryb Sztab: wysyłka ALERT, ekran „Do reakcji”, liczniki statusów komunikatu;
- pełnoekranowy ALERT z **alarmem dźwiękowym** i odpowiedziami; statusy wracają do telefonu Sztabu;
- odrzucenie fałszywego ALERT (zły podpis) i wiadomości od kodu spoza bazy – widoczne na ekranie diagnostycznym.

**P1 – wzmacnia ocenę (do ok. 08:00):**
- priorytetyzacja słowami kluczowymi; limity transmisji; polityka baterii (przekaźnik / tylko SOS);
- foreground service; dodawanie osób przez QR w trybie Sztab (`REGISTRY_UPDATE`); `REVOKE`;
- lista osób ze stanami; odwołanie/aktualizacja komunikatu; obszar komunikatu; `STATUS_BATCH`;
- czat i kanał „Okolica”; „zgłoś za kogoś”; szablony PL/EN/UK.

**P2 – jeśli starczy czasu:**
- mapa offline w trybie Sztab; LE Coded PHY; tryb krytyczny;
- pomiar zużycia baterii w trybie przekaźnika i „tylko SOS” (wynik do README).

**Od ok. 09:00:** zamrożenie funkcji, testy demo, zrzuty ekranu, README, prezentacja (wysyłka do 11:45).

Pracuj iteracyjnie: po każdym działającym etapie commit z opisem. Najpierw szkielet projektu i README, potem P0 w kolejności z listy.

---

## 16. Scenariusz demo (5 minut) – kryteria akceptacji

Telefony: **A, B, C** (mieszkańcy) + **S** (tryb Sztab). Minimum 3 telefony – wtedy C jest jednocześnie Sztabem. Wszystkie w trybie samolotowym z włączonym Bluetoothem.

1. A i C poza wzajemnym zasięgiem, B pośrodku. Wiadomość A → C dociera przez B; status „dostarczono”.
2. Sztab (S) wysyła w 3 dotknięciach ALARM „Ewakuacja z ul. Lipowej. Schronienie: Szkoła nr 5” – **wszystkie telefony włączają alarm dźwiękowy** i pełny ekran, także wyciszone.
3. Na telefonie A jedno dotknięcie „Potrzebuję pomocy” – na telefonie Sztabu pojawia się w „Do reakcji” (z sygnałem dźwiękowym); liczniki dostarczono/przeczytano rosną na żywo.
4. Wiadomość ze słowem „ranny” trafia na telefon Sztabu przed zwykłymi wiadomościami (priorytet).
5. Telefon B z baterią poniżej progu (lub symulacją progu w ustawieniach) przestaje przekazywać, ale wciąż może wysłać SOS.
6. Próba wysłania fałszywego komunikatu „od służb” oraz wiadomości od kodu spoza bazy – telefony je odrzucają i nie przekazują dalej (widać na ekranie diagnostycznym).

---

## 17. README (wymagane przez organizatorów)

Musi zawierać:
- opis problemu i rozwiązania + hasło „Cell Broadcast ostrzeże ludzi, dopóki działają maszty. My zaczynamy działać, gdy maszty padną.”;
- **architekturę** (diagram z sekcji 2) i zasadę „zero serwerów, zero chmury – wszystko w telefonach”;
- **użyte technologie** (tabela z sekcji 3), w tym uzasadnienie wyboru BLE (niskie zużycie energii, brak zależności od Usług Google Play, łatwiejsza przyszła integracja);
- format wiadomości, warstwę BLE i router mesh;
- osobiste kody i bazę kodów, podpisy, priorytetyzację słowami kluczowymi, limity transmisji;
- politykę baterii (przekaźnik / tylko SOS) i alarm dźwiękowy;
- tryb Mieszkaniec i tryb Sztab;
- zasadę „minimalna liczba kliknięć” – lista kluczowych akcji i liczba dotknięć;
- instrukcję uruchomienia: budowanie APK, generacja klucza sztabu i bazy kodów, przełączenie w tryb Sztab;
- mapowanie funkcji na kryteria oceny;
- **znane ograniczenia i plan rozwoju:** realny zasięg BLE, szyfrowanie wiadomości prywatnych, weryfikacja SMS, **integracja z mObywatelem** („projektujemy z myślą o integracji”), **przekaźniki BLE na latarniach (ok. 500 zł/szt., z akumulatorem/panelem słonecznym)**, iOS.

---

## 18. Zasady pracy dla Ciebie (asystenta)

- Pisz czytelny, stabilny kod bez nadmiarowej abstrakcji – to prototyp na 24 h.
- Nie twórz żadnego serwera, panelu webowego ani aplikacji desktopowej – wszystko jest w aplikacji Android.
- Nie dodawaj zależności spoza sekcji 3 bez uzasadnienia.
- Kod i nazwy w kodzie po angielsku; UI i README po polsku.
- Moduły proto/crypto/registry/mesh/priority pokryj prostymi testami jednostkowymi (kodowanie↔dekodowanie, podpis↔weryfikacja, odrzucanie nieznanych kodów, duplikaty, limity, wykrywanie słów kluczowych).
- BLE bywa kapryśne na różnych modelach telefonów – ekran diagnostyczny (sekcja 14) budujesz razem z warstwą BLE.
- Gdy coś wymaga decyzji zespołu, zatrzymaj się i zapytaj, proponując rozwiązanie domyślne.
- Na start: zaproponuj podział pracy dla zespołu `[UZUPEŁNIJ: liczba osób]`, utwórz szkielet repozytorium i README, a następnie realizuj P0 krok po kroku.
