# Kommunikációs interfészek

Minden idő unix másodperc (UTC). Hőmérséklet °C, páratartalom %. Minden MQTT payload UTF-8 JSON.

## MQTT (broker: Mosquitto a Pi-n, port 1883)

| Téma | Irány | Retained | QoS (publikáló oldal) | Gyakoriság |
|---|---|---|---|---|
| `termosztat/config` | edge → ESP#1 | **igen** | 1 | minden programmentéskor |
| `termosztat/ingest` | ESP#1 → edge | nem | 0 (PubSubClient korlát); a megbízhatóságot az alkalmazásszintű nyugta adja | percenként, vagy ha van 40 mérés |
| `termosztat/ack` | edge → ESP#1 | nem | 1 | minden feldolgozott ingest után |
| `termosztat/state` | ESP#1 → edge | nem | 0 | 2 mp-enként + programváltás után azonnal |
| `termosztat/cmd` | ESP#1 → ESP#2 | nem | 0 | minden új parancsnál (a szabályzási ciklussal, kb. 1 mp-enként) |
| `termosztat/relay` | ESP#2 → edge | nem | 0 | 2 mp-enként és relé-váltáskor |

Feliratkozások: ESP#1 → `config` (retained, azonnali kézbesítés), `ack`; ESP#2 → `cmd`; edge → `ingest` (QoS 1), `state`, `relay`.

### `termosztat/config` (edge → ESP#1)
```json
{"version": 7, "hysteresis_c": 0.5, "default_setpoint_c": 17.0, "mode": "auto", "manual_setpoint_c": 20.0,
 "slots": [{"weekday": 0, "start_min": 360, "end_min": 480, "setpoint_c": 21.0}]}
```
`weekday`: 0 = hétfő … 6 = vasárnap; `start_min`/`end_min`: 0…1440, `start < end`; sávok nem fedhetik át egymást. Határok: célhőmérséklet 5–30 °C, hiszterézis 0,2–2,0 °C, max. 100 sáv. `mode`: `auto` | `manual`.

### `termosztat/ingest` (ESP#1 → edge)
```json
{"id": 12, "readings": [{"ts": 1767225600, "temp_c": 20.5, "hum_pct": 44, "relay": 1, "setpoint_c": 21.0}],
 "cycles":   [{"start_ts": 1767225000, "end_ts": 1767225840, "start_temp_c": 19.8, "end_temp_c": 21.1, "setpoint_c": 21.0}]}
```
Legfeljebb 40 mérés és 10 ciklus csomagonként. Az `id` a nyugtához tartozik.

### `termosztat/ack` (edge → ESP#1)
```json
{"id": 12, "readings": 40, "cycles": 3}
```
`readings`/`cycles`: ennyi sor került **újonnan** az adatbázisba (a már meglévő – duplikált – sorok nem számítanak). Az ESP a nyugta után törli a küldött sorokat. Hibás/feldolgozhatatlan csomagra nincs nyugta → az ESP újraküldi.

### `termosztat/state` (ESP#1 → edge)
```json
{"ts": 1767225600, "temp_c": 20.5, "hum_pct": 44, "setpoint_c": 21.0, "hyst_c": 0.5, "relay": 1,
 "mode": "auto", "dht_ok": 1, "armed": 1, "prog": 7, "up": 86400}
```
Hibajelzés: `dht_ok = 0` (a `temp_c`/`hum_pct` ilyenkor hiányzik), `armed = 0` (még nem érte el az edge-et), `prog` = a node által használt programverzió (az app ebből látja, hogy "az ESP átvette").

### `termosztat/cmd` (ESP#1 → ESP#2)
```json
{"seq": 4711, "relay": 1, "t10": 205, "sp10": 210, "flags": 31}
```
`t10`/`sp10`: hőmérséklet/cél ×10; `flags` bitek: 1 DHT ok, 2 edge megtalálva, 4 MQTT ok, 8 Wi-Fi ok, 16 armed. A `seq` megegyezik az ESP-NOW csomagéval (duplikátum- és sorrendvédelem).

### `termosztat/relay` (ESP#2 → edge)
```json
{"on": 1, "fresh": 1, "src": "espnow", "now_ok": 1, "mqtt_ok": 1, "ch": 6, "up": 3600}
```
`src`: melyik úton jött az utolsó elfogadott parancs (`espnow` | `mqtt` | `-`); `fresh`: van-e 10 mp-nél frissebb parancs; `now_ok`/`mqtt_ok`: melyik út él.

## ESP-NOW (ESP#1 → ESP#2, közvetlen, WiFi-rádión)
Csomag (packed, 14 bájt): `magic 0x7E5A0003 (u32)`, `relay (u8)`, `seq (u32)`, `temp10 (i16)`, `sp10 (i16)`, `flags (u8)`. A vevő eldobja a rossz `magic`/hosszú csomagot és a már látott/régebbi `seq`-et. Nincs titkosítva.

## REST API (edge, port 5000, HTTP, nincs hitelesítés)

| Végpont | Leírás |
|---|---|
| `GET /api/config` | a teljes program (lásd `config` payload) |
| `PUT /api/config` | új program; 400 + `{"error": "..."}` ha érvénytelen; siker esetén a válasz a mentett program (nagyobb `version`-nel), és kimegy a retained MQTT config |
| `GET /api/readings?since=<ts>` | `{"readings": [...]}` növekvő időrendben, `ts > since` |
| `GET /api/cycles?since=<ts>` | `{"cycles": [...]}` |
| `GET /api/state` | `{"state": {...}, "age_s": n, "esp_online": bool, "edge_version": n, "relay_node": {"state": {...}, "age_s": n, "online": bool}}`; online = az utolsó üzenet ≤ 8 mp-es |

Példa: `curl -X PUT http://<pi>:5000/api/config -H 'Content-Type: application/json' -d '{"hysteresis_c":0.5,"default_setpoint_c":18,"slots":[],"mode":"auto","manual_setpoint_c":20}'`

## UDP felderítés (edge, port 5005)
A kérdező UDP broadcastban "EDGEPI?" szöveget küld (ESP-k, Android app); az edge "EDGEPI" szöveggel válaszol, a kérdező a válasz forráscíméből tudja meg a Pi IP-jét. (Az Android app emellett az alhálózatot is végigpróbálja unicasttal, mert egyes hotspotok a broadcastot eldobják.)

## NTP (Pi, UDP 123)
A chrony a Pi-n szolgálja ki az ESP#1-et (internet nélkül is, `local stratum 10`). Az ESP#1 NTP nélkül nem naplóz és nem alkalmaz időalapú programsávot, amíg érvényes időt nem kap.
