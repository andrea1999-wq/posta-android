package it.posta.app

import java.io.*
import java.net.*
import java.util.Base64

/**
 * How one gets to the server: straight, or through a proxy, so that the server needn't be open to everyone. Only the
 * traffic towards one's own server goes this way. What travels inside stays encrypted up to the server: the proxy sees
 * its name and nothing else. Nothing from Android in here: it is tested on the PC too.
 */
internal data class Way(
    val kind: Kind = Kind.STRAIGHT,
    val host: String = "",
    val port: Int = 0,
    val user: String = "",
    val word: String = "",
    /** With the proxy out of order, straight to the server instead of stopping. */
    val orStraight: Boolean = false,
) {
    enum class Kind(val id: String, val port: Int) {
        STRAIGHT("", 0),
        HTTP("http", 8080),
        SOCKS("socks5", 1080),
    }

    val isOn
        get() = kind != Kind.STRAIGHT

    /** Never the password in a log. */
    override fun toString() = "$kind"

    /** What the connection to `url` goes through; null: straight. It may wait for the network. */
    fun through(url: String): Proxy? {
        if (!isOn || orStraight && !works(url)) return null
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
