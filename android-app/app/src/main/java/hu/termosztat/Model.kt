package hu.termosztat

import org.json.JSONArray
import org.json.JSONObject

val DAY_NAMES = listOf("Hétfő", "Kedd", "Szerda", "Csütörtök", "Péntek", "Szombat", "Vasárnap")
val DAY_SHORT = listOf("Hó", "Ke", "Sze", "Csü", "Pé", "Szo", "Vas")

/** weekday: 0 = hétfő ... 6 = vasárnap; startMin/endMin: 0..1440 (a vég nem tartozik a sávhoz). */
data class Slot(val weekday: Int, val startMin: Int, val endMin: Int, val setpoint: Double)

data class Config(
    val version: Int = 0,
    val hysteresis: Double = 0.5,
    val defaultSetpoint: Double = 18.0,
    val slots: List<Slot> = emptyList(),
    /** Manuális mód: a heti program szünetel, a manualSetpoint érvényes. */
    val manual: Boolean = false,
    val manualSetpoint: Double = 20.0
)

data class Reading(val ts: Long, val temp: Double, val hum: Double, val relay: Boolean, val setpoint: Double)
/** Az ESP élő állapota az edge-en keresztül (GET /api/state). */
data class LiveState(
    val tempC: Double?,          // null: nincs érvényes mérés (DHT hiba)
    val humPct: Double,
    val setpointC: Double,       // az ESP által éppen használt célhőmérséklet
    val hystC: Double,
    val relay: Boolean,
    val manual: Boolean,
    val dhtOk: Boolean,
    val armed: Boolean,
    val prog: Int,               // az ESP által átvett program verziója
    val edgeVersion: Int,        // az edge programjának verziója
    val ageS: Double,            // a legutóbbi állapot kora az edge-en
    val espOnline: Boolean,      // friss (pár mp-es) állapot érkezett
    // a relé node (ESP #2) jelentése az edge-en át
    val relayNodeOnline: Boolean = false,   // friss jelentés érkezett a WiFi/MQTT-n
    val relayNodeOn: Boolean = false,       // a relé ténylegesen be van kapcsolva
    val relayNodeSrc: String = "-",         // melyik úton jön neki a parancs: espnow / mqtt / -
    val relayNodeNowOk: Boolean = false,    // az ESP-NOW út él
    val relayNodeMqttOk: Boolean = false    // a WiFi/MQTT út él
)

data class Cycle(val startTs: Long, val endTs: Long, val startTemp: Double, val endTemp: Double, val setpoint: Double)

fun fmtMin(m: Int) = "%02d:%02d".format(m / 60, m % 60)

/** "06:30" -> 390, "24:00" -> 1440; hibás szövegre null. */
fun parseMinOrNull(s: String): Int? {
    val t = s.trim()
    if (t == "24:00") return 1440
    val p = t.split(":")
    if (p.size != 2) return null
    val h = p[0].toIntOrNull() ?: return null
    val m = p[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
}

/** Engedékeny változat a UI-nak: hibás szövegre 0. */
fun parseMin(s: String): Int = parseMinOrNull(s) ?: 0

/**
 * A program ellenőrzése. Hibaüzenetet ad vissza (vagy null, ha rendben).
 * Ugyanazt a szabályt alkalmazza az edge is, így a két oldal nem térhet el.
 * Az érintkező sávok (az egyik vége = a másik kezdete) rendben vannak.
 */
fun validateConfig(c: Config): String? {
    if (c.hysteresis < 0.2 || c.hysteresis > 2.0) return "A hiszterézis 0,2 és 2,0 °C között lehet."
    if (c.defaultSetpoint < 5 || c.defaultSetpoint > 30) return "Az alapértelmezett hőmérséklet 5 és 30 °C között lehet."
    if (c.manualSetpoint < 5 || c.manualSetpoint > 30) return "A manuális hőmérséklet 5 és 30 °C között lehet."
    for (s in c.slots) {
        val name = "${DAY_NAMES[s.weekday]} ${fmtMin(s.startMin)}–${fmtMin(s.endMin)}"
        if (s.startMin < 0 || s.endMin > 1440 || s.startMin >= s.endMin) return "$name: a kezdésnek a vég előtt kell lennie."
        if (s.setpoint < 5 || s.setpoint > 30) return "$name: a célhőmérséklet 5 és 30 °C között lehet."
    }
    for (d in 0..6) {
        val day = c.slots.filter { it.weekday == d }.sortedBy { it.startMin }
        for (i in 0 until day.size - 1) {
            val p = day[i]
            val n = day[i + 1]
            if (n.startMin < p.endMin) {
                return "${DAY_NAMES[d]} ${fmtMin(p.startMin)}–${fmtMin(p.endMin)} átfed a ${fmtMin(n.startMin)}–${fmtMin(n.endMin)} sávval."
            }
        }
    }
    return null
}

fun Config.toJson(includeVersion: Boolean = false): JSONObject {
    val o = JSONObject()
    if (includeVersion) o.put("version", version)
    o.put("hysteresis_c", hysteresis)
    o.put("default_setpoint_c", defaultSetpoint)
    o.put("mode", if (manual) "manual" else "auto")
    o.put("manual_setpoint_c", manualSetpoint)
    val arr = JSONArray()
    for (s in slots) {
        arr.put(
            JSONObject()
                .put("weekday", s.weekday)
                .put("start_min", s.startMin)
                .put("end_min", s.endMin)
                .put("setpoint_c", s.setpoint)
        )
    }
    o.put("slots", arr)
    return o
}

fun configFromJson(o: JSONObject): Config {
    val arr = o.optJSONArray("slots") ?: JSONArray()
    val slots = (0 until arr.length()).map {
        val s = arr.getJSONObject(it)
        Slot(s.getInt("weekday"), s.getInt("start_min"), s.getInt("end_min"), s.getDouble("setpoint_c"))
    }
    return Config(
        version = o.optInt("version", 0),
        hysteresis = o.optDouble("hysteresis_c", 0.5),
        defaultSetpoint = o.optDouble("default_setpoint_c", 18.0),
        manual = o.optString("mode", "auto") == "manual",
        manualSetpoint = o.optDouble("manual_setpoint_c", 20.0),
        slots = slots
    )
}
