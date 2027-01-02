package it.posta.app

import java.io.*
import java.net.*
import java.util.Base64

/**
 * How one gets to the server: straight, through a proxy, or through a private network of Posta's own (`Tunnel`), so that
 * the server needn't be open to everyone. Only the traffic towards one's own server goes this way. What travels inside stays encrypted up to the server: the proxy sees
 * its name and nothing else. Nothing from Android in here: it is tested on the PC too.
 */
internal data class Way(
    val kind: Kind = Kind.STRAIGHT,
    /** For a private network the name of its file, or the code of the network: only to be seen. */
    val host: String = "",
    val port: Int = 0,
    val user: String = "",
    val word: String = "",
    /** With the proxy or the private network out of order, straight to the server instead of stopping. */
    val orStraight: Boolean = false,
    /** What the private network needs: the .conf of WireGuard, the .ovpn of OpenVPN, the code of the ZeroTier network. */
    val file: String = "",
) {
    enum class Kind(val id: String, val port: Int, val label: String) {
        STRAIGHT("", 0, "Diretto"),
        HTTP("http", 8080, "HTTP"),
        SOCKS("socks5", 1080, "SOCKS5"),
        WIREGUARD("wireguard", 0, "WireGuard"),
        OPENVPN("openvpn", 0, "OpenVPN"),
        ZEROTIER("zerotier", 0, "ZeroTier"),
    }

    val isPrivate
        get() = kind >= Kind.WIREGUARD

    val isOn
        get() = kind != Kind.STRAIGHT

    /** Never the password in a log. */
    override fun toString() = "$kind"

    /** What the connection to `url` goes through; null: straight. It may wait for the network. */
    fun through(url: String): Proxy? {
        if (!isOn || orStraight && !works(url)) return null
        // Without its door an error comes out of here: never straight to the server unless asked for.
        if (isPrivate) return Tunnel.door(this).through(url)
        Doorman.serves(this)
        return Proxy(if (kind == Kind.HTTP) Proxy.Type.HTTP else Proxy.Type.SOCKS, InetSocketAddress(host, port))
    }

    /** Looked at again now and then: a proxy back in order is used again. */
    private fun works(url: String): Boolean {
        val target = URI(url).run { "$host:$port" }
        synchronized(KNOWN) {
            val now = System.nanoTime() / 1_000_000
            KNOWN[this to target]?.let { (at, yes) -> if (now - at < if (yes) 60_000 else 30_000) return yes }
            val yes = mistake(url) == null
            KNOWN.clear()
            KNOWN[this to target] = System.nanoTime() / 1_000_000 to yes
            return yes
        }
    }

    /** Goes as far as the server's door through the proxy: null if it gets there, otherwise why not, in Italian. */
    fun mistake(url: String): String? {
        if (!isOn) return null
        if (isPrivate)
            return Tunnel.mistake(this)
                ?: try {
                    Tunnel.door(this).mistake(url)?.let { Tunnel.FAR }
                } catch (e: IOException) {
                    e.message
                }
        val u = URI(url)
        val to = u.host.removeSurrounding("[", "]")
        val door = if (u.port > 0) u.port else 443
        try {
            Socket(Proxy.NO_PROXY).use { s ->
                try {
                    s.connect(InetSocketAddress(host, port), 8_000)
                } catch (e: IOException) {
                    return SILENT
                }
                s.soTimeout = 15_000
                val i = DataInputStream(s.getInputStream())
                return if (kind == Kind.HTTP) tunnel(i, s.getOutputStream(), to, door)
                else socks(i, s.getOutputStream(), to, door)
            }
        } catch (e: IOException) {
            return STRANGE
        }
    }

    private fun tunnel(i: InputStream, o: OutputStream, to: String, door: Int): String? {
        val t = if (':' in to) "[$to]:$door" else "$to:$door"
        val who =
            if (user.isEmpty()) ""
            else "Proxy-Authorization: Basic ${Base64.getEncoder().encodeToString("$user:$word".toByteArray())}\r\n"
        o.write("CONNECT $t HTTP/1.1\r\nHost: $t\r\n$who\r\n".toByteArray())
        o.flush()
        val line = StringBuilder()
        while (line.length < 200) {
            val n = i.read()
            if (n < 0 || n == '\n'.code) break
            line.append(n.toChar())
        }
        val m = Regex("HTTP/1\\.[01] (\\d{3})\\b.*").matchEntire(line.toString().trim()) ?: return STRANGE
        return when (m.groupValues[1].toInt()) {
            in 200..299 -> null
            407 -> if (user.isEmpty()) ASKS else REFUSED
            else -> FAR
        }
    }

    private fun socks(i: DataInputStream, o: OutputStream, to: String, door: Int): String? {
        o.write(if (user.isEmpty()) byteArrayOf(5, 1, 0) else byteArrayOf(5, 2, 0, 2))
        o.flush()
        if (i.read() != 5) return STRANGE
        when (i.read()) {
            0 -> {}
            2 -> {
                val (u, p) = user.toByteArray() to word.toByteArray()
                if (u.size > 255 || p.size > 255) return REFUSED
                o.write(byteArrayOf(1, u.size.toByte()) + u + p.size.toByte() + p)
                o.flush()
                i.read()
                if (i.read() != 0) return REFUSED
            }
            else -> return if (user.isEmpty()) ASKS else REFUSED
        }
        // The name as it is: who knows the private network is the proxy.
        val n = to.toByteArray()
        o.write(byteArrayOf(5, 1, 0, 3, n.size.toByte()) + n + (door shr 8).toByte() + door.toByte())
        o.flush()
        if (i.read() != 5) return STRANGE
        return if (i.read() == 0) null else FAR
    }

    /**
     * Java asks for the password of a proxy to one place for the whole app. It is given to our proxy only, and not
     * again and again if it is refused.
     */
    private object Doorman : Authenticator() {
        @Volatile private var way: Way? = null
        private val asked = ThreadLocal<Int>()

        fun serves(w: Way) {
            asked.set(0)
            way = w
            setDefault(this)
        }

        override fun getPasswordAuthentication(): PasswordAuthentication? {
            val w = way?.takeIf { it.user.isNotEmpty() } ?: return null
            val byProxy = requestorType == RequestorType.PROXY || requestingProtocol.orEmpty().startsWith("SOCKS", true)
            val same = w.host.equals(requestingHost, true) || w.host == requestingSite?.hostAddress
            val n = asked.get() ?: 0
            if (!byProxy || !same || requestingPort != w.port || n > 1) return null
            asked.set(n + 1)
            return PasswordAuthentication(w.user, w.word.toCharArray())
        }
    }

    companion object {
        const val SILENT = "Il proxy non risponde. Controlla indirizzo e porta."
        const val STRANGE = "A quell'indirizzo risponde qualcosa che non è un proxy di questo tipo."
        const val ASKS = "Il proxy chiede un nome utente e una password."
        const val REFUSED = "Il proxy non accetta il nome utente o la password."
        const val FAR = "Il proxy risponde, ma non arriva al server di Posta."
        private val KNOWN = HashMap<Pair<Way, String>, Pair<Long, Boolean>>()

        /** A private network from its file or its code. The rest of the file is for the engine to judge. */
        fun network(kind: Kind, label: String, file: String, user: String, word: String, orStraight: Boolean): Way {
            val f = if (kind == Kind.ZEROTIER) label.trim().lowercase() else file
            val u = if (kind == Kind.OPENVPN) user.trim() else ""
            val shown = if (kind == Kind.ZEROTIER) f else label
            return Way(kind, shown, 0, u, if (u.isEmpty()) "" else word, orStraight, f)
        }

        /** What is missing or can't be, in Italian; null: it can be tried. */
        fun unfit(w: Way): String? {
            fun starts(s: String) = w.file.lineSequence().any { it.removePrefix("\uFEFF").trimStart().startsWith(s) }
            return when (w.kind) {
                Kind.ZEROTIER -> if (Regex("[0-9a-f]{16}").matches(w.file)) null else Tunnel.CODE
                Kind.WIREGUARD ->
                    if (w.file.isEmpty()) "Scegli il file .conf di WireGuard."
                    else if (starts("[Interface]")) null else Tunnel.FILE
                Kind.OPENVPN ->
                    if (w.file.isEmpty()) "Scegli il file .ovpn di OpenVPN."
                    else if (starts("remote ")) null else Tunnel.FILE
                else -> null
            }
        }

        /** What was typed, or null if it can't be: "proxy.example.com" or "10.0.0.1", and a port. */
        fun typed(kind: Kind, host: String, port: String, user: String, word: String, orStraight: Boolean): Way? {
            val h = host.trim().removeSurrounding("[", "]")
            val p = if (port.isBlank()) kind.port else port.trim().toIntOrNull() ?: return null
            if (kind == Kind.STRAIGHT) return Way()
            if (h.isEmpty() || h.any { it.isWhitespace() || it in "/@?#" } || p !in 1..65535) return null
            return Way(kind, h, p, user.trim(), if (user.isBlank()) "" else word, orStraight)
        }
    }
}
