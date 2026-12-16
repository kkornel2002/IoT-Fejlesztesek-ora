# Biztonság

Ez a rendszer **otthoni, zárt helyi hálózatra** készült (a Pixel hotspotja), nem az internetre. Az alábbiakban őszintén szerepel, mi védett, mi nem.

## Támadási felület
| Felület | Port / protokoll | Ki éri el | Védelem jelenleg |
|---|---|---|---|
| MQTT broker | TCP 1883 | a hotspotra csatlakozó bárki | **nincs** (névtelen, titkosítatlan) |
| REST API | TCP 5000 (HTTP) | a hotspotra csatlakozó bárki | **nincs hitelesítés**, nincs TLS; szerveroldali bemenet-ellenőrzés van |
| UDP felderítés | UDP 5005 | helyi hálózat | csak a "EDGEPI" választ adja, adatot nem |
| NTP | UDP 123 | helyi hálózat | csak idő |
| SSH a Pi-n | TCP 22 | helyi hálózat | felhasználónév + jelszó (a Pi OS alapértelmezése); kulcsos belépés/tiltott jelszó nincs beállítva |
| ESP-NOW | 2,4 GHz, közvetlen | rádió hatótávolsága | **titkosítás nincs**; `magic` + hossz + `seq` ellenőrzés van (ez nem hitelesítés) |
| Wi-Fi hotspot | WPA2/WPA3 | – | a hotspot jelszava védi; a jelszó erőssége a használó felelőssége |
| Android app | HTTP az edge felé | – | az APK debug build, nem szerepel benne titok |

## Hitelesítés és jogosultság
Nincs felhasználókezelés: aki a hálózaton van, az olvashatja és módosíthatja a programot, és publikálhat az MQTT-témákra. Ezt a helyi, zárt hálózat és a hotspot jelszava korlátozza. **Ez a legnagyobb ismert kockázat** (lásd lent).

## Titokkezelés
- A repository **nem tartalmaz** Wi-Fi jelszót, MQTT jelszót, tokent vagy kulcsot.
- ESP-k: a Wi-Fi adatok a `secrets.h`-ban vannak (gitignore-olt); a repóban csak a `firmware/include/secrets.example.h` minta van.
- Pi: a `pi_setup.sh` a hotspot adatait környezeti változóból kapja; az edge konfigurációja `.env`/`/etc/termosztat/edge.env` fájlból jöhet (gitignore-olt), minta: `.env.example`.
- Android: `local.properties` gitignore-olt; az APK nem része a repónak (Release-melléklet).
- **Ha valaha valódi jelszó kerülne a git-történetbe, a fájl törlése nem elég**: a jelszót meg kell változtatni (a hotspot jelszavát és a Pi jelszavát), mert a régi commit megmarad.
- Ellenőrzés: `docs/testing/test-report.md` – titokkereső futtatás eredménye.

## TLS
A rendszer **nem használ TLS-t** (MQTT 1883, HTTP 5000). Indoklás: a forgalom egy otthoni, zárt hotspot hálózaton marad; a TLS bevezetése a mikrokontrolleres oldalon tanúsítványkezelést és jelentős RAM-/idő-ráfordítást igényelne, ami a projekt keretében nem fért bele. Ha a rendszer a helyi hálózaton kívülre kerülne, a TLS kötelező lenne.

## Ténylegesen végrehajtott biztonsági javítások (legalább kettő)
1. **Titkok kiemelése a kódból:** a Wi-Fi jelszó eredetileg az `.ino` forrásban és a Pi-telepítő scriptben volt; ez kikerült `secrets.h`-ba / környezeti változóba, a `.gitignore` kizárja őket, és a repóban mintafájlok vannak (ellenőrizve titokkereséssel).
2. **Szerveroldali bemenet-validáció:** az edge `PUT /api/config` minden mezőt ellenőriz (tartományok, átfedő/hibás sávok, mód, napok); érvénytelen program nem kerülhet be az adatbázisba és az ESP-hez. A hibás MQTT-üzenetek (nem JSON, rossz típus) nem okoznak összeomlást és nem kapnak nyugtát. Automata tesztek: `edge/tests/test_edge.py` (`test_04`, `test_09`, `test_13`).
3. **Fail-safe működés és csomagvédelem:** a relé node 10 mp friss parancs nélkül KI; indításkor KI; az ESP-NOW csomagnál `magic`- és hossz-ellenőrzés, mindkét úton (ESP-NOW, MQTT) `seq`-alapú duplikátum-/régi csomag szűrés; a termosztát node hibás/érvénytelen hőmérsékletnél nem fűt, és újraindítás után addig nem fűt, amíg az edge-et el nem érte.
4. **Nyugtás adatátvitel:** a napló csak az edge nyugtája után törlődik az ESP-n, a duplikátumot a PRIMARY KEY szűri → nincs adatvesztés és nincs dupla rögzítés.

## Fennmaradó kockázatok
| Kockázat | Hatás | Javasolt következő lépés |
|---|---|---|
| Névtelen MQTT: bárki a hálózaton hamis `cmd`/`config`/`state` üzenetet küldhet | a fűtés jogosulatlan be/ki kapcsolása; hamis adatok | Mosquitto `password_file` + ACL; az ESP-k és az edge felhasználót kapnak (a jelszó a `secrets.h`-ban / `.env`-ben); (az edge.py és a firmware ehhez még módosítandó) |
| Hitelesítés nélküli REST API | a program módosítható/olvasható a hálózatról | egyszerű API-kulcs vagy Basic auth az edge-en, kulcs az app beállításaiban |
| ESP-NOW titkosítatlan | lehallgatható/hamisítható csomag a rádiós hatókörben | ESP-NOW PMK/LMK titkosítás |
| Nincs TLS | a forgalom a hálózaton olvasható | TLS a brokeren és az API előtt (reverse proxy) |
| SSH jelszóval | brute force a helyi hálózaton | kulcsos belépés, jelszavas belépés tiltása |
| Nincs hardveres túlmelegedés-védelem | szoftverhiba esetén a fűtés bennmaradhat | hőkapcsoló/termosztát a fűtőkörben |
| Az APK debug build | nem éles aláírású | release aláírás saját kulccsal (a kulcs nem kerül a repóba) |
