-- Az edge (Raspberry Pi) SQLite adatbázisának teljes sémája (edge/src/edge.py init_db() ugyanezt hozza létre).
-- Kézi létrehozás:  sqlite3 edge.db < database/schema.sql   (az edge.py induláskor magától is létrehozza)
PRAGMA journal_mode=WAL;

-- Egyetlen sor: a termosztát beállításai. A "version" minden mentésnél nő; az ESP és az app ebből tudja, hogy újat kell letölteni.
CREATE TABLE IF NOT EXISTS settings(
    id                 INTEGER PRIMARY KEY CHECK (id = 1),
    hysteresis_c       REAL NOT NULL,                 -- hiszterézis (0.2 .. 2.0 °C)
    default_setpoint_c REAL NOT NULL,                 -- célhőmérséklet a programsávokon kívül (5 .. 30 °C)
    version            INTEGER NOT NULL,
    mode               TEXT NOT NULL DEFAULT 'auto',  -- 'auto' (heti program) | 'manual'
    manual_setpoint_c  REAL NOT NULL DEFAULT 20.0     -- célhőmérséklet manuális módban
);

-- Heti program: egy sor = egy idősáv egy napra (weekday: 0 = hétfő .. 6 = vasárnap; percek 0..1440 között).
CREATE TABLE IF NOT EXISTS schedule_slots(
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    weekday    INTEGER NOT NULL,
    start_min  INTEGER NOT NULL,
    end_min    INTEGER NOT NULL,
    setpoint_c REAL NOT NULL
);

-- Mérések (ts: unix idő másodpercben). A PRIMARY KEY gondoskodik róla, hogy az újraküldött mérés ne kerüljön be kétszer.
CREATE TABLE IF NOT EXISTS readings(
    ts         INTEGER PRIMARY KEY,
    temp_c     REAL,
    hum_pct    REAL,
    relay      INTEGER,
    setpoint_c REAL
);

-- Fűtési ciklusok (relé BE -> KI).
CREATE TABLE IF NOT EXISTS heating_cycles(
    start_ts      INTEGER PRIMARY KEY,
    end_ts        INTEGER,
    start_temp_c  REAL,
    end_temp_c    REAL,
    setpoint_c    REAL
);

INSERT OR IGNORE INTO settings(id, hysteresis_c, default_setpoint_c, version) VALUES (1, 0.5, 18.0, 1);
