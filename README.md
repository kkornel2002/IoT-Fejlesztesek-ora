# Okos termosztát – 2db ESP32 + Raspberry Pi edge + Android app

Helyi hálózaton működő okos termosztát: egy ESP32 méri a szoba hőmérsékletét és a heti program szerint dönt a változásokról, egy másik ESP32 kapcsolgatja a fűtést (Szilárdtest Relén keresztül amit egy LED demóz), a Raspberry Pi, mint Edge tárolja a programot és a méréseket, egy Android app pedig mutatja az élő állapotot és szerkeszti a programot. A rendszer internethozzáférés nélkül is működik, és ha az edge kiesik, a termosztát a helyben mentett programmal tovább szabályoz. A kezdeti elindulásokhoz szükséges csak az internet az NTP szerver miatt, RTC hiányában.

> IoT Fejlesztések óra féléves projekt – Nyíregyházi Egyetem, Matematika és Informatika Intézet, 2026.

## Probléma, felhasználók, fő funkció
- **Probléma:** a fűtés kézi vezérlése nem hatékony; a hagyományos termosztát programja nehezen szerkeszthető és nincs visszajelzés és naplózás.
- **Felhasználók:** a lakás lakói, vagy aki az intézmény fűtését felügyeli.
- **Fő funkció:** hőmérsékletmérés → heti program + hiszterézis szerinti fűtésvezérlés → élő adatmegjelenítés és naplózás és programszerkesztés az appból, hálózatkimaradás-tűrő módon.

## Szerző
| Név | Neptun-kód | GitHub-felhasználónév | Felelősség |
|---|---|---|---|
| Kovács Kornél | EMO9L8 | [kkornel2002](https://github.com/kkornel2002) | egyéni projekt: hardver, firmware, edge, Android app, dokumentáció |

## Funkcionális követelmények
| # | Követelmény | Állapot |
|---|---|---|
| F1 | A hőmérséklet és páratartalom mérése, 2 mp-enként | megvalósítva |
| F2 | Heti program (napok × idősávok × célhőmérséklet), többnapos sávok, hiszterézis | megvalósítva |
| F3 | Auto / manuális mód, a manuális célhőmérséklet beállítható | megvalósítva |
| F4 | Fűtés (relé) vezérlése távoli ESP-n, két kommunikációs úton (ESP-NOW + MQTT) | megvalósítva |
| F5 | Élő állapot az appban (2 mp-es frissítés), visszajelzés az ESP átvételéről | megvalósítva |
| F6 | Mérés- és fűtésciklus-napló tárolása, grafikon | megvalósítva |
| F7 | Hálózat/edge kiesése esetén a szabályzás és a naplózás folytatódik, helyreálláskor szinkron | megvalósítva |
| F8 | Fail-safe: szenzorhiba vagy parancs-kiesés esetén a fűtés KI | megvalósítva |
| F9 | Az edge automatikus megtalálása az appból (UDP) | megvalósítva |
| F10 | Hitelesítés / titkosítás | **nincs** (ismert korlát, fejlesztésre szorul) |

## Architektúra
![Architektúra](docs/images/architecture.png)

- **Adatút (szenzor → dashboard):** DHT22 → ESP32 #1 → MQTT (`termosztat/state` élő, `termosztat/ingest` napló nyugtával) → Mosquitto → `edge.py` → SQLite → REST (`/api/state`, `/api/readings`) → Android app.
- **Parancsút (UI → aktuátor):** Android app → `PUT /api/config` → `edge.py` (validáció, SQLite) → MQTT `termosztat/config` (retained) → ESP32 #1 (programot ment, dönt) → **ESP-NOW és MQTT `termosztat/cmd`** → ESP32 #2 → SSR.
- **Edge szerepe:** a program igazságforrása, napló, MQTT/NTP/REST/felderítés. **Felhő:** nincs használatban (tudatos döntés, lásd `docs/architecture`).

Részletek, szekvencia- és offline-diagramok, MQTT téma-hierarchia: [`docs/architecture/architecture.md`](docs/architecture/architecture.md). Üzenetformátumok: [`docs/interfaces/interfaces.md`](docs/interfaces/interfaces.md).

## Felhasznált technológiák
ESP32 (Arduino-ESP32 3.x, C++), ESP-NOW, MQTT (Mosquitto, PubSubClient), LittleFS, ArduinoJson 7, DHT sensor library · Python 3 (Flask, paho-mqtt, SQLite) · chrony (NTP) · Android (Kotlin, Jetpack Compose, Material3, OkHttp, WorkManager) · Mermaid (diagramok).

## Repository felépítése
```
README.md  LICENSE  CHANGELOG.md  .gitignore  .env.example
firmware/      ESP32 vázlatok (src/thermostat_node, src/relay_node), include/secrets.example.h, platformio.ini, README
edge/          src/edge.py, requirements.txt, Dockerfile (kipróbálatlan), scripts/pi_setup.sh, tests/, README
database/      schema.sql, migrations/, sample-data/
android-app/   az Android Studio projekt (Kotlin/Compose)
docs/          architecture/, images/, interfaces/, hardware/, testing/, security/, user-guide.md
demo/          demo-script.md, screenshots/
```
(`node-red/`, `docker/`, `cloud/` nincs, mert nem használtunk ilyet.)

## Telepítés és indítás (nulláról)

### Szükséges
2 db ESP32, DHT22, SSR vagy LED, Raspberry Pi 3B (Raspberry Pi OS), Android táblagép, 2,4 GHz-es Wi-Fi hotspot (nálunk egy telefon). Alkatrészlista és bekötés: [`docs/hardware/hardware.md`](docs/hardware/hardware.md).

### 1. Edge (Raspberry Pi)
```bash
git clone https://github.com/kkornel2002/IoT-Fejlesztesek-ora.git && cd IoT-Fejlesztesek-ora/edge/scripts
sudo env WIFI_SSID='<hotspot neve>' WIFI_PASS='<hotspot jelszava>' bash pi_setup.sh
curl localhost:5000/api/state        # ellenőrzés
```
Az adatbázist az edge induláskor létrehozza (`database/schema.sql` ugyanezt írja le). Részletek: [`edge/README.md`](edge/README.md).

### 2. Firmware (ESP32-k)
Másold a `firmware/include/secrets.example.h`-t `secrets.h` néven mindkét vázlat mappájába, írd be a hotspot adatait, majd Arduino IDE-ben töltsd fel a `thermostat_node` és `relay_node` vázlatot. Könyvtárak, beállítások: [`firmware/README.md`](firmware/README.md).

### 3. Android app
Android Studióban nyisd meg az `android-app/` mappát, és építsd meg (Build → Build APK), vagy töltsd le a kész `termosztat-debug.apk`-t a GitHub Release-ből. Használat: [`docs/user-guide.md`](docs/user-guide.md).

## Gyors kipróbálás hardver nélkül (5 perc, csak Python)
```bash
python3 -m venv .venv && . .venv/bin/activate
pip install -r edge/requirements.txt
python3 -m unittest discover -s edge/tests -v          # 15 automata teszt
EDGE_DB_FILE=/tmp/edge.db python3 edge/src/edge.py &   # (MQTT broker nélkül is elindul)
curl localhost:5000/api/config
curl -X PUT localhost:5000/api/config -H 'Content-Type: application/json' \
     -d '{"hysteresis_c":0.5,"default_setpoint_c":18,"slots":[],"mode":"manual","manual_setpoint_c":22}'
curl localhost:5000/api/state
```
Mintaadat betöltése: `python3 -c "import sqlite3;c=sqlite3.connect('/tmp/edge.db');c.executescript(open('database/sample-data/sample.sql').read())"`.

## Tesztek és biztonság
- Tesztjelentés (mi futott, mi nem, mi bukott): [`docs/testing/test-report.md`](docs/testing/test-report.md)
- Biztonság (támadási felület, titokkezelés, javítások, fennmaradó kockázat): [`docs/security/security.md`](docs/security/security.md)
- Demó: [`demo/demo-script.md`](demo/demo-script.md)

## Ismert korlátok
- **Nincs hitelesítés és TLS**: a névtelen MQTT és a nyílt REST API bárki számára elérhető a hálózaton → csak zárt, megbízható hálózaton használható.
- ESP-NOW titkosítatlan.
- Hardveres túlmelegedés-védelem nincs; hálózati feszültség kapcsolása csak megfelelő szakértelemmel.
- A PlatformIO-konfiguráció és a Dockerfile kipróbálatlan.
- Távoli (internetes) elérés nincs.

## Push előtti ellenőrzés (titkok)
```bash
git ls-files | xargs grep -InE "(passw|secret|token|api[_-]?key)" | head
git ls-files | grep -E "secrets\.h$|\.env$|local\.properties|\.apk$|\.db$"    # nem lehet találat
```

## Licenc
MIT – lásd [`LICENSE`](LICENSE).

## Demó videó
[Demó a YouTube-on](https://youtu.be/1AlCFSNYljE)
