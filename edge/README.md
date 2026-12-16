# Edge – Raspberry Pi 3B (Flask + MQTT + SQLite)

Az edge a rendszer "agya a helyi hálózaton": ez tárolja a termosztát programját, ez gyűjti a méréseket, és ez szolgálja ki az Android appot. Internet nélkül is működik.

## Mit csinál
| Feladat | Hogyan |
|---|---|
| Program (heti sávok, hiszterézis, mód) tárolása | SQLite (`settings`, `schedule_slots`), REST: `GET/PUT /api/config`; minden mentés növeli a `version` számot |
| Program szétküldése az ESP #1-nek | MQTT `termosztat/config` (retained, QoS 1): az ESP újraindulás után is azonnal megkapja |
| Mérések és fűtési ciklusok fogadása | MQTT `termosztat/ingest`; mentés után `termosztat/ack` nyugta; a duplikátumot a PRIMARY KEY szűri |
| Élő állapot (hőmérséklet, relé, online/offline) | MQTT `termosztat/state` és `termosztat/relay` → memória → `GET /api/state` |
| Előzmények az appnak | `GET /api/readings?since=<ts>`, `GET /api/cycles?since=<ts>` |
| Felderíthetőség | UDP 5005: az "EDGEPI?" kérdésre "EDGEPI" a válasz (a kérdező a válasz forráscíméből tudja a Pi IP-jét) |
| Adatmegőrzés | 90 napnál régebbi mérések törlése (`RETENTION_DAYS`) |

Az API-hoz és az MQTT-hez tartozó pontos üzenetformátumok: [`docs/interfaces/interfaces.md`](../docs/interfaces/interfaces.md).

## Telepítés a Raspberry Pi-re (egy script)
Raspberry Pi OS (Lite is jó), SSH-val bejelentkezve, a repository klónozva:
```bash
git clone https://github.com/kkornel2002/IoT-Fejlesztesek-ora.git && cd IoT-Fejlesztesek-ora/edge/scripts
sudo env WIFI_SSID='<hotspot neve>' WIFI_PASS='<hotspot jelszava>' bash pi_setup.sh
```
A script: csatlakoztatja a Pi-t a hotspothoz (NetworkManager), telepíti a Mosquitto brokert és a chrony NTP-szervert, a Flask és paho-mqtt csomagokat (apt), létrehozza az `edge` systemd service-t (indulás bootkor, újraindítás hiba esetén).

Ellenőrzés:
```bash
systemctl status edge --no-pager
curl localhost:5000/api/config
curl localhost:5000/api/state
```

## Futtatás kézzel (fejlesztéshez, hardver nélkül is)
```bash
cd edge
python3 -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt
# kell egy MQTT broker is: pl. sudo apt install mosquitto  (ha nincs broker, az API akkor is elindul, csak az MQTT-s funkciók nem működnek)
python3 src/edge.py
```
Beállítások környezeti változókkal (lásd `../.env.example`): `MQTT_HOST`, `MQTT_PORT`, `EDGE_PORT`, `DISCOVERY_PORT`, `EDGE_DB_FILE`, `RETENTION_DAYS`.

## Tesztek
```bash
python3 -m unittest discover -s edge/tests -v      # a repository gyökeréből; nem kell hozzá broker vagy hardver
```
15 automatikus teszt (adatbázis-migráció, program-validáció, ingest + nyugta, duplikátum, hibás üzenet és kérés, sorrenden kívüli érkezés, élő állapot lejárata, a hitelesítés hiányának rögzítése). Eredmények: [`docs/testing/test-report.md`](../docs/testing/test-report.md).

## Docker
A `Dockerfile` **nem lett kipróbálva** (a rendszer a Pi-n systemd service-ként fut). Részletek a fájl elején.
