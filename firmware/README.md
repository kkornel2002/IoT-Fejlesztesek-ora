# Firmware – két ESP32

| Node | Vázlat | Feladat |
|---|---|---|
| ESP32 #1 – termosztát | `src/thermostat_node/thermostat_node.ino` | DHT22 mérés (2 mp), döntés a heti program + hiszterézis alapján, NTP idő, parancs a relé nodenak (ESP-NOW **és** MQTT), mérés- és ciklusnapló LittleFS-ben, feltöltés az edge-nek nyugtával, élő állapot (`termosztat/state`) 2 mp-enként |
| ESP32 #2 – relé | `src/relay_node/relay_node.ino` | Csak végrehajt: az SSR-t kapcsolja a kapott parancs szerint (ESP-NOW vagy MQTT, amelyik frissebb), 10 mp friss parancs nélkül KI, állapotjelentés (`termosztat/relay`) |

A relé nem függ a hálózati kódtól: a kapcsolás a `loop()`-ban fut, a hálózat külön FreeRTOS taskban.

## Bekötés (részletek: [`docs/hardware/hardware.md`](../docs/hardware/hardware.md))
- ESP32 #1: DHT22 DATA → **GPIO4** (a modul 3,3 V-ról táplálva; ha nem modulos kivitel, kell egy ~10 kΩ felhúzó ellenállás DATA–VCC közé)
- ESP32 #2: SSR (+) bemenet → **GPIO26** (GND közös); a bemeneti oldalon tesztnél LED + előtét is használható

## Fordítás – Arduino IDE (ez volt kipróbálva)
1. Arduino IDE 2.x, *Boards Manager*: **esp32 by Espressif**, 3.x core.
2. *Library Manager*: **DHT sensor library** (Adafruit) + **Adafruit Unified Sensor**, **ArduinoJson** 7.x, **PubSubClient** (Nick O'Leary). (A relé nodehoz a DHT nem kell.)
3. **Wi-Fi adatok:** másold a `include/secrets.example.h` fájlt `secrets.h` néven **mindkét vázlat mappájába** (`src/thermostat_node/`, `src/relay_node/`), és írd át az értékeket a hotspotod adataira. A `secrets.h`-t a `.gitignore` kizárja – ne commitold.
4. *Tools → Board*: ESP32 Dev Module; *Tools → Partition Scheme*: **Default 4MB with spiffs** (a LittleFS ezt használja).
5. Feltöltés, majd *Serial Monitor* 115200 baud: a node kiírja a Wi-Fi/MQTT/edge állapotot.

Fontos: a hotspotnak **2,4 GHz-esnek** kell lennie (az ESP32 az 5 GHz-et nem látja). Az ESP-NOW-hoz a két ESP-nek ugyanazon a csatornán kell lennie; ezt a relé node a hotspot csatornájához igazítja.

## PlatformIO
A `platformio.ini` **nincs kipróbálva** – lásd a fájl elejét. A tesztelt út az Arduino IDE.

## Ismert korlátok
- Az ESP-NOW csomag nincs titkosítva (a csomagban `magic`, hossz- és sorszám-ellenőrzés van, de ez nem hitelesítés).
- A mérési napló körkörös puffer (legfeljebb 3000 sor, percenként egy mérés → kb. 50 óra): ha az edge nagyon sokáig nem érhető el, a legrégebbi sorok vesznek el. Feltöltéskor a legrégebbiekkel kezdi, és csak az edge nyugtája után töröl.
- Újraindítás után a termosztát node addig nem fűt (`armed = 0`), amíg legalább egyszer el nem érte az edge-et (MQTT); utána – a LittleFS-ben mentett programmal – az edge kiesése esetén is szabályoz.
- A DHT22 hibájakor (`dht_ok = 0`) a node nem fűt (a relé KI), és ezt az állapotot jelzi az appnak.
