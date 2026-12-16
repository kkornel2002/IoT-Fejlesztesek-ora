# Felhasználói útmutató (Android app)

## Első indulás
1. Telepítsd az APK-t a táblagépre (GitHub Releases → `termosztat-debug.apk`; az "ismeretlen forrásból telepítés" engedélyezése kell).
2. A táblagép és a Pi ugyanazon a Wi-Fi hálózaton legyen (a Pixel hotspotján).
3. *Beállítások → "Edge keresése a hálózaton (UDP)"*: az app megtalálja a Pi-t és eltárolja a címét. Ha nem találja, kézzel is megadható (`<pi ip>:5000`).

## Képernyők
- **Vezérlőpult:** mérőóra (hőmérséklet, páratartalom, relé állapot, "ÉLŐ" jelzés), mai célhőmérséklet, **Auto / Manuális** kapcsoló, manuális célhőmérséklet léptető, grafikon (hőmérséklet az idő függvényében), fűtési ciklusok, állapotsor (ESP #1, "✓ az ESP átvette", Relé node).
- **Program:** heti idősávok. Új sáv hozzáadása a Program képernyőn; a sáv több napra is kiterjeszthető (pl. péntek 22:00 → hétfő 06:00); az app ezt napi sávokra bontja, megjelenítéskor összevonja.
- **Beállítások:** edge-cím, felderítés, hiszterézis, alapérték a sávokon kívül.

## Hogyan működik a mentés
Nincs "Mentés" gomb: a változtatás ~1 mp után **magától elmentődik** az edge-re, és onnan az ESP-re megy. Ha a program érvénytelen (pl. átfedő sávok), piros sáv jelenik meg a hibával és "Visszavonás" lehetőséggel; ilyenkor semmi nem kerül mentésre. Az "✓ az ESP átvette" jelzés mutatja, hogy a termosztát node már az új verziót használja.

## Mód
- **Auto:** a heti program szerint; ha az adott időpontra nincs sáv, az alapérték (Beállítások) az érvényes.
- **Manuális:** a megadott manuális célhőmérséklet érvényes a program felülírásával, amíg vissza nem váltasz Autóra.

## Hibaelhárítás
| Tünet | Teendő |
|---|---|
| Az app nem éri el az edge-et | ugyanazon a Wi-Fi-n vagy? "Edge keresése" újra; a Pi fut-e (`systemctl status edge`) |
| "ESP #1 offline" | az ESP áram- és Wi-Fi-ellátása, a hotspot 2,4 GHz-es legyen |
| "Relé node offline" | a relé node áramellátása, Wi-Fi |
| A relé nem kapcsol, a státusz "DHT hiba" | a DHT22 bekötése |
