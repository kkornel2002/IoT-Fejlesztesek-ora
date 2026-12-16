-- Mintaadat a kipróbáláshoz (hardver nélkül is): sqlite3 edge.db < database/schema.sql ; sqlite3 edge.db < database/sample-data/sample.sql
-- Hétköznap reggel és este 21 °C, hétvégén egész nap 20 °C, néhány mérés és egy fűtési ciklus (a timestampek kitalált értékek).
UPDATE settings SET hysteresis_c = 0.5, default_setpoint_c = 17.0, version = version + 1, mode = 'auto' WHERE id = 1;
DELETE FROM schedule_slots;
INSERT INTO schedule_slots(weekday, start_min, end_min, setpoint_c) VALUES
 (0, 360, 480, 21), (0, 960, 1320, 21),
 (1, 360, 480, 21), (1, 960, 1320, 21),
 (2, 360, 480, 21), (2, 960, 1320, 21),
 (3, 360, 480, 21), (3, 960, 1320, 21),
 (4, 360, 480, 21), (4, 960, 1320, 21),
 (5, 480, 1380, 20), (6, 480, 1380, 20);
INSERT OR IGNORE INTO readings(ts, temp_c, hum_pct, relay, setpoint_c) VALUES
 (1767225600, 19.8, 45, 1, 21), (1767225660, 20.0, 45, 1, 21), (1767225720, 20.3, 44, 1, 21),
 (1767225780, 20.6, 44, 1, 21), (1767225840, 21.1, 44, 0, 21), (1767225900, 21.0, 44, 0, 21);
INSERT OR IGNORE INTO heating_cycles(start_ts, end_ts, start_temp_c, end_temp_c, setpoint_c) VALUES
 (1767225600, 1767225840, 19.8, 21.1, 21);
