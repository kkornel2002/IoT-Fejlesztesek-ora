package hu.termosztat

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repo.get(app)

    var saved by mutableStateOf(repo.loadConfig())      // az utolsó mentett program
    var draft by mutableStateOf(saved)                  // szerkesztés alatt álló program
    var draftEpoch by mutableIntStateOf(0)              // növekszik, ha a szerkesztést elvetjük
    var pending by mutableStateOf(repo.isPending())     // mentve, de az edge még nem kapta meg
    var online by mutableStateOf<Boolean?>(null)
    var status by mutableStateOf("Még nem volt szinkron")
    var syncing by mutableStateOf(false)
    var readings by mutableStateOf<List<Reading>>(emptyList())
    var cycles by mutableStateOf<List<Cycle>>(emptyList())
    var edgeAddr by mutableStateOf(repo.edgeAddr())

    /** Az ESP élő állapota az edge-en át (2 mp-enként frissül, amíg az app előtérben van). null: nincs elérhető edge. */
    var live by mutableStateOf<LiveState?>(null)

    @Volatile private var foreground = true
    @Volatile private var pollingLive = false
    private var lastVersionSync = 0L

    init {
        // Amíg az app nyitva van, 30 mp-enként szinkronizál (program, mérések, ciklusok).
        viewModelScope.launch {
            while (true) {
                runSync()
                delay(30_000)
            }
        }
        // Élő állapot: 2 mp-enként az ESP aktuális értékei és az általa átvett programverzió.
        viewModelScope.launch {
            while (true) {
                if (foreground) pollLive()
                delay(2_000)
            }
        }
    }

    /** A MainActivity jelzi, hogy az app előtérben van-e (háttérben nem pörgetjük a hálózatot). */
    fun setForeground(fg: Boolean) {
        foreground = fg
        if (fg) viewModelScope.launch { pollLive() }
    }

    private suspend fun pollLive() {
        if (!foreground || pollingLive) return
        pollingLive = true
        try {
            val s = withContext(Dispatchers.IO) { repo.api.getState() }
            live = s
            if (online != true) online = true
            // Ha az edge programja más, mint amit az app ismer (másik eszközről, parancssorból módosították),
            // azonnal lekérjük, nem várjuk meg a 30 mp-es szinkront. Legfeljebb 10 mp-enként.
            val now = System.currentTimeMillis()
            if (!pending && !syncing && s.edgeVersion != 0 && s.edgeVersion != saved.version && now - lastVersionSync > 10_000) {
                lastVersionSync = now
                runSync()
            }
        } catch (_: Exception) {
            live = null
        } finally {
            pollingLive = false
        }
    }

    fun syncNow() {
        viewModelScope.launch { runSync() }
    }

    private suspend fun runSync() {
        if (syncing) return
        syncing = true
        try {
            val r = withContext(Dispatchers.IO) { repo.sync() }
            online = r.online
            status = r.message
            val weekAgo = System.currentTimeMillis() / 1000 - 7 * 86400
            val loaded = withContext(Dispatchers.IO) {
                Triple(repo.loadConfig(), repo.store.readingsSince(weekAgo), repo.store.recentCycles(30))
            }
            val old = saved
            saved = loaded.first
            if (draft == old) draft = saved       // csak akkor írjuk felül, ha nincs szerkesztés
            readings = loaded.second
            cycles = loaded.third
            pending = withContext(Dispatchers.IO) { repo.isPending() }
        } finally {
            syncing = false
        }
    }

    /** Hibaüzenetet ad vissza, ha a program nem menthető (pl. átfedő sávok). */
    fun save(): String? {
        val err = validateConfig(draft)
        if (err != null) return err
        repo.saveLocal(draft)
        saved = draft
        pending = true
        syncNow()
        return null
    }

    fun discard() {
        draft = saved
        draftEpoch++
    }

    /** Az edge keresése UDP-vel (a Beállítások gombja). Megtalálás után a cím mentődik és szinkron indul. */
    fun findEdge() {
        viewModelScope.launch {
            status = "Edge keresése a hálózaton…"
            val found = withContext(Dispatchers.IO) { Discovery.find() }
            if (found != null) {
                repo.setEdgeAddr(found)
                edgeAddr = found
                runSync()
            } else {
                status = "Nem válaszolt edge a hálózaton (UDP 5005). Ugyanazon a hotspoton van a tablet és a Pi?"
            }
        }
    }

    fun updateEdge(addr: String) {
        repo.setEdgeAddr(addr)
        edgeAddr = addr.trim()
        syncNow()
    }
}
