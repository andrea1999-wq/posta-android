package it.posta.app

import android.content.Context
import android.net.ConnectivityManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.*

/**
 * The mail of the last days kept on this phone, to be read when the server can't be reached. Encrypted with a key that only
 * this phone's own store can open; it goes away on signing out, and when the server says the sign-in is no longer valid.
 */
internal object Scorta {
    val GIORNI = listOf(7, 30, 90)
    /** Beyond this no more messages are fetched. */
    private const val PESO = 400L shl 20
    private const val GRANDE = 4 shl 20
    const val ALLEGATO = 15 shl 20
    private const val GIORNO = 24 * 3600_000L
    /** On a connection that is paid for, at most these at a time. */
    private const val POCHI = 40

    private class Voce(val j: String, val data: Long) { val m by lazy(LazyThreadSafetyMode.PUBLICATION) { Messaggio(JSONObject(j)) } }
    private var cassa: Cassa? = null
    private var voci: HashMap<Rif, Voce>? = null
    private var cambiate = false
    private val filo = Executors.newSingleThreadExecutor()
    private val gira = AtomicBoolean()
    private var intera = 0L
    @Volatile private var prossima = 0L
    /** For the tests: on the PC there is no Android key store. */
    internal var chiaveDiProva: ByteArray? = null

    /** The last request didn't reach the server. */
    @Volatile var staccato = false; private set

    fun accesa(c: Context) = Dati.di(c).getBoolean("scorta", true)
    fun giorni(c: Context) = Dati.di(c).getInt("scortaGiorni", 30).let { if (it in GIORNI) it else 30 }
    fun accendi(c: Context, si: Boolean) { Dati.di(c).edit().putBoolean("scorta", si).commit(); if (si) aggiorna(c, true) else FILI { svuota(c) } }
    fun giorni(c: Context, n: Int) { Dati.di(c).edit().putInt("scortaGiorni", n).commit(); aggiorna(c, true) }
    /** When the server last answered with the list. */
    fun ora(c: Context) = Dati.di(c).getLong("scortaOra", 0)
    fun peso(c: Context) = apri(c)?.peso ?: 0
    private fun FILI(f: () -> Unit) = Schermata.FILI.execute(f)
    private fun taglio(c: Context) = System.currentTimeMillis() - giorni(c) * GIORNO

    // ---- the key and the files -----------------------------------------------------------------------

    private fun dove(c: Context) = File(c.noBackupFilesDir, "scorta")
    @Synchronized private fun apri(c: Context): Cassa? {
        if (!accesa(c) || Dati.accesso(c) == null) return null
        cassa?.let { if (it.dir == dove(c)) return it else { cassa = null; voci = null; cambiate = false } }
        val k = chiaveDiProva ?: try { chiave(c) } catch (e: Exception) { Log.w("Posta", "scorta senza chiave: $e"); null } ?: return null
        return Cassa(dove(c), k).also { cassa = it }
    }
    /** The key of the files, itself locked by one that never leaves Android's store. Without that store nothing is kept. */
    private fun chiave(c: Context): ByteArray? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; val nome = "scorta"
        val chiusa = Dati.di(c).getString("scortaChiave", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        val k = ks.getKey(nome, null) as? SecretKey
        if (chiusa != null && k != null) try {
            return Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, chiusa, 0, 12)); doFinal(chiusa, 12, chiusa.size - 12) }
        } catch (e: GeneralSecurityException) { Log.w("Posta", "chiave della scorta da rifare: $e") }
        dove(c).deleteRecursively()
        val nuova = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(nome, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()); generateKey()
        }
        val b = ByteArray(32).also(SecureRandom()::nextBytes)
        val x = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, nuova) }
        Dati.di(c).edit().putString("scortaChiave", Base64.encodeToString(x.iv + x.doFinal(b), Base64.NO_WRAP)).commit()
        return b
    }
    /** Nothing stays, and the key that opened it neither. */
    @Synchronized fun svuota(c: Context) {
        cassa?.svuota() ?: dove(c).deleteRecursively()
        cassa = null; voci = null; cambiate = false; intera = 0
        val d = Dati.di(c); if (d.contains("scortaChiave") || d.contains("scortaOra")) d.edit().remove("scortaChiave").remove("scortaOra").commit()
    }

    // ---- with and without the server -----------------------------------------------------------------

    /** The server isn't there, or whoever stands before it says so. */
    fun assente(e: Throwable) = if (e is Api.Errore) e.stato in 502..504 else e is IOException && e !is Occupata
    private class Occupata : IOException("scorta cambiata")
    fun arrivato() { if (staccato) { staccato = false; Schermata.novita() } }
    fun perso(e: Throwable) { if (assente(e)) staccato = true }

    /** Asks the server and keeps the answer; without the server, the one of last time. */
    fun testo(c: Context, percorso: String, tempo: Int = 30_000, gruppo: String = "risposte"): String {
        // Opened before asking: if one signs out meanwhile, the answer isn't written anywhere.
        val q = apri(c)
        return try { Api.testo(c, "GET", percorso, tempo = tempo).also { t -> tieni(q, gruppo, percorso, t.toByteArray()) } }
        catch (e: IOException) { (if (assente(e)) q?.prendi(gruppo, percorso) else null)?.let { String(it) } ?: throw e }
    }
    fun ogg(c: Context, percorso: String, tempo: Int = 30_000) = JSONObject(testo(c, percorso, tempo))
    fun lista(c: Context, percorso: String) = JSONArray(testo(c, percorso)).oggetti()
    /** The answer of last time, without asking. */
    fun nota(c: Context, percorso: String): String? = apri(c)?.prendi("risposte", percorso)?.let { String(it) }
    private fun tieni(q: Cassa?, g: String, n: String, b: ByteArray) { if (b.size <= ALLEGATO) try { q?.metti(g, n, b) } catch (e: IOException) { Log.w("Posta", "scorta non scritta: $e") } }
    private fun gruppo(r: Rif) = "m" + r.chiesta

    // ---- messages --------------------------------------------------------------------------------------

    @Synchronized private fun tutte(c: Context): HashMap<Rif, Voce>? {
        val q = apri(c) ?: return null
        voci?.let { return it }
        val h = HashMap<Rif, Voce>()
        q.prendi("indice", "indice")?.let { b -> try { for (j in JSONArray(String(b)).oggetti()) h[Rif(j)] = Voce(j.toString(), istante(j.str("date"))) } catch (e: JSONException) { Log.w("Posta", "indice da rifare") } }
        voci = h; return h
    }
    @Synchronized private fun salva(c: Context) {
        if (!cambiate) return
        val q = apri(c) ?: return; val v = voci ?: return; cambiate = false
        try { q.metti("indice", "indice", v.values.joinToString(",", "[", "]") { it.j }.toByteArray()) } catch (e: IOException) { Log.w("Posta", "indice non scritto: $e") }
    }
    /** The rows of a list just arrived from the server. */
    fun ricorda(c: Context, vararg elenchi: JSONArray?) { val t = taglio(c); synchronized(this) {
        val v = tutte(c) ?: return
        for (l in elenchi) for (j in l.oggetti()) { val d = istante(j.str("date")); if (d >= t) { val s = j.toString(); val r = Rif(j); if (v[r]?.j != s) { v[r] = Voce(s, d); cambiate = true } } }
    } }
    /** Moved or deleted: not to be seen again without the server. */
    fun togli(c: Context, l: Collection<Rif>) {
        synchronized(this) { val v = tutte(c) ?: return; for (r in l) if (v.remove(r) != null) cambiate = true }
        apri(c)?.togli(l.map(::gruppo)); salva(c)
    }
    /** 2026-12-01, 1/12/2026 or 1.12.26, as the server reads them (query.rs). */
    fun giorno(s: String): Long? {
        val n = Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})").matchEntire(s)?.groupValues?.drop(1) ?: Regex("(\\d{1,2})[./-](\\d{1,2})[./-](\\d{2}|\\d{4})").matchEntire(s)?.groupValues?.drop(1)?.reversed() ?: return null
        val a = n[0].toInt() + if (n[0].length == 2) 2000 else 0
        return try { java.time.LocalDate.of(a, n[1].toInt(), n[2].toInt()).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() } catch (e: java.time.DateTimeException) { null }
    }
    private fun piana(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
    /** What the phone has of a list, newest first; and the rest of the conversations. */
    fun elenco(c: Context, d: Dove): Pair<List<Messaggio>, List<Messaggio>>? {
        val v = synchronized(this) { (tutte(c) ?: return null).values.toList() }.map { it.m }
        val f = Filtro.entries.associateWith { it.valore(d.cerca) }
        val parole = piana(Filtro.entries.fold(d.cerca) { q, x -> x.senza(q) }).replace("\"", "").split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun giorno(x: Filtro) = f[x]?.let { giorno(it) }
        val dopo = giorno(Filtro.DOPO); val prima = giorno(Filtro.PRIMA)
        fun gente(l: List<Persona>) = piana(l.joinToString(" ") { it.nome + " " + it.indirizzo })
        fun passa(m: Messaggio) = f[Filtro.DA].let { it == null || piana(it) in gente(m.da) } && f[Filtro.A].let { it == null || piana(it) in gente(m.a) } && f[Filtro.OGGETTO].let { it == null || piana(it) in piana(m.oggetto) } &&
            (f[Filtro.ALLEGATI] == null || m.allegati) && (f[Filtro.NON_LETTI] == null || !m.letto) && (f[Filtro.STELLA] == null || m.stella) && (dopo == null || m.data >= dopo) && (prima == null || m.data < prima)
        val (qui, altri) = v.partition { m ->
            (if (d.argomento != null) m.argomento == d.argomento else if (d.cartella == Dove.STELLE && d.unica) m.stella else if (d.unica) Posta.uso(m.rif.casella, m.rif.cartella) == d.uso
            else if (d.casella == null) m.rif.cartella == "INBOX" else m.rif.casella == d.casella && m.rif.cartella == d.cartella) && (!d.nonLetti || !m.letto)
        }
        val l = if (d.cerca.isBlank()) qui else qui.filter(::passa).filter { m ->
            val s = piana(m.oggetto + " " + m.anteprima) + " " + gente(m.da + m.a)
            val mancano = parole.filter { it !in s }; mancano.isEmpty() || corpo(c, m.rif)?.optString("text")?.let(::piana)?.let { t -> mancano.all { it in t } } == true
        }
        return l.sortedWith(compareByDescending<Messaggio> { it.data }.thenByDescending { it.rif.uid }) to altri.filter { Posta.uso(it.rif.casella, it.rif.cartella) !in listOf("trash", "junk", "drafts") }
    }
    /** A message kept here. */
    fun corpo(c: Context, r: Rif): JSONObject? = apri(c)?.prendi(gruppo(r), "corpo")?.let { try { JSONObject(String(it)) } catch (e: JSONException) { null } }
    /** One read now: the copy with the images it was seen with, if it isn't too big. */
    fun letto(c: Context, r: Rif, j: JSONObject) { val q = apri(c) ?: return; Schermata.FILI.execute { val b = j.toString().toByteArray(); if (istante(j.str("date")) >= taglio(c)) { if (b.size <= GRANDE) tieni(q, gruppo(r), "corpo", b) } } }
    /** Something of a message: an attachment, or the message inside it. */
    fun pezzo(c: Context, r: Rif, percorso: String, tempo: Int) = JSONObject(testo(c, percorso, tempo, gruppo(r)))
    /** The bytes of an attachment, from the server or kept from when it was opened. `chiesta`: as in Rif.chiesta, followed by which one. */
    fun allegato(c: Context, chiesta: String): java.io.InputStream {
        val g = "m" + chiesta.split('&').take(4).joinToString("&"); val n = "allegato?$chiesta"; val q = apri(c)
        val h = try { Api.apri(c, "GET", "/api/attachment?$chiesta", tempo = 120_000) } catch (e: IOException) { return (if (assente(e)) q?.prendi(g, n) else null)?.inputStream() ?: throw e }
        val s = h.inputStream
        if (q == null || h.contentLengthLong !in 0..ALLEGATO.toLong()) return s
        val b = s.use { it.readBytes() }
        tieni(q, g, n, b); return b.inputStream()
    }

    // ---- keeping up ------------------------------------------------------------------------------------

    /** In the background: the lists of the last days, then the messages still missing. `subito`: also if it was done a moment ago. */
    fun aggiorna(c: Context, subito: Boolean = false, nuova: Boolean = false) {
        val a = c.applicationContext; val ora = android.os.SystemClock.elapsedRealtime()
        if (subito) intera = 0
        if (!accesa(a) || !subito && !nuova && ora < prossima || !gira.compareAndSet(false, true)) return
        prossima = ora + 120_000
        filo.execute { gira.set(false); try { gira(a) } catch (e: Exception) { Log.i("Posta", "scorta: $e") } finally { salva(a) } }
    }
    private fun gira(c: Context) {
        val q = apri(c) ?: return
        val io = JSONObject(testo(c, "/api/me")); if (staccato) return
        for (p in listOf("/api/accounts", "/api/folders", "/api/topics", "/api/starred/unread")) try { testo(c, p, 60_000) } catch (e: Api.Uscito) { throw e } catch (e: Api.Errore) { }
        val tutta = System.currentTimeMillis() - intera > 3600_000L; val taglio = taglio(c)
        if (tutta) { val bene = leggi(c, "INBOX", taglio) and leggi(c, Dove.INVIATI, taglio); intera = System.currentTimeMillis() - if (bene) 0 else 45 * 60_000L } else pagina(c, "INBOX", null)
        val via = synchronized(this) { val v = tutte(c) ?: return; v.filterValues { it.data < taglio }.keys.toList() }
        togli(c, via); salva(c)
        q.sfoltisci(taglio, synchronized(this) { tutte(c)?.keys?.map(::gruppo).orEmpty() } + "indice" + "risposte")
        // An older server has no way to hand them out without taking them as opened.
        if (io.optBoolean("offline")) corpi(c, q)
    }
    private fun pagina(c: Context, cartella: String, cursore: String?): JSONObject {
        val q = apri(c)
        val j = Api.ogg(c, "GET", "/api/messages?limit=100" + (if (cartella == "INBOX") "" else "&folder=" + Api.q(cartella)) + (if (cursore == null) "" else "&cursor=" + Api.q(cursore)), tempo = 60_000)
        if (q == null || apri(c) !== q) throw Occupata()
        ricorda(c, j.optJSONArray("messages"), j.optJSONArray("related")); arrivati(c); return j
    }
    fun arrivati(c: Context) = Dati.di(c).edit().putLong("scortaOra", System.currentTimeMillis()).apply()
    /** All the pages, back to the day; what the server no longer has there goes from here too. */
    private fun leggi(c: Context, cartella: String, taglio: Long): Boolean {
        val inizio = synchronized(this) { tutte(c)?.keys?.toSet() } ?: return false
        val visti = HashSet<Rif>(); val male = HashSet<String>(); var cursore: String? = null; var pagine = 0
        while (true) {
            val j = pagina(c, cartella, cursore)
            if (j.optBoolean("reset") || j.optBoolean("stale")) return false
            j.optJSONArray("errors").oggetti().forEach { male += it.optString("accountId") }; male += j.optJSONArray("pending").stringhe()
            val l = j.optJSONArray("messages").oggetti(); l.forEach { visti += Rif(it) }
            cursore = j.str("cursor")
            if (cursore == null || l.isNotEmpty() && l.all { istante(it.str("date")) < taglio }) break
            if (++pagine > 60) return false
        }
        val uso = if (cartella == "INBOX") "inbox" else "sent"
        val caselle = JSONArray(testo(c, "/api/folders")).oggetti().associate { f -> f.getString("accountId") to f.optJSONArray("folders").oggetti().filter { it.str("specialUse") == uso || uso == "inbox" && it.optString("path") == "INBOX" }.map { it.getString("path") } }
        // Only among those already here when it began: one arrived meanwhile isn't missing, it is new.
        togli(c, inizio.filter { it !in visti && it.casella !in male && it.cartella in caselle[it.casella].orEmpty() })
        return male.isEmpty()
    }
    private fun corpi(c: Context, q: Cassa) {
        val rete = c.getSystemService(ConnectivityManager::class.java)
        val mancano = synchronized(this) { tutte(c)?.entries?.map { it.key to it.value.data }.orEmpty() }.filter { (r, _) -> !q.ha(gruppo(r), "corpo") && !q.ha(gruppo(r), "no") }.sortedByDescending { it.second }
        var fatti = 0; var male = 0
        for ((r, _) in mancano) {
            if (!accesa(c) || staccato || rete.isActiveNetworkMetered && fatti >= POCHI) return
            if (fatti % 50 == 0 && (q.peso > PESO || c.noBackupFilesDir.usableSpace < 300L shl 20)) return
            try {
                val t = Api.testo(c, "GET", "/api/offline/message?" + r.chiesta, tempo = 75_000).toByteArray()
                // Too big to keep: from here on it isn't asked again.
                if (t.size > GRANDE) q.metti(gruppo(r), "no", ByteArray(0)) else { q.metti(gruppo(r), "corpo", t); busta(c, r, JSONObject(String(t))) }
                male = 0
            } catch (e: Api.Uscito) { throw e } catch (e: Api.Errore) { if (assente(e)) return; if (e.scaduto || e.stato == 404) togli(c, listOf(r)) else if (++male > 5) return }
            fatti++; Thread.sleep(120)
        }
    }
    /** Certified mail: what matters is the message inside the envelope. */
    private fun busta(c: Context, r: Rif, d: JSONObject) { val via = Pec.originale(d)?.let(Pec::via) ?: return; try { testo(c, Pec.percorso(r, via), 75_000, gruppo(r)) } catch (e: Api.Uscito) { throw e } catch (e: Api.Errore) { } }
}

/** Where the message inside a certified one is. As on the server (message.rs). */
internal object Pec {
    fun eEml(x: JSONObject) = x.optString("mimeType") == "message/rfc822" || x.optString("filename").endsWith(".eml", true)
    fun originale(d: JSONObject): JSONObject? {
        val pec = d.optJSONObject("pec") ?: return null; if (pec.optString("kind") == "receipt") return null
        val l = d.optJSONArray("attachments").oggetti(); return l.find { it.optString("filename").equals("postacert.eml", true) } ?: l.find(::eEml)
    }
    fun via(x: JSONObject) = x.str("part")?.let { "part=" + Api.q(it) } ?: "index=${x.getInt("index")}"
    fun percorso(r: Rif, strada: String) = "/api/eml?${r.chiesta}&$strada"
}
