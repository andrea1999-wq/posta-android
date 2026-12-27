package it.posta.app

import java.time.Instant
import java.time.format.DateTimeParseException
import org.json.*

internal class Persona(val nome: String, val indirizzo: String, /** Version of the picture; empty: there is none; null: the server doesn't say. */ val foto: String? = null) {
    constructor(j: JSONObject) : this(j.optString("name"), j.optString("address"), if (j.has("photo")) j.optString("photo") else null)
    val vista get() = nome.ifBlank { indirizzo }
    /** Da scrivere in un campo dei destinatari. */
    val intero get() = if (nome.isBlank()) indirizzo else "\"" + nome.replace("\\", "").replace("\"", "") + "\" <" + indirizzo + ">"
}
internal fun JSONObject.persone(k: String) = optJSONArray(k).oggetti().map(::Persona)
/** "Reply all" would write to more than one address, ours aside: as `aTutti` in web/src/replies.ts. */
internal fun aTutti(d: JSONObject, mio: (String) -> Boolean) = aTutti(d.persone("from"), d.persone("replyTo"), d.persone("to") + d.persone("cc"), mio)
internal fun aTutti(da: List<Persona>, rispondi: List<Persona>, altri: List<Persona>, mio: (String) -> Boolean): Boolean {
    val primi = if (da.any { mio(it.indirizzo) }) emptyList() else rispondi.ifEmpty { da }
    return (primi + altri).filter { !mio(it.indirizzo) }.map { it.indirizzo.lowercase() }.toSet().size > 1
}
internal fun istante(s: String?): Long = try { if (s == null) 0 else Instant.parse(s).toEpochMilli() } catch (e: DateTimeParseException) { 0 }

/** Dove sta un messaggio sul server. */
internal data class Rif(val casella: String, val cartella: String, val uid: Long, val validita: String) {
    constructor(j: JSONObject) : this(j.getString("accountId"), j.getString("folder"), j.getLong("uid"), j.getString("uidValidity"))
    fun json(): JSONObject = JSONObject().put("accountId", casella).put("folder", cartella).put("uid", uid).put("uidValidity", validita)
    val chiesta get() = "accountId=${Api.q(casella)}&folder=${Api.q(cartella)}&uid=$uid&uidValidity=${Api.q(validita)}"
}

internal data class Messaggio(
    val rif: Rif, val id: String?, val risponde: String?, val citati: List<String>, val oggetto: String, val da: List<Persona>, val a: List<Persona>,
    val data: Long, val anteprima: String, val letto: Boolean, val stella: Boolean, val bozza: Boolean, val allegati: Boolean, val gruppo: String,
    val risposto: Boolean = false, /** Quando torna, se è posticipato. */ val torna: Long = 0, /** Le aperture, se si era chiesto di saperle. */ val aperture: JSONObject? = null, /** Lo dice il server, solo in arrivo. */ val sembraSpam: Boolean = false, /** Id of its category. */ val argomento: String? = null,
) {
    constructor(j: JSONObject) : this(Rif(j), j.str("messageId"), j.str("inReplyTo"), j.optJSONArray("references").stringhe(), j.optString("subject"), j.persone("from"), j.persone("to"),
        istante(j.str("date")), j.optString("snippet"), j.optBoolean("seen"), j.optBoolean("flagged"), j.optBoolean("draft"), j.optBoolean("hasAttachments"), j.str("category") ?: "person", j.optBoolean("answered"), istante(j.str("snoozedUntil")), j.optJSONObject("reads"), j.optJSONArray("spam").stringhe().isNotEmpty(), j.str("topic"))
}

/** Una riga dell'elenco: il messaggio più nuovo di una conversazione, che la rappresenta tutta. */
internal class Riga(val testa: Messaggio, /** Tutta la conversazione, dal più vecchio. */ val filo: List<Messaggio>, /** Quelli in questa cartella: le azioni valgono per loro. */ val membri: List<Messaggio>) {
    val letta get() = membri.all { it.letto }
    val stella get() = membri.any { it.stella }
    val allegati get() = filo.any { it.allegati }
    /** Una conversazione a cui hai risposto è di persone, chiunque scriva. */
    val gruppo get() = if (filo.any { it.rif.cartella != testa.rif.cartella }) "person" else testa.gruppo
}

/** Raggruppa i messaggi in conversazioni, con le stesse regole di shared/threads.ts. */
internal object Conversazioni {
    private val PREFISSO = Regex("^\\s*(?:(?:re|aw|sv|antw|vs|fwd?|wg|tr|rif|ref)(?:\\[\\d+\\])?\\s*:|\\[[^\\]]{1,40}\\])\\s*", RegexOption.IGNORE_CASE)
    fun oggettoBase(o: String): String {
        var s = o
        while (true) { val n = PREFISSO.replaceFirst(s, ""); if (n == s) break; s = n }
        return s.replace(Regex("\\s+"), " ").trim().lowercase()
    }
    fun raggruppa(elenco: List<Messaggio>, altri: List<Messaggio>, unisci: Boolean = true): List<Riga> {
        val tutti = LinkedHashMap<Rif, Messaggio>()
        for (m in elenco) tutti.putIfAbsent(m.rif, m)
        val primi = tutti.size
        if (!unisci) return tutti.values.map { Riga(it, listOf(it), listOf(it)) }
        for (m in altri) tutti.putIfAbsent(m.rif, m)
        val l = tutti.values.toList()
        val su = IntArray(l.size) { it }
        fun radice(x: Int): Int { var i = x; while (su[i] != i) { su[i] = su[su[i]]; i = su[i] }; return i }
        val per = HashMap<Triple<String, String, String>, Int>()
        l.forEachIndexed { i, m ->
            val o = oggettoBase(m.oggetto)
            for (id in (listOfNotNull(m.id, m.risponde) + m.citati)) { val altro = per.putIfAbsent(Triple(m.rif.casella, o, id), i); if (altro != null) su[radice(i)] = radice(altro) }
        }
        val gruppi = l.indices.groupBy(::radice)
        val fatti = HashSet<Int>()
        return (0 until primi).filter { fatti.add(radice(it)) }.map { i ->
            val testa = l[i]
            val g = gruppi.getValue(radice(i)).map { l[it] }
            val (qui, altrove) = g.partition { it.rif.cartella == testa.rif.cartella }
            // Lo stesso messaggio può stare in due cartelle (scritto a sé stessi): si mostra una volta.
            val visti = HashSet<String>()
            Riga(testa, (qui + altrove).filter { it.id == null || visti.add(it.id) }.sortedWith(compareBy({ it.data }, { it.rif.uid })), qui)
        }
    }
    /** Chi ha scritto: "Ada Lovelace" da sola, "Ada, io" in più persone. */
    fun chi(filo: List<Messaggio>, mio: (String) -> Boolean, io: String): String {
        val g = filo.mapNotNull { it.da.firstOrNull() }.distinctBy { if (mio(it.indirizzo)) "" else it.indirizzo.lowercase() }
        if (g.size == 1) return if (mio(g[0].indirizzo)) io else g[0].vista
        val n = g.map { if (mio(it.indirizzo)) io else it.nome.trim().ifEmpty { it.indirizzo.substringBefore('@') }.split(Regex("\\s+"))[0].removeSuffix(",") }
        return if (n.size > 3) n.take(2).joinToString(", ") + " … " + n.last() else n.joinToString(", ")
    }
}

internal class Cartella(j: JSONObject) { val percorso: String = j.getString("path"); val nome: String = j.optString("name"); val uso = j.str("specialUse"); val apribile = j.optBoolean("selectable", true); val nonLetti = j.optInt("unread"); val dentro = j.optString("parentPath").let { if (it.isEmpty()) 0 else 1 + it.count { c -> c.toString() == j.optString("delimiter") } } }
internal class Casella(/** Così com'è sul server, per modificarla. */ val dati: JSONObject) {
    val id: String = dati.getString("id"); val nome: String = dati.optString("name"); val email: String = dati.optString("email"); var cartelle: List<Cartella>? = null; var errore: String? = null
    val colore = try { android.graphics.Color.parseColor(dati.optString("color")) } catch (e: IllegalArgumentException) { Vista.BLU }
    fun ordinate() = cartelle.orEmpty().sortedBy { ORDINE.indexOf(it.uso).let { n -> if (n < 0) 99 else n } }
    val daLeggere get() = daLeggere("inbox")
    fun daLeggere(uso: String) = cartelle.orEmpty().find { it.uso == uso }?.nonLetti ?: 0
    private companion object { val ORDINE = listOf("inbox", "snoozed", "drafts", "sent", "archive", "junk", "trash") }
}

/** Quale elenco si guarda; `casella` null = la posta in arrivo di tutte, o una delle cartelle di tutte insieme (UNICHE). */
internal data class Dove(val casella: String? = null, val cartella: String = "INBOX", val cerca: String = "", val nonLetti: Boolean = false) {
    /** A folder of all mailboxes together: sent, drafts, spam, trash or starred. */
    val unica get() = casella == null && cartella in UNICHE
    /** The inbox of every mailbox together: where the app starts. */
    val arrivoUnico get() = casella == null && !unica && argomento == null
    /** The id of the category shown, whose messages come from any folder. */
    val argomento get() = if (casella == null && cartella.startsWith(ARGOMENTO)) cartella.removePrefix(ARGOMENTO) else null
    /** Not the inbox of all mailboxes: the server must be told which list it is. */
    val insieme get() = casella == null && !arrivoUnico
    val uso get() = if (casella == null) (UNICHE[cartella]?.first ?: if (argomento != null) "topic" else "inbox") else Posta.uso(casella, cartella)
    companion object {
        /** As in web/src/routing.ts: each mailbox has its own name for the folder. */
        const val INVIATI = "\\Sent"; const val SPAM = "\\Junk"; const val CESTINO = "\\Trash"; const val BOZZE = "\\Drafts"
        /** The starred messages of every folder: here each message has its own. */
        const val STELLE = "\\Flagged"
        const val ARGOMENTO = "\\Topic:"
        /** What each one is for, and its address in the web page. */
        val UNICHE = mapOf(INVIATI to ("sent" to "sent"), SPAM to ("junk" to "spam"), CESTINO to ("trash" to "trash"), BOZZE to ("drafts" to "drafts"), STELLE to ("flagged" to "starred"))
    }
}

/** La posta tenuta in memoria finché vive l'app; su disco c'è solo ciò che tiene `Scorta`, cifrato. */
internal object Posta {
    var io: JSONObject? = null
    var caselle: List<Casella> = emptyList()
    /** La posta che deve ancora partire. */
    var uscita: List<JSONObject> = emptyList()
    /** Starred messages still to read. */
    var stelle = 0
    /** The categories; none if they are off or the server is older. */
    var argomenti: List<Argomento> = emptyList(); /** The server is still sorting the mail into categories. */ var prepara = false
    /** How many are still to read where they are counted; zero elsewhere. */
    fun daLeggere(d: Dove) = when {
        d.argomento != null -> argomenti.find { it.id == d.argomento }?.nuovi ?: 0
        d.unica -> when (d.cartella) { Dove.STELLE -> stelle; Dove.SPAM -> caselle.sumOf { it.daLeggere("junk") }; else -> 0 }
        d.casella == null -> caselle.sumOf { it.daLeggere }
        else -> caselle.find { it.id == d.casella }?.cartelle?.find { it.percorso == d.cartella }?.takeIf { it.uso !in listOf("sent", "drafts", "snoozed") }?.nonLetti ?: 0
    }
    /** False with a server that doesn't have the newer lists yet (starred, spam and trash of all mailboxes, pixels). */
    var recente = true
    /** The server knows all drafts together and how to stop tracking: older ones would answer something else. */
    val sa225 get() = almeno(io?.optString("version").orEmpty(), "0.22.5")
    fun almeno(v: String, minima: String): Boolean {
        val (a, b) = listOf(v, minima).map { s -> s.split(".").map { it.toIntOrNull() ?: return false } }
        for (i in 0 until maxOf(a.size, b.size)) { val c = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0); if (c != 0) return c > 0 }
        return true
    }
    var dove = Dove()
    var messaggi: List<Messaggio> = emptyList()
    var altri: List<Messaggio> = emptyList()
    var cursore: String? = null
    /** Vero quando di questo elenco è arrivata almeno una risposta: solo allora si può dire che è vuoto. */
    var arrivata = false
    /** Le righe già lette restano al loro posto finché si guarda questo elenco. */
    val tieni = HashSet<Rif>()
    /** La conversazione aperta. */
    var aperta: Riga? = null
    val letti = object : LinkedHashMap<Rif, JSONObject>(16, .75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<Rif, JSONObject>) = size > 12 }

    val preferenze: JSONObject get() = io?.optJSONObject("preferences") ?: JSONObject()
    /** I siti da cui si può entrare senza password su questo server: google, microsoft. */
    val accessi: List<String> get() = io?.optJSONArray("oauth").stringhe()
    fun mio(indirizzo: String) = caselle.any { it.email.equals(indirizzo, true) }
    fun uso(casella: String?, cartella: String) = if (cartella == "INBOX") "inbox" else caselle.find { it.id == casella }?.cartelle?.find { it.percorso == cartella }?.uso
    /** Latest searches, newest first: the server keeps them, the same for every device. */
    var ricerche: List<String> = emptyList()
    /** Something changed how messages look: the ones kept are old. */
    fun scorda(c: android.content.Context) { letti.clear(); Scorta.svuota(c) }
    fun dimentica(c: android.content.Context) { io = null; Scorta.svuota(c); ricerche = emptyList(); Foto.dimentica(c.applicationContext); uscita = emptyList(); caselle = emptyList(); stelle = 0; argomenti = emptyList(); prepara = false; recente = true; svuota(Dove()) }
    fun svuota(d: Dove) { dove = d; messaggi = emptyList(); altri = emptyList(); cursore = null; arrivata = false; tieni.clear(); aperta = null; letti.clear() }
}
