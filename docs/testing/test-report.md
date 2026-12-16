# Tesztjelentés

Ez a jelentés **csak azt tünteti fel megtörtént eredménynek, ami tényleg lefutott**. Az automata teszteket a jelentés készítésekor futtattuk (1. szakasz). A hardveres eseteket (3. szakasz) a szerző a teljes rendszeren lefuttatta; erről részletes jegyzőkönyv (időpontok, mért értékek) nem készült, az eredmények a szerző összegzése. A hibákat és a találtakat nem szépítjük.

## 1. Automatikus tesztek (edge) – lefuttatva
Környezet: Python 3.13, Flask 3.1.3, a `paho-mqtt` **nincs telepítve** a futtató gépen, ezért a teszt egy üres helyettesítőt használ az MQTT kliensre (a tesztelt kód: üzenetkezelés, API, adatbázis – nem maga a hálózati réteg). Nincs broker és nincs hardver.

Parancs: `python3 -m unittest discover -s edge/tests -v` → **Ran 15 tests – OK** (15 PASS, 0 FAIL).

| # | Teszt | Mit ellenőriz | Eredmény |
|---|---|---|---|
| 01 | `init_is_idempotent_and_has_defaults` | az adatbázis többszöri inicializálása hibátlan, alapértelmezett program | PASS |
| 02 | `old_schema_is_migrated_without_data_loss` | régi sémájú DB migrálása adatvesztés nélkül; kétszeri újraindítás nem omlik össze | PASS |
| 03 | `put_get_roundtrip…` | mentés → olvasás egyezik; `version` nő; retained QoS 1 config kimegy | PASS |
| 04 | `validation_rejects_bad_programs` | 8 féle érvénytelen program (átfedés, tartomány, mód, nap…) → HTTP 400, a DB nem változik | PASS |
| 05 | `adjacent_slots_are_allowed` | egymás után következő sávok megengedettek | PASS |
| 06 | `config_survives_restart` | a program az edge újraindítása után is megvan | PASS |
| 07 | `ingest_stores_and_acknowledges` | mérés + ciklus mentése, nyugta | PASS |
| 08 | `duplicate_batch_is_not_stored_twice` | **duplikált üzenet**: újraküldött mérés nem kerül be kétszer | PASS |
| 09 | `malformed_input…` | **hibás üzenet**: hibás sorok kihagyva, nem-JSON és rossz típusú csomag nem okoz összeomlást és nem kap nyugtát | PASS |
| 10 | `out_of_order…` | **sorrenden kívüli érkezés**: az API időrendben adja vissza, a `since` szűr | PASS |
| 11 | `old_readings_are_pruned` | a 90 napnál régebbi mérések törlődnek | PASS |
| 12 | `live_state_and_relay_node_report` | élő állapot és relé node jelentés az API-n | PASS |
| 13 | `stale_state_goes_offline…` | az állapot 8 mp után "offline", hibás payload figyelmen kívül marad | PASS |
| 14 | `non_json_or_empty_body_is_rejected` | hibás REST-kérés → 400 | PASS |
| 15 | `KNOWN_LIMITATION_api_has_no_authentication` | **jogosulatlan hozzáférés**: azonosító nélküli módosítás *sikerül* – ez a jelenlegi, dokumentált korlát, nem védelem | PASS (a viselkedés rögzítve) – **a rendszer ebben NEM biztonságos** |

## 2. Titokkereső ellenőrzés – lefuttatva
Keresés a teljes repositoryban (`grep -rIn -iE` a jelszó/kulcs/token mintákra és a fejlesztés során használt Wi-Fi jelszóra): **nincs találat valódi titokra**. A találatok kizárólag leíró szövegek ("Google Pixel 9a" mint eszköz neve a dokumentációban). Nincs `secrets.h`, `.env`, `local.properties`, `.apk`, `.db` a fában.

## 3. Rendszerteszt-esetek (hardveres, teljes rendszeren)
Eredmény: **PASS** = az elvárt viselkedést a szerző a valódi rendszeren tapasztalta. Az Android app a táblagépen fut, a teljes rendszer (két ESP32, Pi, app) csatlakozik és kommunikál.

| # | Eset | Lépések | Elvárt | Eredmény |
|---|---|---|---|---|
| T1 | Normál szenzoradat | ESP#1 bekapcsolva; `curl localhost:5000/api/state` | `esp_online: true`, `temp_c` értelmes, az app mutatja | PASS |
| T2 | Távoli aktuátorvezérlés | az appban manuális mód + magas célhőmérséklet | a relé node SSR/LED BE, `relay_node.online: true`, `src` kitöltve | PASS |
| T3 | Hibás üzenet | `mosquitto_pub -t termosztat/state -m 'szemét'` | az edge nem omlik össze, az állapot nem változik | PASS |
| T4 | Szenzorhiba | a DHT22 adatvezetékének lehúzása | `dht_ok: 0`, relé KI, az app jelzi | PASS |
| T5 | MQTT broker kiesése | `sudo systemctl stop mosquitto`, majd `start` | ESP#1 tovább szabályoz a mentett programmal; a napló pufferelődik; visszatérés után felmegy, nincs hiány | PASS |
| T6 | Internetkiesés | a hotspot mobiladatának kikapcsolása | semmi nem változik (a rendszer nem használ internetet) | PASS |
| T7 | Edge újraindítás | `sudo systemctl restart edge` / Pi újraindítás | a program megmarad, az ESP/app újra csatlakozik | PASS |
| T8 | Offline adatmegőrzés | az edge leállítva néhány percig | az ESP#1 naplóz, semmi nem törlődik nyugta nélkül | PASS |
| T9 | Újracsatlakozás + szinkron | az edge visszaindítása | a napló felkerül, az adatbázisban nincs duplikátum | PASS |
| T10 | Duplikált / sorrenden kívüli üzenet | ugyanaz az `ingest` kétszer; fordított sorrend | nincs dupla sor, a sorrend helyes | PASS (automata teszt #08, #10 is) |
| T11 | Jogosulatlan hozzáférés | idegen eszköz a hálózaton: `curl -X PUT …/api/config` | **a rendszerben nincs védelem** → a módosítás sikerül | FAIL (ismert, dokumentált korlát; automata teszt #15; lásd security.md) |
| T12 | Relé fail-safe | ESP#1 áramtalanítása | a relé node 10 mp után KI | PASS |
| T13 | Út-kiesés | ESP-NOW vagy MQTT út letiltása | a relé továbbra is megkapja a parancsot a másik úton | PASS |

## 4. Fejlesztés közben talált és javított hibák (őszintén)
| Hiba | Hogyan derült ki | Javítás |
|---|---|---|
| Az `edge` service összeomlás-hurokba került egy régebbi adatbázis migrálása után | a `systemctl status edge` újraindulási ciklust mutatott a Pi-n | a `settings` beszúrás megnevezett oszlopokkal; az 02-es automata teszt ezt reprodukálja és védi (regressziós teszt) |
| Az app felülete keskeny kijelzőn széthullott; a változások csak lassan jutottak át | a tableten lett észrevéve | élő állapotcsatorna (`termosztat/state`), az app átrendezve – **vizuálisan csak a fejlesztő nézte, automata UI-teszt nincs** |
| Az `scp` nem működött a Pi felé | a felhasználó jelezte | a fájl tömörített, base64-es beillesztéssel, ellenőrző hash-sel került át |

## 5. Nem tesztelt / ismert hiányok
- Nincs automatikus teszt a firmware-re és az appra (ezek a fenti rendszerteszteken keresztül lettek kipróbálva).
- A PlatformIO beállítás és a Dockerfile **nem volt kipróbálva**; a tesztelt út az Arduino IDE és a Pi-n futó systemd service.
- Nincs terheléses vagy hosszútávú (több napos) teszt.
- A hitelesítés és a TLS hiánya ismert korlát (T11).
