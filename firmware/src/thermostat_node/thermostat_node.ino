// TERMOSZTÁT NODE (ESP32 #1) - DHT22 + helyi szabályzás + NTP-idő + napló
// Arduino-ESP32 core 3.x. Könyvtárak: DHT sensor library (Adafruit), ArduinoJson 7.x, PubSubClient (Nick O'Leary)
// Arduino IDE: Eszközök -> Partition Scheme: "Default 4MB with spiffs" (a LittleFS ezt használja)
//
// Működés:
//  - 2 mp-enként mér, a LittleFS-ben tárolt heti programból kikeresi a mostani célhőmérsékletet
//    (az idő NTP-ről jön), hiszterézissel dönt, és 1 mp-enként ESP-NOW parancsot küld a relé nodenak.
//  - A Pi címét UDP broadcasttal keresi meg (a telefon hotspotja DHCP-vel osztja a címeket).
//  - MQTT-n (Mosquitto broker a Pi-n) feliratkozik a "termosztat/config" témára (retained): az új
//    heti programot azonnal megkapja és LittleFS-be menti.
//  - A relé nodenak minden parancsot kétféle úton küld: ESP-NOW-n (közvetlenül) és WiFi/MQTT-n
//    ("termosztat/cmd", az edge brokerén át). A relé node a frissebbet fogadja el, így ha a két ESP
//    messze van egymástól (nincs ESP-NOW), a parancs WiFi-n még átmegy, és fordítva.
//  - 2 mp-enként (és új program átvétele után azonnal) élő állapotot küld a "termosztat/state" témára:
//    az edge ebből szolgálja ki az appot, így a változások mindkét irányban másodpercek alatt látszanak.
//  - A méréseket és a fűtési ciklusokat LittleFS-be gyűjti, percenként a "termosztat/ingest" témára
//    küldi; a sorokat csak a "termosztat/ack" nyugta után törli. Ha a broker/WiFi nem elérhető, a
//    napló marad, és később időrendben feltöltődik.
//  - Indulás után a relé KI marad, amíg az ESP legalább egyszer nem éri el az edge-et (MQTT);
//    a WiFi-t közben folyamatosan keresi. Utána hálózat nélkül is önállóan szabályoz.
//  - A szabályzás a hálózattól független (külön FreeRTOS task végzi a WiFi-t).
#include <WiFi.h>
#include <PubSubClient.h>
#include <esp_now.h>
#include <esp_wifi.h>
#include <LittleFS.h>
#include <ArduinoJson.h>
#include <DHT.h>
#include <vector>
#include <time.h>
#include "secrets.h"   // WIFI_SSID, WIFI_PASS (nincs verziókezelve; minta: firmware/include/secrets.example.h)

// ---------- BEÁLLÍTÁSOK ----------
const uint16_t DISCOVERY_PORT = 5005;                     // a Pi (edge.py) ide válaszol: így találjuk meg a címét
const uint16_t MQTT_PORT = 1883;
const char*    MQTT_ID   = "termosztat-esp1";
const char*    T_CONFIG  = "termosztat/config";
const char*    T_INGEST  = "termosztat/ingest";
const char*    T_ACK     = "termosztat/ack";
const char*    T_STATE   = "termosztat/state";   // élő állapot az edge-nek (nem retained)
const char*    T_CMD     = "termosztat/cmd";     // ugyanaz a parancs, mint az ESP-NOW-n, WiFi/MQTT úton a relé nodenak
const int      UP_READ   = 40;                           // egy csomagban küldött mérések
const int      UP_CYC    = 10;                           // egy csomagban küldött ciklusok
const uint8_t  CHANNEL   = 6;                            // kezdő csatorna; később mindig az utolsó sikeresen elért hotspot csatornája
const char*    TZ_RULE   = "CET-1CEST,M3.5.0,M10.5.0/3"; // Europe/Budapest
#define DHTPIN  4
#define DHTTYPE DHT22
const uint32_t SENSE_MS       = 2000;    // mérés + döntés
const uint32_t CMD_MS         = 1000;    // parancs (heartbeat) a relé nodenak
const uint32_t LOG_MS         = 60000;   // egy mérés naplózása percenként
const uint32_t SENSOR_TIMEOUT = 20000;   // ennyi ideig nincs érvényes mérés -> KI
const uint32_t CMD_MAGIC      = 0x7E5A0003;   // új csomagformátum (a relé node ugyanezt várja)
const int      MAX_SLOTS      = 100;
const int      MAX_READ_LINES = 3000;    // napló puffer (körkörös)
const int      MAX_CYC_LINES  = 300;
const char*    F_CFG  = "/config.json";
const char*    F_READ = "/readings.csv";
const char*    F_CYC  = "/cycles.csv";
// ---------------------------------

struct Slot { uint8_t wd; uint16_t start; uint16_t end; float sp; };
struct Config {
  uint32_t version = 0;
  float hyst = 0.5;
  float defSp = 18.0;
  bool manual = false;       // manuális mód: a heti program helyett fix célhőmérséklet
  float manualSp = 20.0;
  int n = 0;
  Slot slots[MAX_SLOTS];
};

// ESP-NOW csomag a relé nodenak: parancs + állapotjelentés (hőmérséklet, cél, DHT/WiFi/edge/MQTT)
// flags: 1 = DHT ok, 2 = edge megvan, 4 = MQTT ok, 8 = WiFi ok, 16 = engedélyezve (edge elérve indulás óta)
struct __attribute__((packed)) Cmd { uint32_t magic; uint8_t relay; uint32_t seq; int16_t temp10; int16_t sp10; uint8_t flags; };

Cmd g_lastCmd;                   // az utoljára küldött parancs (g_cfgMx védi): a net task ezt küldi MQTT-n is
volatile bool g_cmdNew = false;  // true: van még el nem küldött parancs az MQTT útra
uint8_t g_ch = CHANNEL;            // az utoljára elért hotspot csatornája (az ESP-NOW ide áll vissza)
WiFiUDP g_udp;
IPAddress g_edgeIp;              // a Pi címe (felderítéssel találjuk meg, 0.0.0.0 = ismeretlen)
char g_ntpHost[20] = "";         // az SNTP a mutatót megőrzi, ezért statikus tárolás kell
Config g_cfg;                       // a program utolsó ismert változata
SemaphoreHandle_t g_cfgMx, g_fsMx;  // g_cfg és a fájlok védelme (loop és net task)
DHT dht(DHTPIN, DHTTYPE);
int g_readCount = 0, g_cycCount = 0;
uint8_t BCAST[6] = {0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF};
uint32_t g_seq;
volatile bool g_mqttOk = false;  // az MQTT kapcsolat éppen él
volatile bool g_armed = false;   // indulás után csak akkor szabályoz, ha egyszer elérte az edge-et (MQTT)
// élő állapot a net task számára (a loop írja, a net task olvassa; 32 bites értékek, egyszerre írva-olvasva is épek)
volatile float g_lTemp = NAN, g_lHum = 0;
volatile bool  g_lRelay = false, g_lDhtOk = false;
volatile bool  g_senseNow = false;   // true: a loop azonnal újraszámol (új program után nem várunk a 2 mp-es ütemre)
volatile bool  g_stateNow = false;   // true: azonnal küldjük az állapotot (pl. új program után)

struct OpenCycle { bool open = false; long long startTs = 0; float startTemp = 0, sp = 0; } g_cyc;

// ---------- idő ----------
bool timeValid() { return time(nullptr) > 1700000000L; }

// ---------- program (config) ----------
bool parseConfig(JsonObjectConst o, Config& c) {
  c.version = o["version"] | 0;
  c.hyst    = o["hysteresis_c"] | 0.5f;
  c.defSp   = o["default_setpoint_c"] | 18.0f;
  const char* mode = o["mode"] | "auto";
  c.manual   = (strcmp(mode, "manual") == 0);
  c.manualSp = o["manual_setpoint_c"] | 20.0f;
  c.n = 0;
  for (JsonObjectConst s : o["slots"].as<JsonArrayConst>()) {
    if (c.n >= MAX_SLOTS) break;
    Slot& x = c.slots[c.n++];
    x.wd    = s["weekday"] | 0;
    x.start = s["start_min"] | 0;
    x.end   = s["end_min"] | 0;
    x.sp    = s["setpoint_c"] | 18.0f;
  }
  return c.version > 0;
}

void loadConfigFile() {
  File f = LittleFS.open(F_CFG, "r");
  if (!f) return;
  JsonDocument d;
  DeserializationError err = deserializeJson(d, f);
  f.close();
  if (err) return;
  Config* c = new Config();
  if (parseConfig(d.as<JsonObjectConst>(), *c)) g_cfg = *c;
  delete c;
}

void saveConfigFile(const String& body) {
  xSemaphoreTake(g_fsMx, portMAX_DELAY);
  File f = LittleFS.open(F_CFG, "w");
  if (f) { f.print(body); f.close(); }
  xSemaphoreGive(g_fsMx);
}

// A most érvényes célhőmérséklet és a hiszterézis. Idő nélkül (NTP még nem sikerült): alapérték.
void currentTarget(float& sp, float& hyst) {
  xSemaphoreTake(g_cfgMx, portMAX_DELAY);
  sp = g_cfg.defSp;
  hyst = g_cfg.hyst;
  if (g_cfg.manual) {
    sp = g_cfg.manualSp;            // manuális mód: a heti program és az idő nem számít
  } else if (timeValid()) {
    time_t now = time(nullptr);
    struct tm t;
    localtime_r(&now, &t);
    int wd = (t.tm_wday + 6) % 7;   // 0 = hétfő
    int m = t.tm_hour * 60 + t.tm_min;
    for (int i = 0; i < g_cfg.n; i++) {
      const Slot& s = g_cfg.slots[i];
      if (s.wd == wd && m >= s.start && m < s.end) { sp = s.sp; break; }
    }
  }
  xSemaphoreGive(g_cfgMx);
}

// ---------- napló fájlok (soronként egy rekord, '\n' végződéssel) ----------
int countLinesU(const char* path) {
  File f = LittleFS.open(path, "r");
  if (!f) return 0;
  int n = 0;
  while (f.available()) if (f.read() == '\n') n++;
  f.close();
  return n;
}

void dropFirstU(const char* path, int n, int& count) {   // az első n sor törlése (fsMx-szel hívandó)
  if (n <= 0) return;
  File in = LittleFS.open(path, "r");
  if (!in) { count = 0; return; }
  File out = LittleFS.open("/tmp.csv", "w");
  if (!out) { in.close(); return; }
  int skipped = 0;
  while (skipped < n && in.available()) if (in.read() == '\n') skipped++;
  uint8_t buf[256];
  while (in.available()) {
    size_t k = in.read(buf, sizeof(buf));
    out.write(buf, k);
  }
  in.close();
  out.close();
  LittleFS.remove(path);
  LittleFS.rename("/tmp.csv", path);
  count = max(0, count - skipped);
}

void dropFirst(const char* path, int n, int& count) {
  xSemaphoreTake(g_fsMx, portMAX_DELAY);
  dropFirstU(path, n, count);
  xSemaphoreGive(g_fsMx);
}

void appendLine(const char* path, const char* line, int& count, int maxLines) {
  xSemaphoreTake(g_fsMx, portMAX_DELAY);
  if (count >= maxLines) dropFirstU(path, maxLines / 10 + 1, count);   // körkörös: a legrégebbi megy
  File f = LittleFS.open(path, "a");
  if (f) { f.print(line); f.print('\n'); f.close(); count++; }
  xSemaphoreGive(g_fsMx);
}

void readFirst(const char* path, int n, std::vector<String>& out) {
  xSemaphoreTake(g_fsMx, portMAX_DELAY);
  File f = LittleFS.open(path, "r");
  if (f) {
    while (f.available() && (int)out.size() < n) {
      String l = f.readStringUntil('\n');
      l.trim();
      if (l.length()) out.push_back(l);
    }
    f.close();
  }
  xSemaphoreGive(g_fsMx);
}

bool nextNum(const char*& p, double& v) {
  char* e;
  v = strtod(p, &e);
  if (e == p) return false;
  p = (*e == ',') ? e + 1 : e;
  return true;
}

// ---------- fűtési ciklus ----------
void onRelayChange(bool on, float temp, float sp) {
  if (on) {
    g_cyc.open = true;
    g_cyc.startTs = timeValid() ? (long long)time(nullptr) : 0;
    g_cyc.startTemp = temp;
    g_cyc.sp = sp;
  } else if (g_cyc.open) {
    g_cyc.open = false;
    if (g_cyc.startTs > 0 && timeValid()) {
      char line[112];
      snprintf(line, sizeof line, "%lld,%lld,%.1f,%.1f,%.1f",
               g_cyc.startTs, (long long)time(nullptr), g_cyc.startTemp, temp, g_cyc.sp);
      appendLine(F_CYC, line, g_cycCount, MAX_CYC_LINES);
    }
  }
}

// ---------- ESP-NOW parancs ----------
void sendCmd(bool relay, float temp, float sp, bool dhtOk) {
  uint8_t f = 0;
  if (dhtOk) f |= 1;
  if (g_edgeIp != IPAddress(0, 0, 0, 0)) f |= 2;
  if (g_mqttOk) f |= 4;
  if (WiFi.status() == WL_CONNECTED) f |= 8;
  if (g_armed) f |= 16;
  int16_t t10 = isnan(temp) ? INT16_MIN : (int16_t)lroundf(temp * 10);
  Cmd c = {CMD_MAGIC, (uint8_t)(relay ? 1 : 0), g_seq++, t10, (int16_t)lroundf(sp * 10), f};
  esp_now_send(BCAST, (uint8_t*)&c, sizeof(c));
  // ugyanez a parancs (ugyanazzal a seq-kel) WiFi/MQTT úton is megy: ha a relé node messze van, így is megkapja
  xSemaphoreTake(g_cfgMx, portMAX_DELAY);
  g_lastCmd = c;
  xSemaphoreGive(g_cfgMx);
  g_cmdNew = true;
}

// ---------- MQTT az edge (Pi) felé (net task) ----------
WiFiClient g_net;
PubSubClient mqtt(g_net);
bool     g_pending = false;     // elküldött, de még nem nyugtázott csomag
bool     g_sendNow = false;     // maradt még a pufferben: azonnal jöhet a következő csomag
uint32_t g_batchId = 0, g_pendT = 0;
int      g_pendRead = 0, g_pendCyc = 0;

void applyConfig(const char* payload, unsigned int len) {
  JsonDocument d;
  if (deserializeJson(d, payload, len)) return;
  Config* nc = new Config();
  if (parseConfig(d.as<JsonObjectConst>(), *nc) && nc->version != g_cfg.version) {
    saveConfigFile(String(payload, len));
    xSemaphoreTake(g_cfgMx, portMAX_DELAY);
    g_cfg = *nc;
    xSemaphoreGive(g_cfgMx);
    Serial.printf("Uj program atveve, version=%u\n", (unsigned)nc->version);
    g_senseNow = true;            // a szabályzás azonnal az új programmal dönt
    g_stateNow = true;            // az edge és az app azonnal megtudja, hogy átvettük
  }
  delete nc;
}

void onMqtt(char* topic, uint8_t* payload, unsigned int len) {
  if (strcmp(topic, T_CONFIG) == 0) {
    applyConfig((const char*)payload, len);
  } else if (strcmp(topic, T_ACK) == 0) {
    JsonDocument d;
    if (deserializeJson(d, payload, len)) return;
    if (g_pending && d["id"].as<uint32_t>() == g_batchId) {   // a mi csomagunk nyugtája
      dropFirst(F_READ, g_pendRead, g_readCount);
      dropFirst(F_CYC, g_pendCyc, g_cycCount);
      g_sendNow = (g_pendRead >= UP_READ || g_pendCyc >= UP_CYC);
      g_pending = false;
    }
  }
}

void sendBatch() {
  std::vector<String> r, c;
  readFirst(F_READ, UP_READ, r);
  readFirst(F_CYC, UP_CYC, c);
  if (r.empty() && c.empty()) return;

  JsonDocument doc;
  doc["id"] = ++g_batchId;
  JsonArray ra = doc["readings"].to<JsonArray>();
  for (const String& l : r) {
    const char* p = l.c_str();
    double ts, t, h, rl, sp;
    if (nextNum(p, ts) && nextNum(p, t) && nextNum(p, h) && nextNum(p, rl) && nextNum(p, sp)) {
      JsonObject o = ra.add<JsonObject>();
      o["ts"] = (long long)ts; o["temp_c"] = t; o["hum_pct"] = h;
      o["relay"] = (int)rl;    o["setpoint_c"] = sp;
    }
  }
  JsonArray ca = doc["cycles"].to<JsonArray>();
  for (const String& l : c) {
    const char* p = l.c_str();
    double s, e, st, et, sp;
    if (nextNum(p, s) && nextNum(p, e) && nextNum(p, st) && nextNum(p, et) && nextNum(p, sp)) {
      JsonObject o = ca.add<JsonObject>();
      o["start_ts"] = (long long)s; o["end_ts"] = (long long)e;
      o["start_temp_c"] = st;       o["end_temp_c"] = et; o["setpoint_c"] = sp;
    }
  }
  String body;
  serializeJson(doc, body);
  if (mqtt.publish(T_INGEST, (const uint8_t*)body.c_str(), body.length())) {
    g_pending = true;
    g_pendT = millis();
    g_pendRead = (int)r.size();
    g_pendCyc = (int)c.size();
  }
}

// A Pi megkeresése UDP broadcasttal (a telefon hotspotja DHCP-vel osztja a címeket, ezért változhat)
bool discoverEdge() {
  g_udp.begin(5006);
  g_udp.beginPacket(WiFi.broadcastIP(), DISCOVERY_PORT);
  g_udp.print("EDGEPI?");
  g_udp.endPacket();
  uint32_t t0 = millis();
  while (millis() - t0 < 1500) {
    if (g_udp.parsePacket() > 0) {
      char buf[16] = {0};
      g_udp.read(buf, sizeof(buf) - 1);
      if (strncmp(buf, "EDGEPI", 6) == 0) {
        g_edgeIp = g_udp.remoteIP();
        g_udp.stop();
        snprintf(g_ntpHost, sizeof g_ntpHost, "%s", g_edgeIp.toString().c_str());
        configTzTime(TZ_RULE, g_ntpHost, "pool.ntp.org");   // NTP: elsőként a Pi
        mqtt.setServer(g_edgeIp, MQTT_PORT);
        Serial.printf("Edge megtalálva: %s\n", g_ntpHost);
        return true;
      }
    }
    delay(20);
  }
  g_udp.stop();
  return false;
}

// Élő állapot az edge-nek: 2 mp-enként és minden program-átvétel után azonnal.
// A célhőmérsékletet itt számoljuk ki újra, így új program után nem kell megvárni a következő mérést.
void publishState() {
  float sp, hy;
  currentTarget(sp, hy);
  float t = g_lTemp;
  bool ok = g_lDhtOk && !isnan(t);
  JsonDocument d;
  d["ts"] = (long long)(timeValid() ? time(nullptr) : 0);
  if (ok) { d["temp_c"] = roundf(t * 10) / 10.0f; d["hum_pct"] = roundf(g_lHum); }
  d["setpoint_c"] = roundf(sp * 10) / 10.0f;
  d["hyst_c"] = roundf(hy * 10) / 10.0f;
  d["relay"] = g_lRelay ? 1 : 0;
  d["mode"] = g_cfg.manual ? "manual" : "auto";
  d["dht_ok"] = ok ? 1 : 0;
  d["armed"] = g_armed ? 1 : 0;
  d["prog"] = (unsigned)g_cfg.version;
  d["up"] = (unsigned)(millis() / 1000);
  char buf[320];
  size_t n = serializeJson(d, buf, sizeof buf);
  mqtt.publish(T_STATE, (const uint8_t*)buf, n);
}

// Kapcsolat + üzenetkezelés + feltöltés; a net task hívja WiFi-n, kb. 100 ms-onként
void mqttService() {
  static uint32_t tTry = 0, tUp = 0, tState = 0;
  static bool tried = false;
  if (!mqtt.connected()) {
    g_pending = false;
    g_mqttOk = false;
    if (tried && millis() - tTry < 5000) return;
    tried = true;
    tTry = millis();
    static int fails = 0;
    if (g_edgeIp == IPAddress(0, 0, 0, 0) && !discoverEdge()) return;
    if (!mqtt.connect(MQTT_ID) && ++fails >= 3) {   // 3 sikertelen próba: lehet, hogy új a cím
      g_edgeIp = IPAddress(0, 0, 0, 0);
      fails = 0;
    }
    if (mqtt.connected()) {
      fails = 0;
      g_mqttOk = true;
      g_armed = true;             // az edge elérhető: a szabályzás engedélyezve
      mqtt.subscribe(T_CONFIG);   // retained: azonnal megjön a legutóbbi program
      mqtt.subscribe(T_ACK);
      tUp = millis() - 60000;     // csatlakozás után mehet a napló
      g_stateNow = true;          // és az állapot is
      Serial.println("MQTT csatlakozva");
    }
    return;
  }
  mqtt.loop();
  if (!mqtt.connected()) return;
  if (g_stateNow || millis() - tState >= 2000) {    // élő állapot: 2 mp-enként, program-átvételkor azonnal
    g_stateNow = false;
    tState = millis();
    publishState();
  }
  if (g_cmdNew) {                                   // parancs a relé nodenak MQTT-n (az ESP-NOW mellett, azzal párhuzamosan)
    g_cmdNew = false;
    Cmd c;
    xSemaphoreTake(g_cfgMx, portMAX_DELAY);
    c = g_lastCmd;
    xSemaphoreGive(g_cfgMx);
    char buf[128];
    int n = snprintf(buf, sizeof buf, "{\"seq\":%lu,\"relay\":%d,\"t10\":%d,\"sp10\":%d,\"flags\":%d}",
                     (unsigned long)c.seq, (int)c.relay, (int)c.temp10, (int)c.sp10, (int)c.flags);
    mqtt.publish(T_CMD, (const uint8_t*)buf, n);
  }
  if (g_pending && millis() - g_pendT > 15000) g_pending = false;   // nincs nyugta: újraküldés
  if (!g_pending && (g_sendNow || millis() - tUp >= 60000)) {
    tUp = millis();
    g_sendNow = false;
    sendBatch();
  }
}

// WiFi kezelés, NTP, szinkron - a szabályzástól független task
void netTask(void*) {
  uint32_t tWifi = millis();
  bool trying = true, wasConn = false;
  WiFi.begin(WIFI_SSID, WIFI_PASS);

  for (;;) {
    bool conn = (WiFi.status() == WL_CONNECTED);
    if (!conn) {
      g_pending = false;
      g_mqttOk = false;
      g_edgeIp = IPAddress(0, 0, 0, 0);                 // új kapcsolódáskor újra megkeressük a Pi-t
      if (trying && millis() - tWifi > 6000) {          // sikertelen próba: vissza az utolsó csatornára
        WiFi.disconnect();
        esp_wifi_set_channel(g_ch, WIFI_SECOND_CHAN_NONE);
        trying = false;
        tWifi = millis();
      } else if (!trying && millis() - tWifi > (g_armed ? 30000 : 5000)) {  // újrapróbálás: indulás után 5 mp-enként, később 30 mp-enként
        WiFi.begin(WIFI_SSID, WIFI_PASS);
        trying = true;
        tWifi = millis();
      }
    } else {
      trying = false;
      tWifi = millis();
      g_ch = WiFi.channel();                            // a relé node ezt követi
      if (!wasConn) configTzTime(TZ_RULE, "pool.ntp.org", "time.google.com");  // a Pi megtalálása után a Pi lesz az első NTP-forrás
      mqttService();
    }
    wasConn = conn;
    vTaskDelay(100 / portTICK_PERIOD_MS);
  }
}

void setup() {
  Serial.begin(115200);
  g_cfgMx = xSemaphoreCreateMutex();
  g_fsMx = xSemaphoreCreateMutex();
  g_seq = esp_random();

  LittleFS.begin(true);
  loadConfigFile();
  g_readCount = countLinesU(F_READ);
  g_cycCount = countLinesU(F_CYC);
  dht.begin();

  setenv("TZ", TZ_RULE, 1);
  tzset();

  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(false);
  WiFi.disconnect();
  esp_wifi_set_channel(CHANNEL, WIFI_SECOND_CHAN_NONE);

  if (esp_now_init() != ESP_OK) { delay(1000); ESP.restart(); }
  esp_now_peer_info_t peer = {};
  memcpy(peer.peer_addr, BCAST, 6);
  peer.channel = 0;            // az aktuális csatorna
  peer.ifidx = WIFI_IF_STA;
  peer.encrypt = false;
  esp_now_add_peer(&peer);

  mqtt.setCallback(onMqtt);
  mqtt.setBufferSize(8192);     // a teljes program (max. 100 sáv) is elfér egy üzenetben
  mqtt.setSocketTimeout(2);
  mqtt.setKeepAlive(15);

  xTaskCreate(netTask, "net", 12288, NULL, 1, NULL);
  Serial.printf("Indul. program version=%u, %d idosav\n", (unsigned)g_cfg.version, g_cfg.n);
}

void loop() {
  static uint32_t tSense = 0, tCmd = 0, tLog = 0, lastOk = 0;
  static bool relay = false;
  static float temp = NAN, hum = 0, spNow = 18.0;
  static bool dhtOk = false;
  uint32_t now = millis();

  if (now - tSense >= SENSE_MS || g_senseNow) {
    g_senseNow = false;
    tSense = now;
    float t = dht.readTemperature();
    float h = dht.readHumidity();
    if (!isnan(t) && t > -20 && t < 60) {
      temp = t;
      hum = isnan(h) ? 0 : h;
      lastOk = millis();
    }
    bool ok = (lastOk != 0) && (millis() - lastOk < SENSOR_TIMEOUT);

    float sp, hy;
    currentTarget(sp, hy);
    spNow = sp;
    dhtOk = ok;
    g_lTemp = temp; g_lHum = hum; g_lDhtOk = ok;

    bool want = relay;
    if (!g_armed || !ok)        want = false;   // még nem volt edge, vagy lefagyott/hibás hőmérő -> KI
    else if (temp < sp - hy)    want = true;
    else if (temp > sp + hy)    want = false;
    if (want != relay) onRelayChange(want, temp, sp);
    relay = want;
    g_lRelay = relay;

    if (g_armed && ok && timeValid() && now - tLog >= LOG_MS) {
      tLog = now;
      char line[96];
      snprintf(line, sizeof line, "%lld,%.1f,%.0f,%d,%.1f",
               (long long)time(nullptr), temp, hum, relay ? 1 : 0, sp);
      appendLine(F_READ, line, g_readCount, MAX_READ_LINES);
    }
    // ---- állapotsor: idő | DHT | cél | relé | WiFi | edge | MQTT | program | napló ----
    char ts[12] = "--:--:--";
    if (timeValid()) {
      time_t n = time(nullptr);
      struct tm tmv;
      localtime_r(&n, &tmv);
      strftime(ts, sizeof ts, "%H:%M:%S", &tmv);
    }
    char dhts[28];
    if (ok) snprintf(dhts, sizeof dhts, "OK %.1fC %.0f%%", temp, hum);
    else    snprintf(dhts, sizeof dhts, "HIBA");
    const char* why = relay ? "" : (!g_armed ? " (nincs edge)" : (!ok ? " (DHT hiba)" : ""));
    bool wifiOk = (WiFi.status() == WL_CONNECTED);
    bool edgeOk = (g_edgeIp != IPAddress(0, 0, 0, 0));
    Serial.printf("%s | DHT: %s | cel %.1f+-%.1f %s | relay %s%s | WiFi: %s ch%d | Edge: %s | MQTT: %s | prog v%u | naplo %d/%d\n",
                  ts, dhts, sp, hy, g_cfg.manual ? "MAN" : "AUTO", relay ? "BE" : "KI", why,
                  wifiOk ? "OK" : "HIBA", wifiOk ? WiFi.channel() : 0,
                  edgeOk ? "OK" : "HIBA", g_mqttOk ? "OK" : "HIBA",
                  (unsigned)g_cfg.version, g_readCount, g_cycCount);
  }

  if (now - tCmd >= CMD_MS) {
    tCmd = now;
    sendCmd(relay, temp, spNow, dhtOk);
  }
  delay(20);
}
