package hu.termosztat

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** rejected = true: az edge elérhető volt, de a programot elutasította (400). */
class ApiError(message: String, val rejected: Boolean) : Exception(message)

/** Az edge (Raspberry Pi) REST API-ja. Mindig az app kezdeményezi a kapcsolatot. */
class Api(private val baseAddr: () -> String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private fun url(path: String): String {
        val a = baseAddr().trim().removePrefix("http://").trimEnd('/')
        return "http://$a$path"
    }

    private fun get(path: String): JSONObject {
        val req = Request.Builder().url(url(path)).build()
        client.newCall(req).execute().use {
            if (!it.isSuccessful) throw ApiError("HTTP ${it.code}", false)
            return JSONObject(it.body!!.string())
        }
    }

    fun getConfig(): Config = configFromJson(get("/api/config"))

    /** Elküldi az új programot. Ütközésnél ApiError(rejected = true), az edge hibaüzenetével. */
    fun putConfig(c: Config): Config {
        val body = c.toJson().toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url(url("/api/config")).put(body).build()
        client.newCall(req).execute().use {
            val txt = it.body?.string() ?: ""
            if (it.code == 400) {
                val msg = runCatching { JSONObject(txt).optString("error", "Elutasítva") }.getOrDefault("Elutasítva")
                throw ApiError(msg, true)
            }
            if (!it.isSuccessful) throw ApiError("HTTP ${it.code}", false)
            return configFromJson(JSONObject(txt))
        }
    }

    /** Az ESP élő állapota. Ha az edge még nem kapott állapotot, a mezők alapértékűek és espOnline = false. */
    fun getState(): LiveState {
        val o = get("/api/state")
        val st = o.optJSONObject("state")
        val rn = o.optJSONObject("relay_node")
        val rs = rn?.optJSONObject("state")
        val age = if (o.isNull("age_s")) 9999.0 else o.optDouble("age_s", 9999.0)
        return LiveState(
            tempC = if (st == null || st.isNull("temp_c")) null else st.optDouble("temp_c"),
            humPct = st?.optDouble("hum_pct", 0.0) ?: 0.0,
            setpointC = st?.optDouble("setpoint_c", 0.0) ?: 0.0,
            hystC = st?.optDouble("hyst_c", 0.5) ?: 0.5,
            relay = (st?.optInt("relay", 0) ?: 0) != 0,
            manual = st?.optString("mode", "auto") == "manual",
            dhtOk = (st?.optInt("dht_ok", 0) ?: 0) != 0,
            armed = (st?.optInt("armed", 0) ?: 0) != 0,
            prog = st?.optInt("prog", 0) ?: 0,
            edgeVersion = o.optInt("edge_version", 0),
            ageS = age,
            espOnline = st != null && o.optBoolean("esp_online", false),
            relayNodeOnline = rn?.optBoolean("online", false) ?: false,
            relayNodeOn = (rs?.optInt("on", 0) ?: 0) != 0,
            relayNodeSrc = rs?.optString("src", "-") ?: "-",
            relayNodeNowOk = (rs?.optInt("now_ok", 0) ?: 0) != 0,
            relayNodeMqttOk = (rs?.optInt("mqtt_ok", 0) ?: 0) != 0
        )
    }

    fun getReadings(since: Long): List<Reading> {
        val arr = get("/api/readings?since=$since&limit=$PAGE").getJSONArray("readings")
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Reading(
                o.getLong("ts"), o.getDouble("temp_c"), o.optDouble("hum_pct", 0.0),
                o.getInt("relay") != 0, o.getDouble("setpoint_c")
            )
        }
    }

    fun getCycles(since: Long): List<Cycle> {
        val arr = get("/api/cycles?since=$since&limit=$PAGE").getJSONArray("cycles")
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Cycle(
                o.getLong("start_ts"), o.getLong("end_ts"), o.getDouble("start_temp_c"),
                o.getDouble("end_temp_c"), o.getDouble("setpoint_c")
            )
        }
    }

    companion object {
        const val PAGE = 5000
    }
}
