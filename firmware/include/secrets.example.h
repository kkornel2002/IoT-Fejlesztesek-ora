// MINTA: másold "secrets.h" néven (Arduino IDE: mindkét vázlat mappájába; PlatformIO: firmware/include/secrets.h),
// és írd be a hotspot valódi adatait. A secrets.h-t a .gitignore kizárja, SOHA ne kerüljön a repositoryba.
#pragma once
const char* WIFI_SSID = "change_me";        // a hotspot neve (2,4 GHz-es sáv kell)
const char* WIFI_PASS = "change_me";        // a hotspot jelszava
