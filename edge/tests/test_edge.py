"""Az edge (edge/src/edge.py) automatizált tesztjei: REST API, adatbázis, MQTT-üzenetkezelés.

Futtatás (a repository gyökeréből):   python3 -m unittest discover -s edge/tests -v
Nem kell hozzá MQTT broker és hardver: az MQTT klienst a teszt cseréli le egy egyszerű mintára,
az adatbázis pedig egy ideiglenes fájlba kerül.
"""
import json
import os
import sqlite3
import sys
import tempfile
import time
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "src"))
_TMP = tempfile.mkdtemp(prefix="edge-test-")
os.environ["EDGE_DB_FILE"] = os.path.join(_TMP, "edge.db")

try:
    import paho.mqtt.client  # noqa: F401
except ImportError:         # a teszthez nem kell a paho-mqtt: ha nincs telepítve, üres helyettesítőt használunk
    import types
    _paho, _mqtt, _client = types.ModuleType("paho"), types.ModuleType("paho.mqtt"), types.ModuleType("paho.mqtt.client")
    _client.Client = type("Client", (), {"__init__": lambda self, *a, **k: None})
    _client.CallbackAPIVersion = type("CallbackAPIVersion", (), {"VERSION1": 1})
    _paho.mqtt, _mqtt.client = _mqtt, _client
    sys.modules.update({"paho": _paho, "paho.mqtt": _mqtt, "paho.mqtt.client": _client})

import edge  # noqa: E402


class FakeMqtt:
    """Az edge MQTT kliensének helyettesítője: csak eltárolja a kiadott üzeneteket."""

    def __init__(self):
        self.published = []

    def publish(self, topic, payload=None, qos=0, retain=False):
        self.published.append((topic, payload, qos, retain))

    def last(self, topic):
        for t, p, q, r in reversed(self.published):
            if t == topic:
                return json.loads(p), q, r
        return None


class Msg:
    def __init__(self, topic, payload):
        self.topic = topic
        self.payload = payload if isinstance(payload, bytes) else json.dumps(payload).encode()


def fresh_db():
    if os.path.exists(edge.DB_FILE):
        os.remove(edge.DB_FILE)
    for ext in ("-wal", "-shm"):
        if os.path.exists(edge.DB_FILE + ext):
            os.remove(edge.DB_FILE + ext)
    edge.init_db()


BASE_CFG = {"hysteresis_c": 0.5, "default_setpoint_c": 18, "slots": [], "mode": "auto", "manual_setpoint_c": 20}


class EdgeTest(unittest.TestCase):
    def setUp(self):
        fresh_db()
        edge._state = edge._relay = None
        edge._state_rx = edge._relay_rx = 0.0
        edge._last_prune = time.time()
        self.mq = FakeMqtt()
        edge.mq = self.mq
        self.c = edge.app.test_client()

    # ---- adatbázis ----
    def test_01_init_is_idempotent_and_has_defaults(self):
        for _ in range(3):
            edge.init_db()
        cfg = self.c.get("/api/config").get_json()
        self.assertEqual(cfg["version"], 1)
        self.assertEqual(cfg["mode"], "auto")
        self.assertEqual(cfg["slots"], [])

    def test_02_old_schema_is_migrated_without_data_loss(self):
        os.remove(edge.DB_FILE)
        con = sqlite3.connect(edge.DB_FILE)
        con.executescript("""
            CREATE TABLE settings(id INTEGER PRIMARY KEY CHECK (id = 1), hysteresis_c REAL NOT NULL,
                default_setpoint_c REAL NOT NULL, version INTEGER NOT NULL);
            INSERT INTO settings VALUES (1, 0.7, 19.5, 5);""")
        con.commit()
        con.close()
        edge.init_db()
        edge.init_db()          # újraindítás: ennek korábban összeomlás volt a hibája (T-EDGE regresszió)
        cfg = self.c.get("/api/config").get_json()
        self.assertEqual((cfg["version"], cfg["hysteresis_c"], cfg["default_setpoint_c"]), (5, 0.7, 19.5))
        self.assertEqual((cfg["mode"], cfg["manual_setpoint_c"]), ("auto", 20.0))

    # ---- program (config) ----
    def test_03_put_get_roundtrip_increments_version_and_publishes_retained(self):
        body = dict(BASE_CFG, mode="manual", manual_setpoint_c=22.5,
                    slots=[{"weekday": 0, "start_min": 480, "end_min": 1020, "setpoint_c": 21}])
        r = self.c.put("/api/config", json=body)
        self.assertEqual(r.status_code, 200)
        self.assertEqual(r.get_json()["version"], 2)
        got = self.c.get("/api/config").get_json()
        self.assertEqual((got["mode"], got["manual_setpoint_c"], len(got["slots"])), ("manual", 22.5, 1))
        cfg, qos, retain = self.mq.last(edge.T_CONFIG)
        self.assertTrue(retain)
        self.assertEqual(qos, 1)
        self.assertEqual(cfg["version"], 2)

    def test_04_validation_rejects_bad_programs(self):
        slot = lambda a, b, sp=21, wd=0: {"weekday": wd, "start_min": a, "end_min": b, "setpoint_c": sp}  # noqa: E731
        bad = {
            "átfedő sávok": dict(BASE_CFG, slots=[slot(480, 720), slot(600, 900)]),
            "vég a kezdés előtt": dict(BASE_CFG, slots=[slot(900, 600)]),
            "vég 1440 felett": dict(BASE_CFG, slots=[slot(0, 1500)]),
            "cél túl magas": dict(BASE_CFG, slots=[slot(0, 60, 35)]),
            "hiszterézis túl nagy": dict(BASE_CFG, hysteresis_c=5),
            "alapérték túl alacsony": dict(BASE_CFG, default_setpoint_c=2),
            "hibás mód": dict(BASE_CFG, mode="turbo"),
            "hibás nap": dict(BASE_CFG, slots=[slot(0, 60, 21, 9)]),
        }
        for name, body in bad.items():
            r = self.c.put("/api/config", json=body)
            self.assertEqual(r.status_code, 400, name)
            self.assertIn("error", r.get_json(), name)
        self.assertEqual(self.c.get("/api/config").get_json()["version"], 1)   # nem lett mentve semmi

    def test_05_adjacent_slots_are_allowed(self):
        slots = [{"weekday": 4, "start_min": 1320, "end_min": 1440, "setpoint_c": 21},
                 {"weekday": 5, "start_min": 0, "end_min": 1440, "setpoint_c": 21},
                 {"weekday": 5, "start_min": 0, "end_min": 0 + 1, "setpoint_c": 21}][:2]
        self.assertEqual(self.c.put("/api/config", json=dict(BASE_CFG, slots=slots)).status_code, 200)

    def test_06_config_survives_restart(self):
        self.c.put("/api/config", json=dict(BASE_CFG, default_setpoint_c=16.5))
        edge.init_db()          # az edge újraindulása: init_db újra lefut ugyanazon az adatbázison
        self.assertEqual(self.c.get("/api/config").get_json()["default_setpoint_c"], 16.5)

    # ---- mérések: ESP -> edge ----
    def _ingest(self, payload):
        edge.on_message(self.mq, None, Msg(edge.T_INGEST, payload))

    def test_07_ingest_stores_and_acknowledges(self):
        now = int(time.time())
        self._ingest({"id": 7, "readings": [{"ts": now, "temp_c": 20.5, "hum_pct": 40, "relay": 1, "setpoint_c": 21}],
                      "cycles": [{"start_ts": now - 600, "end_ts": now, "start_temp_c": 19, "end_temp_c": 21, "setpoint_c": 21}]})
        ack, qos, _ = self.mq.last(edge.T_ACK)
        self.assertEqual(ack, {"id": 7, "readings": 1, "cycles": 1})
        self.assertEqual(len(self.c.get("/api/readings?since=0").get_json()["readings"]), 1)
        self.assertEqual(len(self.c.get("/api/cycles?since=0").get_json()["cycles"]), 1)

    def test_08_duplicate_batch_is_not_stored_twice(self):
        now = int(time.time())
        pkt = {"id": 1, "readings": [{"ts": now, "temp_c": 20, "hum_pct": 40, "relay": 0, "setpoint_c": 21}], "cycles": []}
        self._ingest(pkt)
        pkt["id"] = 2           # az ESP újraküldte (nyugta elveszett): ugyanaz a mérés
        self._ingest(pkt)
        self.assertEqual(self.mq.last(edge.T_ACK)[0], {"id": 2, "readings": 0, "cycles": 0})
        self.assertEqual(len(self.c.get("/api/readings?since=0").get_json()["readings"]), 1)

    def test_09_malformed_input_is_skipped_or_not_acknowledged(self):
        now = int(time.time())
        self._ingest({"id": 3, "readings": [{"ts": now}, {"ts": "x", "temp_c": 1, "relay": 0, "setpoint_c": 1},
                                            {"ts": now + 1, "temp_c": 20, "relay": 0, "setpoint_c": 21}], "cycles": []})
        self.assertEqual(self.mq.last(edge.T_ACK)[0]["readings"], 1)        # csak a hibátlan sor került be
        n = len(self.mq.published)
        edge.on_message(self.mq, None, Msg(edge.T_INGEST, b"nem json"))
        edge.on_message(self.mq, None, Msg(edge.T_INGEST, b"[1, 2, 3]"))
        self.assertEqual(len(self.mq.published), n)                          # hibás csomagra nincs nyugta

    def test_10_out_of_order_arrival_is_returned_sorted_and_since_filters(self):
        now = int(time.time())
        mk = lambda ts: {"ts": ts, "temp_c": 20, "hum_pct": 40, "relay": 0, "setpoint_c": 21}  # noqa: E731
        self._ingest({"id": 1, "readings": [mk(now + 120), mk(now)], "cycles": []})
        self._ingest({"id": 2, "readings": [mk(now + 60)], "cycles": []})
        ts = [r["ts"] for r in self.c.get("/api/readings?since=0").get_json()["readings"]]
        self.assertEqual(ts, [now, now + 60, now + 120])
        ts = [r["ts"] for r in self.c.get(f"/api/readings?since={now + 60}").get_json()["readings"]]
        self.assertEqual(ts, [now + 120])

    def test_11_old_readings_are_pruned(self):
        edge._last_prune = 0.0
        now = int(time.time())
        old = now - (edge.RETENTION_DAYS + 1) * 86400
        mk = lambda ts: {"ts": ts, "temp_c": 20, "hum_pct": 40, "relay": 0, "setpoint_c": 21}  # noqa: E731
        self._ingest({"id": 1, "readings": [mk(old), mk(now)], "cycles": []})
        ts = [r["ts"] for r in self.c.get("/api/readings?since=0").get_json()["readings"]]
        self.assertEqual(ts, [now])

    # ---- élő állapot ----
    def test_12_live_state_and_relay_node_report(self):
        r = self.c.get("/api/state").get_json()
        self.assertFalse(r["esp_online"])
        self.assertFalse(r["relay_node"]["online"])
        edge.on_message(self.mq, None, Msg(edge.T_STATE, {"temp_c": 20.5, "setpoint_c": 21, "relay": 1, "prog": 1}))
        edge.on_message(self.mq, None, Msg(edge.T_RELAY, {"on": 1, "fresh": 1, "src": "mqtt", "now_ok": 0, "mqtt_ok": 1}))
        r = self.c.get("/api/state").get_json()
        self.assertTrue(r["esp_online"])
        self.assertEqual(r["state"]["temp_c"], 20.5)
        self.assertEqual(r["relay_node"]["state"]["src"], "mqtt")
        self.assertTrue(r["relay_node"]["online"])
        self.assertEqual(r["edge_version"], 1)

    def test_13_stale_state_goes_offline_and_garbage_is_ignored(self):
        edge.on_message(self.mq, None, Msg(edge.T_STATE, {"temp_c": 20.5}))
        edge.on_message(self.mq, None, Msg(edge.T_STATE, b"szemet-nem-json"))
        self.assertEqual(self.c.get("/api/state").get_json()["state"]["temp_c"], 20.5)
        edge._state_rx -= 60
        r = self.c.get("/api/state").get_json()
        self.assertFalse(r["esp_online"])
        self.assertGreaterEqual(r["age_s"], 60)

    # ---- hibás és jogosulatlan hívások ----
    def test_14_non_json_or_empty_body_is_rejected(self):
        for kw in ({"data": "ez nem json", "content_type": "text/plain"}, {"data": "", "content_type": "application/json"},
                   {"json": ["nem", "objektum"]}):
            r = self.c.put("/api/config", **kw)
            self.assertEqual(r.status_code, 400, kw)
        self.assertEqual(self.c.get("/api/config").get_json()["version"], 1)

    def test_15_KNOWN_LIMITATION_api_has_no_authentication(self):
        """Dokumentált korlát (docs/security/security.md): az API nem kér hitelesítést, ezért a
        jogosulatlan (azonosító nélküli) módosítás SIKERÜL. A teszt ezt a jelenlegi viselkedést rögzíti;
        ha az API később hitelesítést kap, ennek a tesztnek 401/403-at kell várnia."""
        r = self.c.put("/api/config", json=dict(BASE_CFG, default_setpoint_c=29))
        self.assertEqual(r.status_code, 200)


if __name__ == "__main__":
    unittest.main()
