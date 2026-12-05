# Podział pracy (3 osoby)

| Osoba | Obszar | Pliki | Na demo odpowiada za |
|---|---|---|---|
| **1. Sieć** | BLE + router mesh + diagnostyka | `ble/`, `mesh/`, `service/MeshEngine.kt`, `ui/diagnostics/` | testy A → B → C na prawdziwych telefonach, strojenie MTU/połączeń, kroki 1, 5, 6 scenariusza |
| **2. Sztab i bezpieczeństwo** | crypto, baza kodów, tryb Sztab, alarm | `crypto/`, `registry/`, `alarm/`, `ui/staff/`, `tools/` | klucz sztabu, rejestracja QR, ALERT i liczniki, kroki 2 i 3 |
| **3. Mieszkaniec, UX i prezentacja** | ekrany mieszkańca, priorytety, README, slajdy | `ui/resident/`, `priority/`, `README.md`, `docs/` | minimalna liczba kliknięć, zrzuty ekranu, prezentacja (wysyłka do 11:45), krok 4 |

## Kamienie milowe

| Godzina | Cel |
|---|---|
| start → 04:00 | P0 na 3 telefonach: A → C przez B, ALARM z dźwiękiem, statusy u Sztabu, odrzucanie fałszywek |
| 04:00 → 08:00 | P1: strojenie BLE na różnych modelach, limity i bateria na żywo, szlif UX |
| 08:00 → 09:00 | P2 tylko jeśli P0/P1 stabilne (np. LE Coded PHY, pomiar baterii) |
| od 09:00 | zamrożenie funkcji, próby demo, zrzuty ekranu, README, prezentacja |

## Lista kontrolna przed demo

- [ ] Wszystkie telefony: tryb samolotowy + Bluetooth włączony, lokalizacja włączona (dla współrzędnych w SOS).
- [ ] Ustawienia → „Zezwól na alarm pełnoekranowy” i „Dostęp do Nie przeszkadzać” na każdym telefonie.
- [ ] S w trybie Sztab, A/B/C zeskanowani w zakładce Osoby; w diagnostyce każdy widzi sąsiadów.
- [ ] Głośność alarmu sprawdzona (aplikacja podbija ją na czas alarmu).
- [ ] Powerbank do telefonu Sztabu.
