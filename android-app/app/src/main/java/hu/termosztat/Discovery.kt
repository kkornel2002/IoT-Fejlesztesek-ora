package hu.termosztat

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

/**
 * Az edge (Raspberry Pi) megkeresése UDP-vel. Az edge.py az 5005-ös UDP porton válaszol az "EDGEPI?"
 * üzenetre; a válasz forráscíme a Pi IP-je. A telefon hotspotja DHCP-vel osztja a címeket, ezért a Pi
 * címe változhat; az app a keresést magától is elindítja, ha a tárolt cím nem válaszol.
 *
 * Három lépcső (az edge kódján nem kell változtatni):
 *  1. broadcast: 255.255.255.255 és minden hálózati kártya saját broadcast címére (pl. 192.168.155.255)
 *  2. ha erre nem jön válasz, a kártya alhálózatának minden címére egyenként is elküldi a kérdést
 *     (legfeljebb /22 = 1024 cím), mert egyes routerek/hotspotok eldobják a broadcastot
 *  3. a keresés legfeljebb [timeoutMs] ideig tart, az első válaszoló nyer
 * Háttérszálról hívandó.
 */
object Discovery {
    private const val PORT = 5005
    private val MSG = "EDGEPI?".toByteArray()

    /** "ip:5000" vagy null, ha nem válaszolt senki. */
    fun find(timeoutMs: Int = 3500): String? = try {
        search(timeoutMs)
    } catch (e: Exception) {
        null
    }

    private fun search(timeoutMs: Int): String? {
        val broadcast = LinkedHashSet<InetAddress>()
        broadcast.add(InetAddress.getByName("255.255.255.255"))
        val sweep = ArrayList<InetAddress>()
        val own = HashSet<String>()

        try {
            for (ni in NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    val a = ia.address
                    if (a !is Inet4Address) continue
                    own.add(a.hostAddress ?: continue)
                    if (!a.isSiteLocalAddress) continue       // csak magánhálózat (192.168.x.x, 10.x.x.x, 172.16-31.x.x)
                    ia.broadcast?.let { broadcast.add(it) }
                    val prefix = ia.networkPrefixLength.toInt()
                    if (prefix in 22..30) sweep.addAll(hosts(a, prefix))
                }
            }
        } catch (_: Exception) {
            // a broadcast így is megy
        }

        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = 200
            val buf = ByteArray(64)
            val p = DatagramPacket(buf, buf.size)
            val deadline = System.currentTimeMillis() + timeoutMs
            var round = 0
            while (System.currentTimeMillis() < deadline) {
                for (b in broadcast) send(s, b)
                if (round >= 1) {                              // a broadcastra nem jött válasz: végigpróbáljuk az alhálózatot
                    for (h in sweep) if (h.hostAddress !in own) send(s, h)
                }
                round++
                val until = minOf(deadline, System.currentTimeMillis() + 900)
                while (System.currentTimeMillis() < until) {
                    try {
                        p.length = buf.size
                        s.receive(p)
                        val addr = p.address.hostAddress ?: continue
                        if (addr in own) continue
                        if (String(p.data, 0, p.length).startsWith("EDGEPI")) return "$addr:5000"
                    } catch (_: SocketTimeoutException) {
                        // tovább várunk a körből hátralévő ideig
                    }
                }
            }
        }
        return null
    }

    private fun send(s: DatagramSocket, to: InetAddress) {
        try {
            s.send(DatagramPacket(MSG, MSG.size, to, PORT))
        } catch (_: Exception) {
            // nem elérhető cím: a többi még jöhet
        }
    }

    /** Az alhálózat gépcímei (a hálózati és a broadcast cím nélkül). */
    private fun hosts(a: Inet4Address, prefix: Int): List<InetAddress> {
        val b = a.address
        val ip = ((b[0].toInt() and 0xFF) shl 24) or ((b[1].toInt() and 0xFF) shl 16) or
            ((b[2].toInt() and 0xFF) shl 8) or (b[3].toInt() and 0xFF)
        val mask = -1 shl (32 - prefix)
        val net = ip and mask
        val count = 1 shl (32 - prefix)
        val out = ArrayList<InetAddress>(count)
        for (i in 1 until count - 1) {
            val v = net + i
            out.add(
                InetAddress.getByAddress(
                    byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
                )
            )
        }
        return out
    }
}
