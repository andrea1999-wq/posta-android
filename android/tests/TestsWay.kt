package it.posta.app

import java.io.*
import java.net.*
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** A small proxy of both kinds, with a password, that takes every name to `to`: as on a private network. */
private class SmallProxy(val kind: Way.Kind, val to: InetSocketAddress?) : Closeable {
    private val door = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val port = door.localPort
    val passed = AtomicInteger()
    @Volatile var asked = ""

    init {
        thread(isDaemon = true) {
            while (!door.isClosed) {
                val s =
                    try {
                        door.accept()
                    } catch (e: IOException) {
                        break
                    }
                thread(isDaemon = true) { runCatching { s.use(::serve) } }
            }
        }
    }

    private fun serve(s: Socket) {
        val i = DataInputStream(s.getInputStream())
        val o = s.getOutputStream()
        fun answer(vararg b: Int) {
            o.write(ByteArray(b.size) { b[it].toByte() })
            o.flush()
        }
        if (kind == Way.Kind.HTTP) {
            while (true) {
                val l = generateSequence { line(i).ifEmpty { null } }.toList()
                if (l.isEmpty()) return
                asked = l[0].split(' ')[1]
                val right = "Basic " + Base64.getEncoder().encodeToString("anna:segreta".toByteArray())
                if (l.none { it.equals("Proxy-Authorization: $right", true) }) {
                    o.write(
                        "HTTP/1.1 407 No\r\nProxy-Authenticate: Basic realm=\"p\"\r\nContent-Length: 0\r\n\r\n"
                            .toByteArray()
                    )
                    o.flush()
                    continue
                }
                o.write((if (to == null) "HTTP/1.1 502 No\r\n\r\n" else "HTTP/1.1 200 Ok\r\n\r\n").toByteArray())
                o.flush()
                break
            }
        } else {
            i.read()
            val ways = ByteArray(i.read()).also(i::readFully)
            if (2.toByte() !in ways) return answer(5, 255)
            answer(5, 2)
            i.read()
            val u = ByteArray(i.read()).also(i::readFully)
            val p = ByteArray(i.read()).also(i::readFully)
            if (String(u) != "anna" || String(p) != "segreta") return answer(1, 1)
            answer(1, 0)
            i.readFully(ByteArray(3))
            asked =
                when (i.read()) {
                    3 -> String(ByteArray(i.read()).also(i::readFully))
                    else -> InetAddress.getByAddress(ByteArray(4).also(i::readFully)).hostAddress
                } + ":" + i.readUnsignedShort()
            answer(5, if (to == null) 4 else 0, 0, 1, 0, 0, 0, 0, 0, 0)
        }
        passed.incrementAndGet()
        if (to == null) return
        Socket(to.address, to.port).use { x ->
            thread(isDaemon = true) { runCatching { i.copyTo(x.getOutputStream()) } }
            x.getInputStream().copyTo(o)
        }
    }

    private fun line(i: InputStream): String {
        val b = StringBuilder()
        while (true) {
            val n = i.read()
            if (n < 0 || n == 10) return b.toString().trim()
            b.append(n.toChar())
        }
    }

    override fun close() = door.close()
}

/** A pretend engine: the user's name says what it answers. What matters is who starts it, listens and lets it go. */
internal fun tunnels() {
    ok(Tunnel.fields("""{"port":7,"word":"a\"b\\\u003c\n","state":"up"}""")["word"] == "a\"b\\<\n", "riga del tunnel")
    ok(Tunnel.quoted("è\n\"\\") == "\"\\u00e8\\u000a\\u0022\\u005c\"", "testo per il tunnel")
    val conf = "\uFEFF[Interface]\nPrivateKey = x\n"
    val good = Way.network(Way.Kind.WIREGUARD, "casa.conf", conf, "anna", "x", false)
    ok(good.isPrivate && good.user.isEmpty() && good.word.isEmpty() && Way.unfit(good) == null, "file di WireGuard")
    ok(Way.network(Way.Kind.ZEROTIER, " 8056C2E21C000001 ", "", "", "", false).file == "8056c2e21c000001", "rete ZeroTier")
    for ((k, l, f) in
        listOf(
            Triple(Way.Kind.WIREGUARD, "a", ""),
            Triple(Way.Kind.WIREGUARD, "a", "client\nremote x"),
            Triple(Way.Kind.OPENVPN, "a", conf),
            Triple(Way.Kind.ZEROTIER, "8056", ""),
        )) ok(Way.unfit(Way.network(k, l, f, "", "", false)) != null, "non va bene: $k $l")

    val dir = File(System.getProperty("java.io.tmpdir"), "posta-tunnel-${System.nanoTime()}").apply { mkdirs() }
    val ended = File(dir, "ended")
    val engine = File(dir, "engine")
    val far = "https://posta.rete-privata:8443"
    SmallProxy(Way.Kind.SOCKS, null).use { p ->
        engine.writeText(
            """#!/bin/sh
read -r start
case "${'$'}start" in
  *'"user":"sbagliato"'*) echo '{"state":"off","why":"auth"}'; exit 1;;
  *'"kind":"zerotier"'*) echo '{"node":"abcdef1234","keep":"chi sono"}'; echo '{"port":5,"user":"u","word":"p","state":"wait"}'; echo '{"state":"wait","why":"denied"}';;
  *) echo '{"port":${p.port},"user":"anna","word":"segreta","state":"wait"}'; sleep 0.3; echo '{"state":"up"}';;
esac
while read -r x; do :; done
echo >> ${ended.path}
"""
        )
        engine.setExecutable(true)
        Tunnel.program = engine.path
        var kept = ""
        Tunnel.keep = { kept = it }
        ok(good.mistake(far) == Tunnel.FAR && p.asked == "posta.rete-privata:8443", "il nome va alla rete privata")
        ok((good.through(far)?.address() as InetSocketAddress).port == p.port, "si passa dalla sua porta")
        ok(Tunnel.trouble(good) == Tunnel.FAR, "collegata, ma il server non c'è")
        ok(good.copy(orStraight = true).through(far) == null, "ferma, si va diretti se lo si vuole")
        val out = Way.network(Way.Kind.ZEROTIER, "8056c2e21c000001", "", "", "", false)
        ok("Autorizza" in out.mistake(far)!! && Tunnel.node == "abcdef1234" && kept == "chi sono", "da autorizzare")
        val wrong = Way.network(Way.Kind.OPENVPN, "a", "remote x", "sbagliato", "x", false)
        ok("non accetta" in wrong.mistake(far)!!, "password di OpenVPN sbagliata")
        ok(runCatching { wrong.through(far) }.exceptionOrNull() is IOException, "non si insiste, e non si va diretti")
        Tunnel.letGo()
        ok(Tunnel.status(good) == null, "lasciata andare")
        for (i in 0..50) if (!ended.exists()) Thread.sleep(100)
        ok(ended.exists(), "lasciata andare, finisce")
        Tunnel.program = File(dir, "non c'è").path
        ok("non si è avviata" in good.mistake(far)!!, "senza programma lo dice")
        ok(runCatching { good.through(far) }.exceptionOrNull() is IOException, "senza programma non si va diretti")
    }
    Tunnel.letGo()
    dir.deleteRecursively()
}

/** Java doesn't give a password to a proxy for encrypted connections, unless told to before the first one. Android does. */
internal fun proxiesMayAsk() {
    System.setProperty("jdk.http.auth.tunneling.disabledSchemes", "")
}

/** The ways to the server. `server`: the real one's address and its fingerprint, if there is one. */
internal fun ways(server: List<String>) {
    fun typed(h: String, p: String, k: Way.Kind = Way.Kind.SOCKS) = Way.typed(k, h, p, " anna ", "x", false)
    ok(typed(" proxy.casa ", "1081") == Way(Way.Kind.SOCKS, "proxy.casa", 1081, "anna", "x"), "proxy scritto")
    ok(typed("10.0.0.1", "")?.port == 1080 && typed("a", "", Way.Kind.HTTP)?.port == 8080, "porta di solito")
    ok(typed("[fd00::1]", "1")?.host == "fd00::1", "indirizzo lungo")
    for ((h, p) in listOf("" to "1", "a b" to "1", "http://a" to "1", "a" to "0", "a" to "70000", "a" to "x")) ok(
        typed(h, p) == null,
        "proxy sbagliato $h $p",
    )
    ok(typed("", "", Way.Kind.STRAIGHT) == Way() && !Way().isOn && Way().through("https://x") == null, "diretto")
    ok("segreta" !in "${Way(Way.Kind.HTTP, "a", 1, "anna", "segreta")}", "la password non si legge")
    val far = "https://posta.rete-privata:8443"
    for (k in listOf(Way.Kind.HTTP, Way.Kind.SOCKS)) {
        fun way(p: SmallProxy, word: String = "segreta", user: String = "anna", or: Boolean = false) =
            Way(k, "127.0.0.1", p.port, user, word, or)
        SmallProxy(k, null).use { p ->
            ok(way(p).mistake(far) == Way.FAR && p.asked == "posta.rete-privata:8443", "$k: il nome va al proxy")
            ok(way(p, "altra").mistake(far) == Way.REFUSED, "$k: password sbagliata")
            ok(way(p, "", "").mistake(far) == Way.ASKS, "$k: password da mettere")
            ok(way(p, or = true).through(far) == null, "$k: fermo, si va diretti")
            ok(way(p).through(far) != null, "$k: fermo, non si va diretti se non si vuole")
        }
        val off = ServerSocket(0).use { it.localPort }
        ok(Way(k, "127.0.0.1", off).mistake(far) == Way.SILENT, "$k: spento")
        if (server.size < 2) continue
        val door = URI(server[0]).port
        SmallProxy(k, InetSocketAddress("127.0.0.1", door)).use { p ->
            // A name that only the proxy knows: it gets there, and with the server's own certificate.
            val first = Net.tryOut(far, null, way(p))
            ok(first.fingerprint == server[1], "$k: impronta ${first.fingerprint} / ${first.mistake}")
            val before = p.passed.get()
            ok(Net.tryOut(far, first.keyName, way(p)).ok && p.passed.get() > before, "$k: arriva al server")
            ok(Net.tryOut(far, first.keyName, way(p, or = true)).ok, "$k: in ordine, si passa di lì")
            ok(Net.tryOut(far, first.keyName, way(p, "altra")).mistake == Way.REFUSED, "$k: lo dice")
        }
    }
}
