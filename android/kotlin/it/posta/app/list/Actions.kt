package it.posta.app

import org.json.*

/** The actions on messages: they show at once, and if the server says no everything goes back as it was. */
internal object Actions {
    /** Until the server has answered, a list just read could be old: it is not applied. */
    var inRunning = 0
        private set

    /** Grows with every action: a read started earlier no longer counts. */
    var turn = 0
        private set

    private fun submit(
        s: Screen,
        mailRef: List<MailRef>,
        deed: JSONObject,
        atOnce: (Message) -> Message?,
        said: String?,
    ) {
        if (mailRef.isEmpty()) return
        val before = Mail.messages
        val place = Mail.place
        val wanted = mailRef.toHashSet()
        fun change(l: List<Message>) = l.mapNotNull { if (it.mailRef in wanted) atOnce(it) else it }
        Mail.messages = change(before)
        Mail.rest = change(Mail.rest)
        val c = s.applicationContext
        inRunning++
        turn++
        Screen.THREADS.execute {
            val r =
                try {
                    Result.success(
                        Api.obj(
                                c,
                                "POST",
                                "/api/messages/actions",
                                JSONObject().put("messages", JSONArray(mailRef.map { it.json() })).put("action", deed),
                                60_000,
                            )
                            .also { Kept.acted(c, mailRef, deed) }
                    )
                } catch (e: Exception) {
                    Result.failure(e)
                }
            Screen.THREAD.post {
                inRunning--
                r.onSuccess { j ->
                        if (said != null) {
                            val u = j.optJSONArray("undo").subjects()
                            if (u.isEmpty()) Screen.say(said)
                            else Screen.say(said, Texts.of(c, "Annulla")) { callOff(it, u) }
                        }
                    }
                    .onFailure { e ->
                        if (e is Api.GoneOut) {
                            Screen.news()
                            return@onFailure
                        }
                        Screen.say(Api.explain(c, e as Exception))
                        if (place != Mail.place) return@onFailure
                        // Only this action's messages come back: the list may have changed in the meantime.
                        val of = before.filter { it.mailRef in wanted }.associateBy { it.mailRef }
                        val remainder = Mail.messages.map { of[it.mailRef] ?: it }
                        val already = remainder.mapTo(HashSet()) { it.mailRef }
                        Mail.messages =
                            (remainder + of.values.filter { it.mailRef !in already }).sortedByDescending { it.data }
                    }
                Screen.news()
            }
        }
    }

    private fun callOff(s: Screen, u: List<JSONObject>) =
        s.perform({
            for (x in u) {
                val v = x.getString("uidValidity")
                val uid = x.getJSONArray("uids")
                val m =
                    (0 until uid.length()).map {
                        MailRef(x.getString("accountId"), x.getString("folder"), uid.getLong(it), v).json()
                    }
                Api.text(
                    s,
                    "POST",
                    "/api/messages/actions",
                    JSONObject()
                        .put("messages", JSONArray(m))
                        .put("action", JSONObject().put("type", "move").put("destination", x.getString("restoreTo"))),
                    60_000,
                )
            }
        }) {
            turn++
            Screen.news()
        }

    /** Something was moved from another part of the app: it is said, and it can be undone. */
    fun after(s: Screen, said: String, undo: List<JSONObject>) {
        turn++
        Screen.news()
        if (undo.isEmpty()) s.notice(said) else s.notice(said, s.tr("Annulla")) { callOff(it, undo) }
    }

    /** Something changed on the server: what is being read now would be old. */
    fun altered() {
        turn++
        Screen.news()
    }

    private fun kind(t: String) = JSONObject().put("type", t)

    private fun usage(r: Row) = Mail.usage(r.head.mailRef.mailbox, r.head.mailRef.folder)

    private fun List<Row>.allRefs() = flatMap { r -> r.members.map { it.mailRef } }

    fun read(s: Screen, r: Row, yes: Boolean) = markRead(s, listOf(r), yes)

    fun markRead(s: Screen, l: List<Row>, yes: Boolean) {
        // "Unread" concerns only the last one: you have already seen the others of the conversation.
        val wanted = l.flatMap { r ->
            if (yes) r.members.filter { !it.read } else listOf(r.members.maxBy { it.data })
        }
        for (r in l) if (yes) Mail.keep += r.head.mailRef else Mail.keep -= r.head.mailRef
        submit(s, wanted.map { it.mailRef }, kind("seen").put("value", yes), { it.copy(read = yes) }, null)
    }

    fun star(s: Screen, r: Row, yes: Boolean) = stars(s, listOf(r), yes)

    fun stars(s: Screen, l: List<Row>, yes: Boolean) =
        submit(
            s,
            l.flatMap { r -> if (yes) listOf(r.head) else r.members.filter { it.star } }.map { it.mailRef },
            kind("flagged").put("value", yes),
            { it.copy(star = yes) },
            null,
        )

    fun archive(s: Screen, r: Row) = archive(s, listOf(r))

    fun archive(s: Screen, l: List<Row>) = submit(s, l.allRefs(), kind("archive"), { null }, s.tr("Archiviato"))

    fun discard(s: Screen, r: Row) = discard(s, listOf(r))

    fun discard(s: Screen, l: List<Row>) {
        fun erase() = submit(s, l.allRefs(), kind("delete"), { null }, s.tr("Eliminato"))
        if (l.any { usage(it) == "trash" })
            s.ask(
                s.tr("Eliminare per sempre?"),
                s.tr("Il messaggio non si potrà più recuperare."),
                s.tr("Elimina"),
                true,
            ) {
                erase()
                (s as? Reading)?.finish()
                s.repaint()
            }
        else erase()
    }

    fun moveTo(s: Screen, l: List<Row>, place: Folder) =
        submit(
            s,
            l.allRefs(),
            kind("move").put("destination", place.route),
            { null },
            s.tr("Spostato in {0}", s.folderName(place)),
        )

    fun snooze(s: Screen, l: List<Row>, moment: Long) =
        submit(
            s,
            l.allRefs(),
            kind("snooze").put("until", java.time.Instant.ofEpochMilli(moment).toString()),
            { null },
            s.tr("Posticipato a {0}", When.returning(s, moment)),
        )

    fun bringBack(s: Screen, r: Row) =
        submit(s, r.members.map { it.mailRef }, kind("unsnooze"), { null }, s.tr("Riportato nella posta in arrivo"))

    fun chooseFolder(s: Screen, l: List<Row>, after: () -> Unit) {
        val r = l.first().head.mailRef
        val mailbox = Mail.mailboxes.find { it.id == r.mailbox } ?: return
        s.choose(
            s.tr("Sposta in…"),
            mailbox
                .inOrder()
                .filter { it.openable && it.route != r.folder && it.usage != "snoozed" }
                .map { f ->
                    Screen.Entry(s.folderName(f), glyph(f.usage)) {
                        moveTo(s, l, f)
                        after()
                    }
                },
        )
    }

    /** Moves to spam, or back to the inbox. False if the mailbox has no such folder. */
    fun spam(s: Screen, l: List<Row>, yes: Boolean): Boolean {
        val place = l.map { r ->
            Mail.mailboxes
                .find { it.id == r.head.mailRef.mailbox }
                ?.folders
                ?.find { it.usage == if (yes) "junk" else "inbox" } ?: return false
        }
        l.zip(place).groupBy({ it.second }, { it.first }).forEach { (f, r) -> moveTo(s, r, f) }
        return true
    }

    fun glyph(usage: String?) =
        when (usage) {
            "inbox" -> R.drawable.i_inbox
            "sent" -> R.drawable.i_send
            "drafts" -> R.drawable.i_drafts
            "archive" -> R.drawable.i_archive
            "all" -> R.drawable.i_all
            "junk" -> R.drawable.i_spam
            "trash" -> R.drawable.i_delete
            "flagged" -> R.drawable.i_star
            "snoozed" -> R.drawable.i_alarm
            else -> R.drawable.i_folder
        }

    /** The smart mail group a sender goes into. */
    fun chooseGroup(s: Screen, who: Person, current: String?) {
        fun putIn(k: String?) =
            s.perform({
                Api.text(
                    s,
                    "POST",
                    "/api/categories",
                    JSONObject().put("address", who.address).put("category", k ?: JSONObject.NULL),
                )
            }) {
                turn++
                Mail.forget(s)
                Screen.news()
                s.notice(s.tr("Fatto: vale anche per i prossimi messaggi."))
            }
        val c = s.v.col
        s.choose(
            s.tr("Metti {0} in", who.view),
            listOf(
                Screen.Entry(s.tr("Persone"), R.drawable.i_people, current == "person", shade = c.person) {
                    putIn("person")
                },
                Screen.Entry(
                    s.tr("Notifiche"),
                    R.drawable.i_bell,
                    current == "notification",
                    shade = c.notification,
                ) {
                    putIn("notification")
                },
                Screen.Entry(
                    s.tr("Newsletter"),
                    R.drawable.i_newsletter,
                    current == "newsletter",
                    shade = c.newsletter,
                ) {
                    putIn("newsletter")
                },
                Screen.Entry(s.tr("Decidi da solo"), R.drawable.i_group) { putIn(null) },
            ),
        )
    }

    /** The choices on a conversation, with a long press in the list. `after` if the message goes away. */
    fun menu(s: Screen, r: Row, choose: (() -> Unit)?, after: () -> Unit) {
        val mailbox = Mail.mailboxes.find { it.id == r.head.mailRef.mailbox }
        val usage = usage(r)
        val l = listOf(r)
        val spam = mailbox?.folders?.find { it.usage == "junk" }
        val inbox = mailbox?.folders?.find { it.usage == "inbox" }
        val choices = ArrayList<Screen.Entry>()
        choices +=
            if (r.isRead)
                Screen.Entry(s.tr("Segna da leggere"), R.drawable.i_unread) {
                    read(s, r, false)
                    s.repaint()
                }
            else
                Screen.Entry(s.tr("Segna letto"), R.drawable.i_read) {
                    read(s, r, true)
                    s.repaint()
                }
        choices +=
            Screen.Entry(
                if (r.star) s.tr("Togli il contrassegno") else s.tr("Contrassegna"),
                if (r.star) R.drawable.i_star_full else R.drawable.i_star,
                shade = if (r.star) s.v.col.star else 0,
            ) {
                star(s, r, !r.star)
                s.repaint()
            }
        if (usage != "archive")
            choices +=
                Screen.Entry(s.tr("Archivia"), R.drawable.i_archive) {
                    archive(s, r)
                    after()
                }
        choices +=
            if (usage == "snoozed")
                Screen.Entry(s.tr("Riporta ora"), R.drawable.i_inbox) {
                    bringBack(s, r)
                    after()
                }
            else
                Screen.Entry(s.tr("Posticipa"), R.drawable.i_alarm) {
                    moment(s, s.tr("Posticipa")) {
                        snooze(s, l, it)
                        after()
                    }
                }
        if (mailbox != null)
            choices += Screen.Entry(s.tr("Sposta in…"), R.drawable.i_move) { chooseFolder(s, l, after) }
        r.thread
            .last()
            .from
            .firstOrNull()
            ?.takeIf { !Mail.own(it.address) }
            ?.let { who ->
                choices +=
                    Screen.Entry(s.tr("Gruppo del mittente"), R.drawable.i_group) { chooseGroup(s, who, r.cluster) }
            }
        if (spam != null && usage != "junk")
            choices +=
                Screen.Entry(s.tr("È spam"), R.drawable.i_spam) {
                    moveTo(s, l, spam)
                    after()
                }
        if (inbox != null && usage == "junk")
            choices +=
                Screen.Entry(s.tr("Non è spam"), R.drawable.i_inbox) {
                    moveTo(s, l, inbox)
                    after()
                }
        if (choose != null)
            choices += Screen.Entry(s.tr("Scegli più messaggi"), R.drawable.i_all_read, perform = choose)
        choices +=
            Screen.Entry(s.tr("Elimina"), R.drawable.i_delete, red = true) {
                discard(s, r)
                if (usage != "trash") after()
            }
        s.choose(null, choices)
    }

    /** The same choices as web/src/list/snooze.ts, plus free date and time. */
    fun moment(s: Screen, heading: String, done: (Long) -> Unit) {
        val z = java.time.ZoneId.systemDefault()
        val current = java.time.ZonedDateTime.now(z)
        fun at(days: Int) = current.plusDays(days.toLong()).withHour(8).withMinute(0).withSecond(0).withNano(0)
        val g = current.dayOfWeek.value
        val choices = ArrayList<Screen.Entry>()
        fun choice(label: String, t: java.time.ZonedDateTime) {
            val m = t.toInstant().toEpochMilli()
            choices += Screen.Entry(label + " · " + When.returning(s, m), R.drawable.i_alarm) { done(m) }
        }
        val late =
            current
                .plusHours(3)
                .let { if (it.minute == 0) it else it.plusHours(1).withMinute(0) }
                .withSecond(0)
                .withNano(0)
        if (late.toLocalDate() == current.toLocalDate() && late.hour < 21) choice(s.tr("Più tardi oggi"), late)
        choice(s.tr("Domani mattina"), at(1))
        if (g in 1..4) choice(s.tr("Questo fine settimana"), at(6 - g))
        if (g != 7) choice(s.tr("Lunedì prossimo"), at(8 - g))
        choices +=
            Screen.Entry(s.tr("Scegli data e ora"), R.drawable.i_calendar_now) {
                s.chooseDay(current.toLocalDate().plusDays(1)) { d ->
                    s.chooseTime(java.time.LocalTime.of(8, 0)) { h ->
                        val m = d.atTime(h).atZone(z).toInstant().toEpochMilli()
                        if (m > System.currentTimeMillis()) done(m) else s.notice(s.tr("Scegli un momento nel futuro"))
                    }
                }
            }
        s.choose(heading, choices)
    }
}
