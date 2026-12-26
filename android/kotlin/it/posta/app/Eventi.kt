package it.posta.app

import java.time.*
import java.time.temporal.ChronoUnit
import org.json.*

/** Una voce del calendario, come la dà il server; quelle che si ripetono arrivano già una per volta. */
internal class Evento(j: JSONObject) {
    val calendario: String = j.getString("calendarId"); val href: String = j.optString("href"); val etag = j.str("etag"); val inizio: String = j.getString("start"); val fine: String = j.getString("end")
    val titolo: String = j.optString("title"); val intero = j.optBoolean("allDay"); val luogo: String = j.optString("location"); val note: String = j.optString("description")
    val cambia = j.optBoolean("editable"); val forse = j.optBoolean("tentative"); val siRipete = j.optBoolean("recurring"); val ripeti = j.str("repeat"); val finoAl = j.str("repeatUntil"); val volta = j.str("recurrenceId")
    val organizza = j.str("organizer"); val invitati = j.optJSONArray("attendees").stringhe()
    val da: ZonedDateTime get() = Instant.parse(inizio).atZone(ZoneId.systemDefault())
    val a: ZonedDateTime get() = Instant.parse(fine).atZone(ZoneId.systemDefault())
    /** Primo e ultimo giorno occupati. */
    val giorni: Pair<LocalDate, LocalDate> by lazy {
        if (intero) { val p = LocalDate.parse(inizio.take(10)); val u = LocalDate.parse(fine.take(10)).minusDays(1); p to maxOf(p, u) }
        // Chi finisce a mezzanotte non occupa il giorno dopo.
        else da.toLocalDate() to maxOf(da, a.minusNanos(1_000_000)).toLocalDate()
    }
    fun bersaglio(): JSONObject = JSONObject().put("calendarId", calendario).put("href", href).put("etag", etag ?: JSONObject.NULL).put("recurrenceId", volta ?: JSONObject.NULL).put("occurrence", inizio)
}

/** Conti del calendario, gli stessi di web/src/calendario.ts. */
internal object Giorni {
    /** La settimana comincia di lunedì. */
    fun lunedi(g: LocalDate): LocalDate = g.minusDays(g.dayOfWeek.value - 1L)
    fun fila(da: LocalDate, n: Int) = (0 until n).map { da.plusDays(it.toLong()) }
    /** Le settimane intere che coprono il mese. */
    fun mese(g: LocalDate): List<LocalDate> { val da = lunedi(g.withDayOfMonth(1)); val fine = g.withDayOfMonth(g.lengthOfMonth()); val n = ChronoUnit.DAYS.between(da, fine).toInt() + 1; return fila(da, (n + 6) / 7 * 7) }
    /** Gli eventi di un giorno: prima quelli di tutto il giorno, poi per ora. */
    fun eventi(l: List<Evento>, g: LocalDate) = l.filter { g in it.giorni.first..it.giorni.second }.sortedWith(compareBy({ !it.intero }, { it.inizio }, { it.titolo }))

    class Posto(val evento: Evento, /** Minuti dall'inizio del giorno. */ val da: Int, val a: Int) { var colonna = 0; var colonne = 1 }
    /** Eventi a ore di un giorno, affiancati quando si accavallano. */
    fun posti(l: List<Evento>, g: LocalDate): List<Posto> {
        fun minuti(t: ZonedDateTime) = t.toLocalDate().let { if (it == g) t.hour * 60 + t.minute else if (it < g) 0 else 1440 }
        val tutti = eventi(l, g).filter { !it.intero }.map { val da = minuti(it.da); Posto(it, da, minOf(1440, maxOf(minuti(it.a), da + 20))) }.sortedWith(compareBy({ it.da }, { -it.a }))
        var gruppo = ArrayList<Posto>(); var fine = 0
        fun chiudi() { val n = gruppo.maxOfOrNull { it.colonna + 1 } ?: 0; gruppo.forEach { it.colonne = n }; gruppo = ArrayList() }
        for (p in tutti) {
            if (p.da >= fine) chiudi()
            val prese = gruppo.filter { it.a > p.da }.mapTo(HashSet()) { it.colonna }
            while (p.colonna in prese) p.colonna++
            fine = if (gruppo.isEmpty()) p.a else maxOf(fine, p.a)
            gruppo += p
        }
        chiudi(); return tutti
    }
}

/** Il modulo di un evento, come lo si scrive: qui l'ultimo giorno è compreso. `ripeti`: "", daily, weekly, monthly, yearly o custom. */
internal data class Modulo(
    val calendario: String, val titolo: String = "", val intero: Boolean = false, val dal: LocalDate, val alleDa: LocalTime, val al: LocalDate, val alleA: LocalTime,
    val luogo: String = "", val note: String = "", val ripeti: String = "", val finoAl: LocalDate? = null,
) {
    /** Spostando l'inizio si sposta anche la fine, così la durata resta. */
    fun conInizio(d: LocalDate, h: LocalTime): Modulo {
        if (intero) return copy(dal = d, alleDa = h, al = al.plusDays(ChronoUnit.DAYS.between(dal, d)))
        val durata = maxOf(Duration.ZERO, Duration.between(dal.atTime(alleDa), al.atTime(alleA))); val f = d.atTime(h).plus(durata)
        return copy(dal = d, alleDa = h, al = f.toLocalDate(), alleA = f.toLocalTime())
    }
    /** Che cosa non va, o null. `prima`: com'era, se l'evento c'è già. */
    fun errore(prima: Modulo?): String? = when {
        titolo.isBlank() -> "Dai un titolo all’evento."
        if (intero) al < dal else al.atTime(alleA) < dal.atTime(alleDa) -> "La fine viene prima dell’inizio."
        prima?.ripeti.isNullOrEmpty() && ripeti.isNotEmpty() && finoAl != null && finoAl < dal -> "La ripetizione finisce prima di cominciare."
        else -> null
    }
    fun json(prima: Modulo?, z: ZoneId = ZoneId.systemDefault()): JSONObject {
        fun ist(d: LocalDate, h: LocalTime) = d.atTime(h).atZone(z).toInstant().toString()
        val regola = ripeti.takeIf { it.isNotEmpty() && it != "custom" }
        val cambiata = prima != null && ripeti != "custom" && (ripeti != prima.ripeti || ripeti.isNotEmpty() && finoAl != prima.finoAl)
        return JSONObject().put("title", titolo.trim()).put("start", if (intero) dal.toString() else ist(dal, alleDa)).put("end", if (intero) al.plusDays(1).toString() else ist(al, alleA)).put("allDay", intero).put("tz", z.id)
            .put("location", luogo.trim()).put("description", note.trim()).put("repeat", regola ?: JSONObject.NULL).put("repeatUntil", if (regola != null && finoAl != null) finoAl.toString() else JSONObject.NULL).apply { if (cambiata) put("changeRepeat", true) }
    }
    companion object {
        /** Oggi si propone la prossima ora intera; gli altri giorni, le nove. */
        fun nuovo(calendario: String, g: LocalDate, adesso: LocalDateTime, alle: Int? = null): Modulo { val h = alle ?: if (g == adesso.toLocalDate()) minOf(23, adesso.hour + 1) else 9; val f = g.atTime(h, 0).plusHours(1); return Modulo(calendario, dal = g, alleDa = LocalTime.of(h, 0), al = f.toLocalDate(), alleA = f.toLocalTime()) }
        fun di(e: Evento): Modulo {
            val (p, u) = e.giorni; val fino = e.finoAl?.let { try { LocalDate.parse(it.take(10)) } catch (x: DateTimeException) { null } }
            return if (e.intero) Modulo(e.calendario, e.titolo, true, p, LocalTime.of(9, 0), u, LocalTime.of(10, 0), e.luogo, e.note, e.ripeti ?: "", fino)
            else Modulo(e.calendario, e.titolo, false, e.da.toLocalDate(), e.da.toLocalTime().withSecond(0).withNano(0), e.a.toLocalDate(), e.a.toLocalTime().withSecond(0).withNano(0), e.luogo, e.note, e.ripeti ?: "", fino)
        }
    }
}
