# Demó forgatókönyv (kb. 8–10 perc)

## Előkészítés (a bemutató előtt, ~15 perc)
- [ ] Pixel hotspot be (2,4 GHz), a Pi, mindkét ESP32 és a táblagép csatlakozva.
- [ ] `ssh edgepi@<pi>`: `systemctl status edge mosquitto chrony --no-pager` – mind `active`.
- [ ] `curl localhost:5000/api/state` – `esp_online: true`, `relay_node.online: true`.
- [ ] Terminál a Pi-n előkészítve: `mosquitto_sub -t 'termosztat/#' -v`.
- [ ] Melegítéshez kéznél: hajszárító vagy a kezünk a DHT22-höz; a LED/SSR jól látható helyen.

## Menet
| Perc | Mit mutatunk | Mit mondunk |
|---|---|---|
| 0:00 | A rendszer tömören: architektúra-ábra (`docs/images/architecture.png`) | két ESP, Pi mint edge, Android app; nincs felhő |
| 1:00 | **Online demó – adatút:** a DHT22-t megmelegítjük; az app hőmérséklete és a `mosquitto_sub` `state` üzenetei követik | az élő állapot 2 mp-enként jön, a napló percenként nyugtával |
| 3:00 | **Online demó – parancsút:** az appban Manuális mód, a célhőmérsékletet a mért fölé állítjuk | a program az edge-en át az ESP#1-re megy; az ESP#2 LED/SSR bekapcsol; az app "Relé node" sora frissül |
| 4:30 | **Két út:** megmutatjuk a relé node `src` mezőjét (`curl …/api/state`) | a parancs ESP-NOW-n és MQTT-n is megy; a kiesés esetén a másik viszi |
| 5:30 | **Offline demó:** `sudo systemctl stop mosquitto` a Pi-n | az ESP#1 tovább szabályoz a mentett programmal; az app jelzi az edge-kiesést |
| 7:00 | **Helyreállás:** `sudo systemctl start mosquitto` | a napló felkerül, a grafikon hiánytalan |
| 8:00 | **Hibakezelés:** DHT22 lehúzása → relé KI, `dht_ok: 0`; hibás MQTT üzenet beküldése | fail-safe |
| 9:00 | **Őszinte lezárás:** ismert korlátok (nincs hitelesítés/TLS), következő lépések | `docs/security/security.md` |

