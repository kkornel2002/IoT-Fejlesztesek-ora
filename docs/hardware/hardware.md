# Hardver: alkatrészlista, bekötés, tápellátás, biztonság

## Alkatrészlista (BOM)
| Alkatrész | Típus | Mennyiség | Szerep |
|---|---|---|---|
| Mikrokontroller | ESP32 fejlesztői kártya (ESP32 Dev Module) | 2 | #1: mérés + döntés; #2: relé végrehajtás |
| Hőmérséklet/páratartalom szenzor | DHT22 (AM2302) | 1 | a mért érték az ESP32 #1-nél |
| Kapcsoló | SSR modul (vagy tesztnél LED + előtét ellenállás) | 1 | a fűtés kapcsolása (ESP32 #2) |
| Edge számítógép | Raspberry Pi 3B + microSD + tápegység | 1 | MQTT, NTP, REST, SQLite |
| Kezelőfelület | Android táblagép (az app APK-ja) | 1 | beállítás és megjelenítés |
| Router | Google Pixel 9a telefon (hotspot, 2,4 GHz) | 1 | közös Wi-Fi hálózat |
| Kiegészítők | USB-tápkábelek, jumper vezetékek, próbapanel | – | |


## GPIO-kiosztás
| ESP32 | GPIO | Irány | Bekötés | Megjegyzés |
|---|---|---|---|---|
| #1 | 4 | bemenet | DHT22 DATA | adatvonal; DHT22 modul esetén a felhúzás a modulon van, különben ~10 kΩ DATA–VCC között |
| #1 | – | – | DHT22 VCC → 3V3, GND → GND | |
| #2 | 26 | kimenet | SSR (+) bemenet | HIGH = BE; indításkor LOW (KI) |
| #2 | – | – | SSR (–) → GND | közös föld |

## Tápellátás
- Mindkét ESP32 USB-ről (5 V) kap tápot (külön tápegység vagy a gép USB-je). A Pi 3B a saját 5 V-os tápegységéről.
- Az ESP32 GPIO-ja 3,3 V-os, kb. 12 mA tartós terhelhetőséggel → SSR-nél olyan modult kell használni, amelynek a bemenete ilyen árammal és feszültséggel is meghajtható (pl. SSR kártya optocsatolóval). Közvetlenül nagyobb terhelést nem szabad hajtani a GPIO-ról.

## Biztonsági megjegyzések (hálózati feszültség!)
- A projekt kipróbálása **LED-del vagy 5/12 V-os kis terheléssel** is megtehető és ajánlott. Hálózati (230 V) fűtőtest kapcsolása csak megfelelő szakértelemmel, burkolt/érintésvédett SSR-rel, biztosítékkal és szigetelt dobozban történhet.
- Fail-safe: ha a relé node 10 mp-ig nem kap friss parancsot, vagy ha a DHT22 hibás, a relé KI. Indításkor is KI. Ez szoftveres védelem; hardveres túlmelegedés-védelmet (hőkapcsoló) a rendszer nem tartalmaz.
- A hőmérő mérési tartománya a kódban −20…60 °C-ra van szűrve, ezen kívüli érték érvénytelen mérésnek számít.

## Bekötési vázlat
```
ESP32 #1                         ESP32 #2
  3V3 ──────── DHT22 VCC           GPIO26 ──── SSR (+)
  GND ──────── DHT22 GND           GND ─────── SSR (–)
  GPIO4 ────── DHT22 DATA
```
