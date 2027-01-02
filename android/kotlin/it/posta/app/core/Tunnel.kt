package it.posta.app

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The private networks inside Posta: WireGuard, OpenVPN and ZeroTier. The work is done by `posta-tunnel` (`tunnel/` in
 * the repo of the app for PC), a program that comes inside the app and that Posta starts next to itself. It opens a
 * SOCKS5 door on this phone, with a password made up each time: from there on it's a proxy like the others of `Way`.
 * It isn't Android's VPN: nothing else on the phone goes through it. Nothing from Android in here: it is tested on the
 * PC too.
 */
internal object Tunnel {
    /** Where the program is, and who this phone is for ZeroTier: `Store` says it. */
    @Volatile var program = ""
    @Volatile var device: () -> String = { "" }
    @Volatile var keep: (String) -> Unit = {}

    private class News(val door: Way? = null, val state: String = "", val why: String = "", val node: String = "")

    /** One program running, with what it has said so far. */
    private class Running(val way: Way) {
        private val started = now()
        @Volatile var used = now()
        @Volatile
        var news = News()
            private set

        private val lock = Object()
        private val process = ProcessBuilder(program).redirectError(File("/dev/null")).start()
        private val input = process.outputStream.bufferedWriter()

        init {
            write(
                listOf(
                        "kind" to way.kind.id,
                        "config" to way.file,
                        "user" to way.user,
                        "word" to way.word,
                        "keep" to if (way.kind == Way.Kind.ZEROTIER) device() else "",
                    )
                    .joinToString(",", "{", "}") { (k, v) -> "\"$k\":${quoted(v)}" }
            )
            thread(isDaemon = true, name = "tunnel") {
                try {
                    process.inputStream.bufferedReader().forEachLine { hear(fields(it)) }
                } catch (e: IOException) {}
                if (news.state != "off") tell(News(null, "off", "other", news.node))
            }
        }

        private fun hear(s: Map<String, String>) {
            s["keep"]?.let { keep(it) }
            val n = news
            val port = s["port"]?.toIntOrNull()
            val door =
                if (port == null) n.door
                else Way(Way.Kind.SOCKS, "127.0.0.1", port, s["user"].orEmpty(), s["word"].orEmpty())
            val state = s["state"]
            tell(News(door, state ?: n.state, if (state == null) n.why else s["why"].orEmpty(), s["node"] ?: n.node))
        }

        private fun tell(n: News) =
            synchronized(lock) {
                news = n
                lock.notifyAll()
            }

        fun waitFor(ms: Long, enough: (News) -> Boolean): News {
            val end = now() + ms
            synchronized(lock) {
                while (!enough(news)) {
                    val r = end - now()
                    if (r <= 0) break
                    lock.wait(r)
                }
            }
            return news
        }

        fun write(line: String) {
            try {
                input.write(line + "\n")
                input.flush()
            } catch (e: IOException) {
                // Ended already: whoever listens to it says so.
            }
        }

        fun isFor(w: Way) =
            way.kind == w.kind && way.file == w.file && way.user == w.user && way.word == w.word

        /** Ended by itself: tried again after a while, a long one if the answer would be the same. */
        fun worth() =
            news.state != "off" ||
                now() - started < if (news.why == "config" || news.why == "auth") 600_000 else 20_000

        /** With its input closed it ends by itself. */
        fun end() {
            thread(isDaemon = true) {
                runCatching { input.close() }
                if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroy()
            }
        }
    }

    private const val LEFT = 120_000L
    /** The one in use and, for a moment, one being tried. */
    private val running = ArrayList<Running>()

    private fun now() = System.nanoTime() / 1_000_000

    /** The one already there for `w`, or a new one. */
    private fun of(w: Way): Running =
        synchronized(running) {
            clean { if (it.isFor(w)) it.worth() else now() - it.used < LEFT }
            running.find { it.isFor(w) }?.apply { used = now() } ?: Running(w).also(running::add)
        }

    private fun clean(stays: (Running) -> Boolean) {
        running.filterNot(stays).forEach {
            running.remove(it)
            it.end()
        }
    }

    /** All of them, or only the one for `w`: it starts again when it is needed. */
    fun letGo(w: Way? = null) = synchronized(running) { clean { w != null && !it.isFor(w) } }

    /** The phone is on another network. */
    fun moved() = synchronized(running) { running.forEach { it.write("{\"do\":\"net\"}") } }

    /** The door, as soon as there is one: what goes in waits there for the network. */
    fun door(w: Way): Way {
        val n = of(w).waitFor(10_000) { it.door != null || it.state == "off" }
        return n.door?.takeIf { n.state != "off" } ?: throw IOException(explain(w.kind, n))
    }

    /** Waits until the private network is there: null, or why it isn't, in Italian. */
    fun mistake(w: Way): String? {
        val n =
            try {
                of(w).waitFor(40_000) { it.state == "up" || it.state == "off" || it.why in CLOSED }
            } catch (e: IOException) {
                return NOT_STARTED
            }
        return if (n.state == "up" && n.door != null) null else explain(w.kind, n)
    }

    /** How the one for `w` stands, and the code of this phone in ZeroTier once it is known. Nothing is started. */
    fun status(w: Way): Pair<String, String>? {
        val n = synchronized(running) { running.find { it.isFor(w) } }?.news ?: return null
        return (if (n.state == "up") UP else explain(w.kind, n)) to n.node
    }

    /** What to say when the server is silent and one goes through `w`. */
    fun trouble(w: Way) = status(w)?.first?.let { if (it == UP) FAR else it } ?: SILENT

    /** The code of this phone in ZeroTier, for the texts that show it. */
    val node
        get() = synchronized(running) { running.lastOrNull { it.news.node.isNotEmpty() } }?.news?.node.orEmpty()

    private fun explain(kind: Way.Kind, n: News) =
        when {
            n.why == "config" -> if (kind == Way.Kind.ZEROTIER) CODE else FILE
            n.why == "auth" -> "OpenVPN non accetta il nome utente o la password."
            n.why == "denied" ->
                "Autorizza questo dispositivo nel pannello di ZeroTier, poi riprova. Il suo codice è {0}."
            n.why == "missing" -> "Questa rete ZeroTier non esiste. Controlla il codice."
            n.why == "signin" -> "Questa rete ZeroTier chiede un accesso dal browser, che qui non si può fare."
            n.why == "address" ->
                "La rete ZeroTier non ha dato un indirizzo a questo dispositivo: assegnalo nel pannello."
            n.why == "other" || n.state.isEmpty() -> NOT_STARTED
            else -> SILENT
        }

    /** Without the user nothing better is coming. */
    private val CLOSED = setOf("denied", "missing", "signin")
    const val UP = "La rete privata è collegata."
    const val FAR = "La rete privata è collegata, ma il server di Posta non risponde da lì."
    const val CODE = "Il codice della rete ZeroTier ha 16 caratteri, cifre e lettere dalla a alla f."
    const val FILE = "Il file non va bene. Scaricalo di nuovo dal tuo server."
    private const val NOT_STARTED = "La rete privata non si è avviata. Riprova."
    private const val SILENT = "La rete privata non si collega. Controlla la rete e che dall'altra parte sia accesa."

    /** A text as JSON wants it. */
    fun quoted(s: String) =
        buildString {
            append('"')
            for (c in s) if (c < ' ' || c == '"' || c == '\\' || c > '~') append("\\u%04x".format(c.code)) else append(c)
            append('"')
        }

    private val FIELD = Regex("\"(\\w+)\":(?:\"((?:[^\"\\\\]|\\\\.)*)\"|(\\d+))")

    /** One line of what the program says: an object of texts and numbers, nothing inside them. */
    fun fields(line: String): Map<String, String> =
        FIELD.findAll(line).associate { m ->
            m.groupValues[1] to
                m.groupValues[3].ifEmpty {
                    Regex("\\\\(?:u([0-9a-fA-F]{4})|(.))").replace(m.groupValues[2]) { e ->
                        val (code, plain) = e.destructured
                        when {
                            code.isNotEmpty() -> "${code.toInt(16).toChar()}"
                            plain == "n" -> "\n"
                            plain == "t" -> "\t"
                            plain == "r" -> "\r"
                            else -> plain
                        }
                    }
                }
        }
}
