// RELÉ NODE (ESP32 #2) - csak végrehajt: a termosztát node parancsát kapcsolja az SSR-re
// Arduino-ESP32 core 3.x. Könyvtárak: PubSubClient (Nick O'Leary), ArduinoJson 7.x
//
// A parancsot KÉT úton kapja, párhuzamosan:
//   1. ESP-NOW (közvetlenül a termosztát nodetól, a WiFi rádión; kis késleltetés, nem kell hozzá hálózat)
//   2. WiFi/MQTT: "termosztat/cmd" téma az edge (Pi) brokerén át; ez akkor is működik, ha a két ESP
//      túl messze van egymástól az ESP-NOW-hoz, csak mindkettő eléri a hotspotot
// Mindkét út ugyanazt a sorszámot (seq) hordozza: a node a frissebbet fogadja el, a duplikátumot és
// a megkésve érkező régi csomagot eldobja. Az ESP-NOW-hoz a két ESP-nek ugyanazon a WiFi-csatornán kell
// lennie, ezért a node követi a hotspot csatornáját.
//
// A node 2 mp-enként jelentést küld az edge-nek ("termosztat/relay"): be van-e kapcsolva, melyik úton
// jön a parancs, mikor érkezett utoljára.
//
// Biztonság: ha CMD_TIMEOUT ideig egyik úton sem érkezik friss parancs (lefagyott vagy áramtalan
// termosztát node), az SSR KI. Indításkor is mindig KI. A relé kapcsolása nem függ a hálózati kódtól.
#include <WiFi.h>
#include <WiFiUdp.h>
#include <PubSubClient.h>
#include <ArduinoJson.h>
#include <esp_now.h>
#include <esp_wifi.h>
#include "secrets.h"   // WIFI_SSID, WIFI_PASS (nincs verziókezelve; minta: firmware/include/secrets.example.h)

const uint16_t DISCOVERY_PORT = 5005;             // a Pi (edge.py) ide válaszol
const uint16_t MQTT_PORT   = 1883;
const char*    MQTT_ID     = "termosztat-esp2";
const char*    T_CMD       = "termosztat/cmd";    // termosztát node -> relé node (WiFi úton)
const char*    T_RELAY     = "termosztat/relay";  // relé node -> edge (állapotjelentés)
const uint8_t  CHANNEL     = 6;       // kezdő csatorna; később az utoljára elért hotspot csatornája
const int      RELAY_PIN   = 26;      // SSR bemenet (+)
const uint32_t CMD_TIMEOUT = 10000;   // ms
const uint32_t MAGIC       = 0x7E5A0003;   // ugyanaz, mint a termosztát nodeon

struct __attribute__((packed)) Cmd {
  uint32_t magic;
  uint8_t  relay;   // 1 = BE, 0 = KI
  uint32_t seq;
  int16_t  temp10;  // hőmérséklet * 10 (INT16_MIN = nincs érvényes mérés)
  int16_t  sp10;    // célhőmérséklet * 10
  uint8_t  flags;   // 1 = DHT ok, 2 = edge megvan, 4 = MQTT ok, 8 = WiFi ok, 16 = engedélyezve
};

enum Src : uint8_t { SRC_NONE = 0, SRC_NOW = 1, SRC_MQTT = 2 };

portMUX_TYPE g_mux = portMUX_INITIALIZER_UNLOCKED;
volatile bool     g_want = false;
volatile bool     g_got = false;
volatile uint32_t g_seq = 0;
volatile uint32_t g_lastRx = 0;       // az utolsó ÚJ (elfogadott) parancs ideje
volatile uint32_t g_rxNow = 0;        // az utolsó csomag ideje az ESP-NOW úton (duplikátum is számít: az út él)
volatile uint32_t g_rxMqtt = 0;       // ugyanez a WiFi/MQTT úton
volatile bool     g_seenNow = false, g_seenMqtt = false;
volatile uint8_t  g_src = SRC_NONE;   // melyik út hozta az utolsó új parancsot
volatile int16_t  g_temp10 = INT16_MIN;
volatile int16_t  g_sp10 = 0;
volatile uint8_t  g_flags = 0;
volatile bool     g_on = false;       // a relé jelenlegi állapota (a loop állítja)
volatile bool     g_stateNow = false; // true: azonnal jelentünk (a relé állapota változott)
volatile bool     g_mqttOk = false;
uint8_t g_ch = CHANNEL;

// Egy parancs elfogadása bármelyik útról. A sorszám a termosztát node újraindításakor véletlenre ugrik,
// ezért csak a közvetlenül a legutóbbi mögötti (kis negatív különbségű) csomagot tekintjük régi, megkésett csomagnak.
void acceptCmd(const Cmd& c, uint8_t src) {
  if (c.magic != MAGIC) return;
  uint32_t now = millis();
  portENTER_CRITICAL(&g_mux);
  if (src == SRC_NOW) { g_rxNow = now; g_seenNow = true; } else { g_rxMqtt = now; g_seenMqtt = true; }
  bool isNew = true;
  if (g_got) {
    int32_t d = (int32_t)(c.seq - g_seq);
    if (d <= 0 && d > -100) isNew = false;   // ugyanaz (a másik úton már megjött) vagy megkésett régi csomag
  }
  if (isNew) {
    g_seq = c.seq;
    g_want = (c.relay != 0);
    g_temp10 = c.temp10;
    g_sp10 = c.sp10;
    g_flags = c.flags;
    g_lastRx = now;
    g_src = src;
    g_got = true;
  }
  portEXIT_CRITICAL(&g_mux);
}

void onRecv(const esp_now_recv_info_t*, const uint8_t* data, int len) {
  if (len != (int)sizeof(Cmd)) return;
  Cmd c;
  memcpy(&c, data, sizeof(c));
  acceptCmd(c, SRC_NOW);
}

// ---------- WiFi + MQTT (net task) ----------
WiFiClient g_netClient;
PubSubClient mqtt(g_netClient);
WiFiUDP g_udp;
IPAddress g_edgeIp;

void onMqtt(char* topic, uint8_t* payload, unsigned int len) {
  if (strcmp(topic, T_CMD) != 0) return;
  JsonDocument d;
  if (deserializeJson(d, payload, len)) return;
  if (d["seq"].isNull() || d["relay"].isNull()) return;
  Cmd c;
  c.magic = MAGIC;
  c.seq = d["seq"].as<uint32_t>();
  c.relay = d["relay"].as<int>() ? 1 : 0;
  c.temp10 = (int16_t)d["t10"].as<int>();
  c.sp10 = (int16_t)d["sp10"].as<int>();
  c.flags = (uint8_t)d["flags"].as<int>();
  acceptCmd(c, SRC_MQTT);
}

bool discoverEdge() {
  g_udp.begin(5007);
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
        mqtt.setServer(g_edgeIp, MQTT_PORT);
        Serial.printf("Edge megtalálva: %s\n", g_edgeIp.toString().c_str());
        return true;
      }
    }
    delay(20);
  }
  g_udp.stop();
  return false;
}

const char* srcName(uint8_t s) { return s == SRC_NOW ? "espnow" : (s == SRC_MQTT ? "mqtt" : "-"); }

void publishRelayState() {
  uint32_t now = millis();
  bool fresh = g_got && (now - g_lastRx < CMD_TIMEOUT);
  JsonDocument d;
  d["on"] = g_on ? 1 : 0;
  d["fresh"] = fresh ? 1 : 0;
  d["src"] = fresh ? srcName(g_src) : "-";
  d["now_ok"] = (g_seenNow && now - g_rxNow < 5000) ? 1 : 0;      // az ESP-NOW út él
  d["mqtt_ok"] = (g_seenMqtt && now - g_rxMqtt < 5000) ? 1 : 0;   // a WiFi/MQTT út él
  d["ch"] = WiFi.status() == WL_CONNECTED ? WiFi.channel() : 0;
  d["up"] = (unsigned)(now / 1000);
  char buf[200];
  size_t n = serializeJson(d, buf, sizeof buf);
  mqtt.publish(T_RELAY, (const uint8_t*)buf, n);
}

void mqttService() {
  static uint32_t tTry = 0, tPub = 0;
  static bool tried = false;
  static int fails = 0;
  if (!mqtt.connected()) {
    g_mqttOk = false;
    if (tried && millis() - tTry < 5000) return;
    tried = true;
    tTry = millis();
    if (g_edgeIp == IPAddress(0, 0, 0, 0) && !discoverEdge()) return;
    if (!mqtt.connect(MQTT_ID) && ++fails >= 3) {   // 3 sikertelen próba: lehet, hogy új a Pi címe
      g_edgeIp = IPAddress(0, 0, 0, 0);
      fails = 0;
    }
    if (mqtt.connected()) {
      fails = 0;
      g_mqttOk = true;
      mqtt.subscribe(T_CMD);
      g_stateNow = true;
      Serial.println("MQTT csatlakozva");
    }
    return;
  }
  mqtt.loop();
  if (!mqtt.connected()) return;
  if (g_stateNow || millis() - tPub >= 2000) {
    g_stateNow = false;
    tPub = millis();
    publishRelayState();
  }
}

// Csak a csatorna követéséhez és az MQTT-hez kell a WiFi. Amíg friss parancsok jönnek (bármelyik úton),
// nem keres (a keresés csatornát váltogat, ami megzavarná az ESP-NOW-t); ha 15 mp-ig nincs parancs,
// megkeresi a hotspotot.
void wifiService() {
  static uint32_t tTry = 0;
  static bool trying = true;       // a setup() már elindította az első próbát
  if (WiFi.status() == WL_CONNECTED) {
    g_ch = WiFi.channel();
    trying = false;
    tTry = millis();
    return;
  }
  bool linkLost = !g_got || (millis() - g_lastRx > 15000);
  if (trying && millis() - tTry > 8000) {          // sikertelen: vissza az utolsó csatornára
    WiFi.disconnect();
    esp_wifi_set_channel(g_ch, WIFI_SECOND_CHAN_NONE);
    trying = false;
    tTry = millis();
  } else if (!trying && linkLost && millis() - tTry > 20000) {
    WiFi.begin(WIFI_SSID, WIFI_PASS);
    trying = true;
    tTry = millis();
  }
}

void netTask(void*) {
  for (;;) {
    wifiService();
    if (WiFi.status() == WL_CONNECTED) {
      mqttService();
    } else {
      g_mqttOk = false;
      g_edgeIp = IPAddress(0, 0, 0, 0);   // új kapcsolódáskor újra megkeressük a Pi-t
    }
    vTaskDelay(50 / portTICK_PERIOD_MS);
  }
}

void setup() {
  pinMode(RELAY_PIN, OUTPUT);
  digitalWrite(RELAY_PIN, LOW);
  Serial.begin(115200);

  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(false);
  WiFi.disconnect();
  esp_wifi_set_channel(g_ch, WIFI_SECOND_CHAN_NONE);
  if (esp_now_init() != ESP_OK) {
    delay(1000);
    ESP.restart();
  }
  esp_now_register_recv_cb(onRecv);
  WiFi.begin(WIFI_SSID, WIFI_PASS);

  mqtt.setCallback(onMqtt);
  mqtt.setBufferSize(512);
  mqtt.setSocketTimeout(2);
  mqtt.setKeepAlive(15);
  xTaskCreate(netTask, "net", 8192, NULL, 1, NULL);
}

void loop() {
  // A relé kapcsolása a hálózati kódtól függetlenül, 100 ms-onként
  bool fresh = g_got && (millis() - g_lastRx < CMD_TIMEOUT);
  bool on = fresh && g_want;
  digitalWrite(RELAY_PIN, on ? HIGH : LOW);
  if (on != g_on) { g_on = on; g_stateNow = true; }

  static uint32_t t = 0;
  if (millis() - t >= 2000) {
    t = millis();
    uint32_t now = millis();
    uint32_t up = now / 1000;
    bool wifiOk = (WiFi.status() == WL_CONNECTED);
    char age[24];
    if (g_got) snprintf(age, sizeof age, "%lu ms", (unsigned long)(now - g_lastRx));
    else       snprintf(age, sizeof age, "meg nem jott");
    // állapotsor: üzemidő | parancs (kora, melyik úton) | utak | hőmérséklet (a termosztát nodetól) | cél | DHT | edge | MQTT | relé | saját WiFi/MQTT
    char tmp[24] = "?", spc[12] = "?";
    const char *dht = "?", *edge = "?", *mq = "?", *twifi = "?";
    if (fresh) {
      int16_t t10 = g_temp10;
      if (t10 != INT16_MIN) snprintf(tmp, sizeof tmp, "%.1fC", t10 / 10.0);
      snprintf(spc, sizeof spc, "%.1f", g_sp10 / 10.0);
      uint8_t f = g_flags;
      dht = (f & 1) ? "OK" : "HIBA";
      edge = (f & 2) ? "OK" : "HIBA";
      mq = (f & 4) ? "OK" : "HIBA";
      twifi = (f & 8) ? "OK" : "HIBA";
    }
    bool nowOk = g_seenNow && (now - g_rxNow < 5000);
    bool mqOk = g_seenMqtt && (now - g_rxMqtt < 5000);
    Serial.printf("%02lu:%02lu:%02lu | parancs: %s (%s, ut: %s) | ESP-NOW: %s | WiFi-MQTT ut: %s | Hom: %s cel %s | DHT: %s | Edge: %s | MQTT: %s | termosztat WiFi: %s | relay %s%s | WiFi: %s ch%d | sajat MQTT: %s\n",
                  (unsigned long)(up / 3600), (unsigned long)(up / 60 % 60), (unsigned long)(up % 60),
                  fresh ? "OK" : "HIBA", age, fresh ? srcName(g_src) : "-",
                  nowOk ? "OK" : "nincs", mqOk ? "OK" : "nincs", tmp, spc, dht, edge, mq, twifi,
                  on ? "BE" : "KI", fresh ? "" : " (biztonsagi KI)",
                  wifiOk ? "OK" : "HIBA", wifiOk ? WiFi.channel() : 0, g_mqttOk ? "OK" : "HIBA");
  }
  delay(100);
}
