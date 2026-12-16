# Változásnapló

## v1.0.0 – 2026-12
Első kiadás.
- ESP32 termosztát node: DHT22, heti program + hiszterézis, manuális mód, NTP-idő, LittleFS napló nyugtás feltöltéssel, élő állapot.
- ESP32 relé node: ESP-NOW **és** MQTT parancsfogadás párhuzamosan, `seq` alapú duplikátumszűrés, 10 mp fail-safe, állapotjelentés.
- Edge (Raspberry Pi): Flask REST API, SQLite, MQTT feldolgozás, élő állapot, UDP-felderítés, 90 napos adatmegőrzés, 15 automata teszt.
- Android app: vezérlőpult (élő mérőóra, grafikon, ciklusok), többnapos heti program, automatikus mentés, edge-felderítés UDP-vel.
- Dokumentáció: architektúra, interfészek, hardver, biztonság, tesztjelentés, felhasználói útmutató, demó.

Ismert korlátok: nincs hitelesítés és TLS (zárt hálózatra tervezve), a firmware és az app nem tartalmaz automata tesztet, PlatformIO és Docker nincs kipróbálva. Részletek: `docs/security/security.md`, `docs/testing/test-report.md`.
