package it.posta.app

import java.time.*

/**
 * Folders, filters and searches among the copy, as web/src/offline/search.ts: what the server does with the real mail.
 */
internal object Find {
    /** 2026-12-01, 1/12/2026 or 1.12.26. */
    fun dayOf(t: String): Long? {
        val n = t.split('-', '/', '.').map { it.toIntOrNull() ?: return null }
        if (n.size != 3) return null
        val (y, d) = if (n[0] > 99) n[0] to n[2] else (if (n[2] < 100) n[2] + 2000 else n[2]) to n[0]
        return try {
            LocalDate.of(y, n[1], d).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (e: DateTimeException) {
            null
        }
    }

    private fun foldAccents(s: String) = MailFilter.foldAccents(s)

    private fun people(l: List<Person>) = foldAccents(l.joinToString(" ") { it.label + " " + it.address })

    /**
     * The messages of a view, newest first, and the rest of the conversations. `text`: a message's own words, for
     * searching.
     */
    fun pick(rows: List<Message>, d: Where, text: (MailRef) -> String): Pair<List<Message>, List<Message>> {
        fun of(m: Message) = Mail.usage(m.mailRef.mailbox, m.mailRef.folder)
        fun inView(m: Message) =
            if (d.mailbox != null) m.mailRef.mailbox == d.mailbox && m.mailRef.folder == d.folder
            else
                when (val u = d.usage) {
                    "flagged" -> m.star
                    "inbox" -> m.mailRef.folder == "INBOX"
                    "topic" -> m.topic == d.topic
                    else -> of(m) == u
                }
        fun value(f: MailFilter) = f.amount(d.search)?.let(::foldAccents)
        val words =
            foldAccents(MailFilter.entries.fold(d.search) { q, f -> f.without(q) })
                .split(Regex("\\s+"))
                .map { it.trim('"') }
                .filter { it.isNotEmpty() }
        val from = value(MailFilter.FROM)
        val to = value(MailFilter.A)
        val subject = value(MailFilter.SUBJECT)
        val mailbox = value(MailFilter.MAILBOX)
        val after = value(MailFilter.AFTER)?.let(::dayOf)
        val before = value(MailFilter.BEFORE)?.let(::dayOf)
        val notRead = d.notRead || value(MailFilter.NOT_READ) != null
        val star = value(MailFilter.STAR) != null
        val attached = value(MailFilter.ATTACHMENTS) != null
        fun matches(m: Message): Boolean {
            if (notRead && m.read || star && !m.star || attached && !m.attachments) return false
            if (
                mailbox != null &&
                    Mail.mailboxes.none {
                        it.id == m.mailRef.mailbox && mailbox in foldAccents(it.label + " " + it.email)
                    }
            )
                return false
            if (
                from != null && from !in people(m.from) ||
                    to != null && to !in people(m.a) ||
                    subject != null && subject !in foldAccents(m.subjectLine)
            )
                return false
            if (after != null && m.data < after || before != null && m.data >= before) return false
            val near = foldAccents(m.subjectLine + " " + m.preview) + " " + people(m.from) + " " + people(m.a)
            val missing = words.filter { it !in near }
            return missing.isEmpty() || foldAccents(text(m.mailRef)).let { b -> missing.all { it in b } }
        }
        val (here, others) = rows.partition { inView(it) && matches(it) }
        return here.sortedWith(compareByDescending<Message> { it.data }.thenByDescending { it.mailRef.uid }) to
            others.filter { of(it) !in listOf("trash", "junk", "drafts") }
    }
}
