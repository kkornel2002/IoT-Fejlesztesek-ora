package hu.termosztat

/**
 * Több napon átnyúló idősáv ("blokk"). Az edge és az ESP továbbra is napi sávokat ismer (egy sáv = egy nap,
 * 00:00–24:00 között), ezért a blokkot az app bontja napi sávokra mentéskor, és a napi sávokból fűzi össze
 * megjelenítéskor. Így az edge kódján nem kell változtatni.
 *
 * Összefűzés: ha egy nap sávja 24:00-ig tart, a következő nap 00:00-n kezdődő, azonos hőmérsékletű sávja
 * ugyanahhoz a blokkhoz tartozik (vasárnap után hétfő jön).
 */
data class Block(
    val startDay: Int,
    val startMin: Int,
    val endDay: Int,
    val endMin: Int,
    val setpoint: Double,
    val slots: List<Slot>
) {
    fun touches(day: Int) = slots.any { it.weekday == day }
    val multiDay: Boolean get() = slots.size > 1

    fun label(): String =
        if (!multiDay) "${fmtMin(startMin)} – ${fmtMin(endMin)}"
        else "${DAY_NAMES[startDay]} ${fmtMin(startMin)} → ${DAY_NAMES[endDay]} ${fmtMin(endMin)}"
}

/** A napi sávok összefűzése blokkokká (kezdés szerint rendezve). */
fun mergeBlocks(slots: List<Slot>): List<Block> {
    val s = slots.sortedWith(compareBy({ it.weekday }, { it.startMin }))
    val n = s.size
    val next = IntArray(n) { -1 }
    val hasPrev = BooleanArray(n)
    for (i in 0 until n) {
        if (s[i].endMin != 1440) continue
        val day = (s[i].weekday + 1) % 7
        val j = s.indices.firstOrNull { it != i && s[it].weekday == day && s[it].startMin == 0 && s[it].setpoint == s[i].setpoint && !hasPrev[it] }
        if (j != null) {
            next[i] = j
            hasPrev[j] = true
        }
    }
    val visited = BooleanArray(n)
    val out = ArrayList<Block>()
    fun chain(start: Int) {
        val members = ArrayList<Slot>()
        var i = start
        while (i != -1 && !visited[i]) {
            visited[i] = true
            members.add(s[i])
            i = next[i]
        }
        if (members.isEmpty()) return
        out.add(Block(members.first().weekday, members.first().startMin, members.last().weekday, members.last().endMin, members.first().setpoint, members))
    }
    for (i in 0 until n) if (!hasPrev[i]) chain(i)    // láncok eleje
    for (i in 0 until n) if (!visited[i]) chain(i)    // zárt kör (az egész hét azonos hőmérsékleten)
    return out.sortedWith(compareBy({ it.startDay }, { it.startMin }))
}

/**
 * A kezdőpont (nap + perc) és a végpont (nap + perc) közötti időszakot napi sávokra bontja.
 * A vég a kezdés utáni első ilyen időpont, a hét végén átfordulva is (péntek 22:00 → hétfő 06:00).
 * Null, ha az időszak érvénytelen (pl. azonos napon a vég nem a kezdés után van).
 */
fun splitSpan(startDay: Int, startMin: Int, endDay: Int, endMin: Int, setpoint: Double): List<Slot>? {
    if (startDay !in 0..6 || endDay !in 0..6) return null
    if (startMin !in 0..1439 || endMin !in 0..1440) return null
    val days = (endDay - startDay + 7) % 7
    if (days == 0 && endMin <= startMin) return null
    val out = ArrayList<Slot>()
    for (i in 0..days) {
        val d = (startDay + i) % 7
        val a = if (i == 0) startMin else 0
        val b = if (i == days) endMin else 1440
        if (b > a) out.add(Slot(d, a, b, setpoint))
    }
    return if (out.isEmpty()) null else out
}

const val MAX_SLOTS = 100   // az ESP firmware ennyi napi sávot tárol
