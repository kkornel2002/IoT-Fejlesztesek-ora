package hu.termosztat

import android.content.Context
import org.json.JSONObject

data class SyncResult(val online: Boolean, val message: String)

/**
 * Az app "szerver" logikája: saját SQLite + szinkron az edge-dzsel.
 *  - Mentéskor a program "függőben" jelölést kap; a sync() elküldi az edge-nek (PUT /api/config).
 *    Ha az edge nem elérhető, a jelölés marad, és a következő sync (app vagy háttérmunka) újrapróbálja.
 *  - Az adatokat (mérések, fűtési ciklusok) a legutóbbi időbélyeg óta kéri le az edge-ről.
 */
class Repo private constructor(ctx: Context) {
    val store = Store(ctx.applicationContext)
    val api = Api { edgeAddr() }

    fun edgeAddr(): String = store.kvGet("edge") ?: "192.168.43.1:5000"
    fun setEdgeAddr(a: String) = store.kvPut("edge", a.trim())

    fun loadConfig(): Config =
        store.kvGet("config")?.let { runCatching { configFromJson(JSONObject(it)) }.getOrNull() } ?: Config()

    fun isPending(): Boolean = store.kvGet("pending") == "1"

    /** Helyi mentés, az edge-nek még el kell küldeni. */
    fun saveLocal(c: Config) {
        store.kvPut("config", c.toJson(includeVersion = true).toString())
        store.kvPut("pending", "1")
    }

    private fun adopt(c: Config) {
        store.kvPut("config", c.toJson(includeVersion = true).toString())
        store.kvPut("pending", "0")
    }

    /** Ha az edge nem válaszol, megkeresi a hotspoton (a Pi címe változhat), és újrapróbálja. */
    @Synchronized
    fun sync(): SyncResult {
        val r = syncOnce()
        if (r.online) return r
        val found = Discovery.find() ?: return r
        if (found == edgeAddr()) return r
        setEdgeAddr(found)
        return syncOnce()
    }

    private fun syncOnce(): SyncResult {
        try {
            var note = "Szinkron rendben"
            if (isPending()) {
                try {
                    adopt(api.putConfig(loadConfig()))
                    note = "A program elküldve az edge-nek"
                } catch (e: ApiError) {
                    if (!e.rejected) throw e
                    // Az edge elutasította: az ő programja marad érvényben.
                    adopt(api.getConfig())
                    pull()
                    return SyncResult(true, "Az edge elutasította: ${e.message}")
                }
            } else {
                // Nincs függő változás: az edge programja az érvényes. Első indításkor, vagy ha az edge
                // programja közben megváltozott (másik eszköz, parancssor), átvesszük.
                val remote = api.getConfig()
                if (store.kvGet("config") == null || remote.version != loadConfig().version) adopt(remote)
            }
            pull()
            return SyncResult(true, note)
        } catch (e: Exception) {
            val base = if (isPending()) "Az edge nem érhető el, a változás függőben" else "Az edge nem érhető el"
            // a pontos ok (cím + hiba) is látszik, hogy könnyebb legyen a hibakeresés
            return SyncResult(false, "$base [${edgeAddr()}: ${e.javaClass.simpleName}: ${e.message}]")
        }
    }

    private fun pull() {
        while (true) {
            val list = api.getReadings(store.maxReadingTs())
            store.insertReadings(list)
            if (list.size < Api.PAGE) break
        }
        while (true) {
            val list = api.getCycles(store.maxCycleTs())
            store.insertCycles(list)
            if (list.size < Api.PAGE) break
        }
    }

    companion object {
        @Volatile private var inst: Repo? = null
        fun get(ctx: Context): Repo =
            inst ?: synchronized(this) { inst ?: Repo(ctx).also { inst = it } }
    }
}
