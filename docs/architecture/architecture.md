# Architektúra

A diagramok forrása Mermaid (`*.mmd`, ugyanebben a mappában; GitHubon közvetlenül megjelenik, VS Code-ban Mermaid-bővítménnyel, vagy `mmdc -i fájl.mmd -o fájl.png`), a kész PNG-k a [`../images/`](../images/) mappában vannak.

## Blokkdiagram
![Architektúra](../images/architecture.png)

Szerepek:

| Réteg | Eszköz | Szerep |
|---|---|---|
| Terep | ESP32 #1 + DHT22 | mérés, szabályozási döntés (heti program + hiszterézis), napló |
| Terep | ESP32 #2 + SSR | a fűtés kapcsolása a kapott parancs szerint; fail-safe: 10 mp parancs nélkül KI |
| Edge (helyi hálózat) | Raspberry Pi 3B | MQTT broker (Mosquitto), NTP (chrony), REST API + SQLite (`edge.py`), UDP-felderítés |
| Kliens | Android app | program szerkesztése, élő állapot, előzmények; a Pi-t UDP-vel megtalálja |
| Hálózat | Google Pixel 9a hotspot | a router; DHCP-t is ez ad |
| Felhő | – | **nincs**. A rendszer teljesen helyi, internet nélkül is működik. |

## Adatút: szenzor → dashboard
![Adatút](../images/data-path.png)

Kétféle adat megy ugyanazon az úton:
- **Élő állapot** (`termosztat/state`, 2 mp-enként, nem tárolt): az app ezt kérdezi le az edge-től (`/api/state`), amíg előtérben van – ettől "azonnali" a kijelző.
- **Napló** (`termosztat/ingest`): percenként 1 mérés + a fűtési ciklusok. Az ESP LittleFS-ben puffereli, és **csak az edge nyugtája (`termosztat/ack`) után törli**, így az edge kiesésekor nem vész el adat. Az app a grafikonhoz ezt kéri le (`/api/readings?since=`).

## Parancsút: UI → aktuátor
![Parancsút](../images/command-path.png)

Az app **nem a relét** vezérli, hanem a *programot* (heti sávok, hiszterézis, manuális mód/hőmérséklet). A relé BE/KI döntését mindig az ESP #1 hozza meg a saját, helyben mentett programja alapján – ezért az edge kiesése nem állítja le a fűtésszabályzást. A relé parancsot az ESP #1 két úton küldi a relé nodenak egyszerre (ESP-NOW és MQTT, azonos `seq`-kel); a relé node a frissebbet fogadja el.

## Edge és felhő szerepe
- **Edge (Pi):** a program egyetlen igazságforrása (SQLite, `version` számmal), a naplók hosszú távú tárolása (90 nap), a hálózati szolgáltatások (MQTT, NTP, felderítés), az app kiszolgálása.
- **Felhő:** nincs használatban. Ez tudatos döntés: a termosztát otthoni, helyi hálózaton működik; így nincs külső függőség és nincs külső támadási felület. A korlát: távoli (internetes) elérés nincs.

## MQTT téma-hierarchia
```
termosztat/
├── config   edge  → ESP#1   a teljes program (retained, QoS 1)
├── ingest   ESP#1 → edge    mérések + ciklusok kötege
├── ack      edge  → ESP#1   nyugta az ingest csomagra
├── state    ESP#1 → edge    élő állapot (2 mp-enként)
├── cmd      ESP#1 → ESP#2   relé parancs WiFi úton (az ESP-NOW párja)
└── relay    ESP#2 → edge    a relé node állapotjelentése
```
Üzenetformátumok, QoS, retained használat: [`../interfaces/interfaces.md`](../interfaces/interfaces.md).

## Online / offline / helyreállás
![Offline és helyreállás](../images/offline-recovery.png)

| Helyzet | Mi történik |
|---|---|
| Edge/broker/Wi-Fi kiesik | ESP #1 a LittleFS-ben mentett programmal tovább szabályoz; a relé node az ESP-NOW parancsot továbbra is megkapja (ha a két ESP elér egymást); a napló puffereződik. Az app nem éri el az edge-et (jelzi). |
| Visszatér a kapcsolat | ESP #1 újracsatlakozik, a retained `config` azonnal megjön, a napló 40+10 soros csomagokban felmegy; minden csomag nyugtára töröl. |
| ESP-NOW nem ér el (túl nagy távolság) | A parancs MQTT-n (`termosztat/cmd`) is megy – ehhez mindkét ESP-nek el kell érnie a hotspotot/brokert. |
| Mindkét út kiesik | A relé node 10 mp után KI-re kapcsol. |
| DHT22 hiba | A relé KI, az állapot `dht_ok = 0` – az app jelzi. |
| Újraindulás | A node KI-ről indul, és addig nem fűt, amíg egyszer el nem érte az edge-et (`armed`). |
| Edge újraindul | A service `Restart=always`; az SQLite megőrzi a programot és a naplót, a retained config újra kiadódik. |

A tesztelt és nem tesztelt viselkedések: [`../testing/test-report.md`](../testing/test-report.md).
