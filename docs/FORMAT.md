# Format wiadomości KryKom (wersja 1)

Wszystkie liczby **big-endian**. Implementacja: `android/app/src/main/java/pl/krykom/proto/`.

## Nagłówek (57 B)

| Offset | Pole | Rozmiar | Uwagi |
|---|---|---|---|
| 0 | version | 1 | = 1 |
| 1 | type | 1 | tabela niżej |
| 2 | priority | 1 | 0 SOS, 1 ALERT/sterujące, 2 pilne, 3 status, 4 zwykła |
| 3 | hops | 1 | ile razy przekazana; **poza podpisem**, +1 przy każdym przekazaniu |
| 4 | maxHops | 1 | 8 (ALERT 15) |
| 5 | msgId | 16 | losowe |
| 21 | senderCode | 8 | SHA-256(klucz publiczny)[0..8] |
| 29 | recipientCode | 8 | 0 = wszyscy; kod sztabu = wszystkie telefony Sztabu |
| 37 | createdAt | 4 | sekundy epoch |
| 41 | expiresAt | 4 | po tym czasie usuwana i nieprzekazywana |
| 45 | areaLat | 4 | stopnie × 1e6; 0 = brak |
| 49 | areaLon | 4 | stopnie × 1e6 |
| 53 | areaRadiusM | 2 | ALERT: promień obszaru (0 = wszyscy); inne typy: 0, a lat/lon = pozycja nadawcy |
| 55 | payloadLen | 2 | ≤ 118 |
| 57 | payload | n | |
| 57+n | sigLen | 1 | 64 |
| 58+n | signature | 64 | ECDSA P-256 / SHA-256, format r‖s |

**Podpis** obejmuje bajty `[0..3) + [4..57+n)`, czyli wszystko poza `hops` i sekcją podpisu.
Klucze publiczne przesyłane są jako surowe X‖Y (64 B).

## Payloady

| type | Nazwa | Payload | Podpis |
|---|---|---|---|
| 0 | HELLO | klucz publiczny (64) + imię UTF-8 (≤ 40) | własny (samouwierzytelniający: kod = skrót klucza) |
| 1 | TEXT | UTF-8 (≤ 118 B) | nadawcy |
| 2 | SOS | kod szablonu (1) + notatka UTF-8 | nadawcy |
| 3 | ALERT | poziom (1: 0 INFO/1 WARNING/2 ALARM) + szablon (1) + seria (4) + wersja (1) + tekst UTF-8 | **sztabu** |
| 4 | ALERT_CANCEL | msgId odwoływanego komunikatu (16) | **sztabu** |
| 5 | STATUS | refMsgId (16) + stan (1: 1 DELIVERED/2 READ/3 RESPONDED/4 HELP_COMING – tylko od Sztabu do autora SOS, adres = notatka) + kod odpowiedzi (1) + adres/piętro UTF-8 | nadawcy |
| 6 | STATUS_BATCH | zarezerwowany | – |
| 7 | REGISTRY_UPDATE | kod (8) + zaufanie (1) + czy klucz (1) + [klucz (64)] + imię UTF-8 (≤ 40) | **sztabu** |
| 8 | REVOKE | kod (8) | **sztabu** |
| 9 | OFFER | zasoby (1, flagi: 1 woda, 2 jedzenie, 4 prąd, 8 leki, 16 nocleg, 32 transport) + opis UTF-8; pozycja nadawcy w lat/lon nagłówka; ważność wybiera autor (2 h – 3 dni) | nadawcy |
| 10 | OFFER_CANCEL | id ogłoszenia (16); działa tylko dla ogłoszeń tego samego nadawcy | nadawcy |

Aktualizacja komunikatu = nowy `ALERT` z tą samą **serią** i wersją +1; starsze wersje są oznaczane jako nieaktualne.

## Kody szablonów

`00` SOS · `01` Jestem bezpieczny · `02` Potrzebuję pomocy · `03` Nie mogę się ewakuować · `04` Potrzebuję leków · `05` Mam wodę/prąd do podzielenia się · `10` Ewakuacja · `11` Punkt wody · `12` Punkt ładowania · `13` Zagrożenie na drodze.
Na sieci jest tylko liczba, a etykieta wyświetla się w języku odbiorcy (PL/EN/UK).

## Ramki łącza BLE (jedna ramka = jeden zapis GATT / notyfikacja)

| Bajt 0 | Ramka | Dane |
|---|---|---|
| 0 | META | skrót kodu (4) |
| 1 | INV | msgId × N (16 B każdy), w kolejności priorytetu |
| 2 | WANT | msgId × N, których brakuje |
| 3 | MSG | jedna wiadomość (≤ 240 B) |

Usługa GATT `6b7a1c00-4b52-594b-4f4d-000000000001`: RX `…1c01…` (write), TX `…1c02…` (notify).
Scan response: dane serwisowe = skrót kodu (4) + skrót inwentarza (4, XOR pierwszych 4 B msgId). Różny skrót oznacza, że trzeba się zsynchronizować.
