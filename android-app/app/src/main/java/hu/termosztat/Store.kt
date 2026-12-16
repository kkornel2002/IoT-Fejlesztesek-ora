package hu.termosztat

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** A tablet saját SQLite adatbázisa: a teljes előzmény + a program helyi példánya. */
class Store(ctx: Context) : SQLiteOpenHelper(ctx, "termosztat.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE readings(ts INTEGER PRIMARY KEY, temp REAL, hum REAL, relay INTEGER, sp REAL)")
        db.execSQL("CREATE TABLE cycles(start_ts INTEGER PRIMARY KEY, end_ts INTEGER, start_temp REAL, end_temp REAL, sp REAL)")
        db.execSQL("CREATE TABLE kv(k TEXT PRIMARY KEY, v TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun kvGet(k: String): String? =
        readableDatabase.rawQuery("SELECT v FROM kv WHERE k = ?", arrayOf(k)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun kvPut(k: String, v: String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO kv(k, v) VALUES (?, ?)", arrayOf<Any>(k, v))
    }

    fun maxReadingTs(): Long =
        readableDatabase.rawQuery("SELECT COALESCE(MAX(ts), 0) FROM readings", null).use {
            it.moveToFirst(); it.getLong(0)
        }

    fun maxCycleTs(): Long =
        readableDatabase.rawQuery("SELECT COALESCE(MAX(start_ts), 0) FROM cycles", null).use {
            it.moveToFirst(); it.getLong(0)
        }

    fun insertReadings(list: List<Reading>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in list) {
                db.execSQL(
                    "INSERT OR IGNORE INTO readings VALUES (?,?,?,?,?)",
                    arrayOf<Any>(r.ts, r.temp, r.hum, if (r.relay) 1 else 0, r.setpoint)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun insertCycles(list: List<Cycle>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (c in list) {
                db.execSQL(
                    "INSERT OR IGNORE INTO cycles VALUES (?,?,?,?,?)",
                    arrayOf<Any>(c.startTs, c.endTs, c.startTemp, c.endTemp, c.setpoint)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun readingsSince(ts: Long): List<Reading> {
        val out = ArrayList<Reading>()
        readableDatabase.rawQuery(
            "SELECT ts, temp, hum, relay, sp FROM readings WHERE ts >= ? ORDER BY ts",
            arrayOf(ts.toString())
        ).use {
            while (it.moveToNext()) {
                out.add(Reading(it.getLong(0), it.getDouble(1), it.getDouble(2), it.getInt(3) != 0, it.getDouble(4)))
            }
        }
        return out
    }

    fun recentCycles(n: Int): List<Cycle> {
        val out = ArrayList<Cycle>()
        readableDatabase.rawQuery(
            "SELECT start_ts, end_ts, start_temp, end_temp, sp FROM cycles ORDER BY start_ts DESC LIMIT ?",
            arrayOf(n.toString())
        ).use {
            while (it.moveToNext()) {
                out.add(Cycle(it.getLong(0), it.getLong(1), it.getDouble(2), it.getDouble(3), it.getDouble(4)))
            }
        }
        return out
    }
}
