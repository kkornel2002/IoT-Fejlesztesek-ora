#!/usr/bin/env python3
"""Edge réteg (Raspberry Pi): SQLite adatbázis + MQTT (Mosquitto) + REST API az appnak.

Telepítés:  sudo apt install python3-flask python3-paho-mqtt mosquitto
Futtatás:   python3 edge.py          (HTTP port: 5000, MQTT broker: localhost:1883)

MQTT témák (az ESP32 #1 és az edge között; a broker a Pi-n fut)
  termosztat/config  retained  edge -> ESP   a teljes program JSON-ja; az edge minden mentéskor és
                                             induláskor kiadja, az ESP csatlakozáskor azonnal megkapja
  termosztat/ingest            ESP -> edge   {"id":N,"readings":[...],"cycles":[...]}
  termosztat/ack               edge -> ESP   {"id":N,"readings":n,"cycles":m}  (az ESP ekkor törli a sorokat)
  termosztat/state             ESP -> edge   élő állapot 2 mp-enként (és új program után azonnal):
                                             {"ts","temp_c","hum_pct","setpoint_c","hyst_c","relay","mode","dht_ok","armed","prog","up"}
  termosztat/cmd               ESP#1 -> ESP#2 a relé parancs WiFi/MQTT útja (az ESP-NOW mellett); az edge csak közvetíti (broker)
  termosztat/relay             ESP#2 -> edge 2 mp-enként: {"on","fresh","src","now_ok","mqtt_ok","ch","up"}

UDP 5005: felderítés ("EDGEPI?" -> "EDGEPI"), hogy az ESP és az app megtalálja a Pi-t, ha változik a címe

REST (az Android appnak)
  GET  /api/config             -> heti program + hiszterézis
  PUT  /api/config             -> új program; 400 + {"error": "..."} ütközésnél; kiadja MQTT-n is
  GET  /api/readings?since=TS  -> mérések
  GET  /api/cycles?since=TS    -> fűtési ciklusok
  GET  /api/state              -> az ESP #1 élő állapota (utolsó termosztat/state), kora, az edge program-verziója,
                                  és a relé node (ESP #2) legutóbbi jelentése ("relay_node")
"""
import json
import os
import socket
import sqlite3
import threading
import time
from contextlib import closing

import paho.mqtt.client as mqtt
from flask import Flask, jsonify, request

# Beállítások: környezeti változókból (lásd a repository gyökerében a .env.example fájlt), alapértékekkel.
DB_FILE = os.environ.get("EDGE_DB_FILE", "edge.db")
PORT = int(os.environ.get("EDGE_PORT", "5000"))
DISCOVERY_PORT = int(os.environ.get("DISCOVERY_PORT", "5005"))   # UDP: az ESP és az app erre kérdezi meg, hol van az edge
MQTT_HOST = os.environ.get("MQTT_HOST", "localhost")
MQTT_PORT = int(os.environ.get("MQTT_PORT", "1883"))
T_CONFIG, T_INGEST, T_ACK = "termosztat/config", "termosztat/ingest", "termosztat/ack"
T_STATE, T_RELAY = "termosztat/state", "termosztat/relay"
STATE_FRESH_S = 8            # ennyi másodpercnél frissebb állapotot tekintünk élőnek
RETENTION_DAYS = int(os.environ.get("RETENTION_DAYS", "90"))   # ennél régebbi mérések törlése
DAYS = ["Hétfő", "Kedd", "Szerda", "Csütörtök", "Péntek", "Szombat", "Vasárnap"]

app = Flask(__name__)
_last_prune = 0.0
_state = None                # az ESP legutóbbi állapota (dict)
_state_rx = 0.0              # mikor érkezett (monotonic)
_relay = None                # a relé node (ESP #2) legutóbbi jelentése
_relay_rx = 0.0
_state_lock = threading.Lock()


def db():
    con = sqlite3.connect(DB_FILE, timeout=10)
    con.row_factory = sqlite3.Row
    return con


def init_db():
    with closing(db()) as con:
        con.executescript("""
            PRAGMA journal_mode=WAL;
            CREATE TABLE IF NOT EXISTS settings(
                id INTEGER PRIMARY KEY CHECK (id = 1),
                hysteresis_c REAL NOT NULL,
                default_setpoint_c REAL NOT NULL,
                version INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS schedule_slots(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                weekday INTEGER NOT NULL,
                start_min INTEGER NOT NULL,
                end_min INTEGER NOT NULL,
                setpoint_c REAL NOT NULL);
            CREATE TABLE IF NOT EXISTS readings(
                ts INTEGER PRIMARY KEY,
                temp_c REAL, hum_pct REAL, relay INTEGER, setpoint_c REAL);
            CREATE TABLE IF NOT EXISTS heating_cycles(
                start_ts INTEGER PRIMARY KEY,
                end_ts INTEGER, start_temp_c REAL, end_temp_c REAL, setpoint_c REAL);
            INSERT OR IGNORE INTO settings(id, hysteresis_c, default_setpoint_c, version)
                VALUES (1, 0.5, 18.0, 1);
        """)
        # régi adatbázis bővítése: manuális mód (mode = auto | manual) és a manuális célhőmérséklet
        cols = {r["name"] for r in con.execute("PRAGMA table_info(settings)")}
        if "mode" not in cols:
            con.execute("ALTER TABLE settings ADD COLUMN mode TEXT NOT NULL DEFAULT 'auto'")
        if "manual_setpoint_c" not in cols:
            con.execute("ALTER TABLE settings ADD COLUMN manual_setpoint_c REAL NOT NULL DEFAULT 20.0")
        con.commit()


def hhmm(m):
    return f"{m // 60:02d}:{m % 60:02d}"


def validate(data):
    """(config, None) vagy (None, hibaüzenet). Ugyanaz a szabály, mint az appban."""
    try:
        hyst = float(data["hysteresis_c"])
        default = float(data["default_setpoint_c"])
        slots_in = data["slots"]
        if not isinstance(slots_in, list):
            raise TypeError
    except (KeyError, TypeError, ValueError):
        return None, "Hiányzó vagy hibás mező."
    if not 0.2 <= hyst <= 2.0:
        return None, "A hiszterézis 0,2 és 2,0 °C között lehet."
    if not 5 <= default <= 30:
        return None, "Az alapértelmezett hőmérséklet 5 és 30 °C között lehet."
    mode = data.get("mode", "auto")
    if mode not in ("auto", "manual"):
        return None, "Hibás üzemmód (auto vagy manual lehet)."
    try:
        manual_sp = float(data.get("manual_setpoint_c", 20.0))
    except (TypeError, ValueError):
        return None, "Hibás manuális célhőmérséklet."
    if not 5 <= manual_sp <= 30:
        return None, "A manuális célhőmérséklet 5 és 30 °C között lehet."

    slots = []
    for s in slots_in:
        try:
            wd, a, b = int(s["weekday"]), int(s["start_min"]), int(s["end_min"])
            sp = float(s["setpoint_c"])
        except (KeyError, TypeError, ValueError):
            return None, "Hibás idősáv."
        if not 0 <= wd <= 6:
            return None, "Hibás nap."
        if not 0 <= a < b <= 1440:
            return None, f"{DAYS[wd]} {hhmm(a)}–{hhmm(b)}: a kezdésnek a vég előtt kell lennie."
        if not 5 <= sp <= 30:
            return None, f"{DAYS[wd]} {hhmm(a)}–{hhmm(b)}: a célhőmérséklet 5 és 30 °C között lehet."
        slots.append((wd, a, b, sp))

    for wd in range(7):
        day = sorted((x for x in slots if x[0] == wd), key=lambda x: x[1])
        for p, n in zip(day, day[1:]):
            if n[1] < p[2]:   # az érintkező sáv (vég == következő kezdés) rendben van
                return None, (f"{DAYS[wd]} {hhmm(p[1])}–{hhmm(p[2])} "
                              f"átfed a {hhmm(n[1])}–{hhmm(n[2])} sávval.")
    return {"hysteresis_c": hyst, "default_setpoint_c": default, "slots": slots,
            "mode": mode, "manual_setpoint_c": manual_sp}, None


def read_config(con):
    st = con.execute("SELECT * FROM settings WHERE id = 1").fetchone()
    slots = con.execute(
        "SELECT weekday, start_min, end_min, setpoint_c FROM schedule_slots "
        "ORDER BY weekday, start_min").fetchall()
    return {
        "version": st["version"],
        "hysteresis_c": st["hysteresis_c"],
        "default_setpoint_c": st["default_setpoint_c"],
        "mode": st["mode"],
        "manual_setpoint_c": st["manual_setpoint_c"],
        "slots": [{"weekday": r["weekday"], "start_min": r["start_min"],
                   "end_min": r["end_min"], "setpoint_c": r["setpoint_c"]} for r in slots],
    }


@app.get("/api/config")
def get_config():
    with closing(db()) as con:
        return jsonify(read_config(con))


@app.put("/api/config")
def put_config():
    cfg, err = validate(request.get_json(silent=True) or {})
    if err:
        return jsonify(error=err), 400
    with closing(db()) as con:
        con.execute("DELETE FROM schedule_slots")
        con.executemany(
            "INSERT INTO schedule_slots(weekday, start_min, end_min, setpoint_c) VALUES (?,?,?,?)",
            cfg["slots"])
        con.execute(
            "UPDATE settings SET hysteresis_c = ?, default_setpoint_c = ?, mode = ?, "
            "manual_setpoint_c = ?, version = version + 1 WHERE id = 1",
            (cfg["hysteresis_c"], cfg["default_setpoint_c"], cfg["mode"], cfg["manual_setpoint_c"]))
        con.commit()
        cfg = read_config(con)
    try:
        publish_config()
    except Exception as e:                 # MQTT hiba nem akadályozza a mentést; csatlakozáskor újra kimegy
        print("config publish hiba:", e)
    return jsonify(cfg)


def ingest_batch(data):
    """Mérések és ciklusok mentése; a duplikátumot a PRIMARY KEY (ts / start_ts) szűri."""
    global _last_prune
    n_read = n_cyc = 0
    with closing(db()) as con:
        for r in data.get("readings", []):
            try:
                before = con.total_changes
                con.execute(
                    "INSERT OR IGNORE INTO readings VALUES (?,?,?,?,?)",
                    (int(r["ts"]), float(r["temp_c"]), float(r.get("hum_pct", 0)),
                     int(r["relay"]), float(r["setpoint_c"])))
                n_read += con.total_changes - before
            except (KeyError, TypeError, ValueError):
                continue
        for c in data.get("cycles", []):
            try:
                before = con.total_changes
                con.execute(
                    "INSERT OR IGNORE INTO heating_cycles VALUES (?,?,?,?,?)",
                    (int(c["start_ts"]), int(c["end_ts"]), float(c["start_temp_c"]),
                     float(c["end_temp_c"]), float(c["setpoint_c"])))
                n_cyc += con.total_changes - before
            except (KeyError, TypeError, ValueError):
                continue
        if time.time() - _last_prune > 3600:
            _last_prune = time.time()
            limit = int(time.time()) - RETENTION_DAYS * 86400
            con.execute("DELETE FROM readings WHERE ts < ?", (limit,))
            con.execute("DELETE FROM heating_cycles WHERE start_ts < ?", (limit,))
        con.commit()
    return n_read, n_cyc


# ---------- MQTT ----------
def new_client():
    try:                                   # paho-mqtt 2.x
        return mqtt.Client(mqtt.CallbackAPIVersion.VERSION1)
    except AttributeError:                 # paho-mqtt 1.x
        return mqtt.Client()


mq = new_client()


def publish_config():
    with closing(db()) as con:
        cfg = read_config(con)
    mq.publish(T_CONFIG, json.dumps(cfg), qos=1, retain=True)


def on_connect(client, userdata, flags, rc):
    if rc == 0:
        client.subscribe(T_INGEST, qos=1)
        client.subscribe(T_STATE, qos=0)
        client.subscribe(T_RELAY, qos=0)
        publish_config()          # retained: az ESP csatlakozáskor azonnal megkapja


def on_message(client, userdata, msg):
    global _state, _state_rx, _relay, _relay_rx
    if msg.topic in (T_STATE, T_RELAY):
        try:
            st = json.loads(msg.payload)
            if isinstance(st, dict):
                with _state_lock:
                    if msg.topic == T_STATE:
                        _state, _state_rx = st, time.monotonic()
                    else:
                        _relay, _relay_rx = st, time.monotonic()
        except Exception as e:
            print("state hiba:", e)
        return
    try:
        data = json.loads(msg.payload)
        n_read, n_cyc = ingest_batch(data)
        # nyugta csak sikeres mentés után: az ESP ekkor törli a sorokat a pufferéből
        client.publish(T_ACK, json.dumps({"id": data.get("id", 0),
                                          "readings": n_read, "cycles": n_cyc}), qos=1)
    except Exception as e:                 # hibás csomag: nyugta nélkül marad, az ESP újraküldi
        print("ingest hiba:", e)


def discovery_loop():
    """"EDGEPI?" broadcastra "EDGEPI" a válasz; a küldő a válasz forráscíméből tudja meg a Pi IP-jét.
    Ez kell, mert a telefon hotspotja DHCP-vel osztja a címeket, és a Pi címe változhat."""
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    sock.bind(("", DISCOVERY_PORT))
    while True:
        data, addr = sock.recvfrom(64)
        if data.strip() == b"EDGEPI?":
            sock.sendto(b"EDGEPI", addr)


def start_mqtt():
    mq.on_connect = on_connect
    mq.on_message = on_message
    mq.reconnect_delay_set(min_delay=1, max_delay=30)
    mq.connect_async(MQTT_HOST, MQTT_PORT, keepalive=30)
    mq.loop_start()


def _limit():
    try:
        return max(1, min(int(request.args.get("limit", 5000)), 20000))
    except ValueError:
        return 5000


def _since():
    try:
        return int(request.args.get("since", 0))
    except ValueError:
        return 0


@app.get("/api/state")
def get_state():
    """Az ESP élő állapota. esp_online: friss (<= STATE_FRESH_S mp) állapot érkezett az MQTT-n."""
    with _state_lock:
        st, rx = _state, _state_rx
        rl, rl_rx = _relay, _relay_rx
    with closing(db()) as con:
        ver = con.execute("SELECT version FROM settings WHERE id = 1").fetchone()[0]
    age = round(time.monotonic() - rx, 1) if st is not None else None
    rl_age = round(time.monotonic() - rl_rx, 1) if rl is not None else None
    return jsonify(state=st, age_s=age,
                   esp_online=bool(st is not None and age <= STATE_FRESH_S),
                   edge_version=ver,
                   relay_node=dict(state=rl, age_s=rl_age,
                                   online=bool(rl is not None and rl_age <= STATE_FRESH_S)))


@app.get("/api/readings")
def get_readings():
    with closing(db()) as con:
        rows = con.execute(
            "SELECT ts, temp_c, hum_pct, relay, setpoint_c FROM readings "
            "WHERE ts > ? ORDER BY ts LIMIT ?", (_since(), _limit())).fetchall()
    return jsonify(readings=[dict(r) for r in rows])


@app.get("/api/cycles")
def get_cycles():
    with closing(db()) as con:
        rows = con.execute(
            "SELECT start_ts, end_ts, start_temp_c, end_temp_c, setpoint_c FROM heating_cycles "
            "WHERE start_ts > ? ORDER BY start_ts LIMIT ?", (_since(), _limit())).fetchall()
    return jsonify(cycles=[dict(r) for r in rows])


if __name__ == "__main__":
    init_db()
    threading.Thread(target=discovery_loop, daemon=True).start()
    start_mqtt()
    app.run(host="0.0.0.0", port=PORT, threaded=True)
