-- 001: manuális mód. Régi (mode / manual_setpoint_c oszlop nélküli) adatbázison kell lefuttatni.
-- Az edge.py induláskor ezt automatikusan elvégzi (lásd: init_db), kézzel csak akkor kell, ha az edge.py nélkül frissítesz.
-- Ha az oszlop már létezik, az ALTER TABLE hibát ad: ez ártalmatlan, hagyd figyelmen kívül.
ALTER TABLE settings ADD COLUMN mode TEXT NOT NULL DEFAULT 'auto';
ALTER TABLE settings ADD COLUMN manual_setpoint_c REAL NOT NULL DEFAULT 20.0;
