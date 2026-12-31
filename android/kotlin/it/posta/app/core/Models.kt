package it.posta.app

import java.time.Instant
import java.time.format.DateTimeParseException
import org.json.*

internal class Person(
    val label: String,
    val address: String,
    /** Version of the picture; empty: there is none; null: the server doesn't say. */
    val photo: String? = null,
) {
    constructor(
        j: JSONObject
    ) : this(j.optString("name"), j.optString("address"), if (j.has("photo")) j.optString("photo") else null)

    val view
        get() = label.ifBlank { address }

    /** To be written in a recipients field. */
    val whole
        get() =
            if (label.isBlank()) address else "\"" + label.replace("\\", "").replace("\"", "") + "\" <" + address + ">"
}

internal fun JSONObject.people(k: String) = optJSONArray(k).subjects().map(::Person)

/** "Reply all" would write to more than one address, ours aside: as `toEveryone` in web/src/writing/replies.ts. */
internal fun toEveryone(d: JSONObject, own: (String) -> Boolean) =
    toEveryone(d.people("from"), d.people("replyTo"), d.people("to") + d.people("cc"), own)

internal fun toEveryone(
    from: List<Person>,
    reply: List<Person>,
    rest: List<Person>,
    own: (String) -> Boolean,
): Boolean {
    val answerTo = if (from.any { own(it.address) }) emptyList() else reply.ifEmpty { from }
    return (answerTo + rest).filter { !own(it.address) }.map { it.address.lowercase() }.toSet().size > 1
}

internal fun instant(s: String?): Long =
    try {
        if (s == null) 0 else Instant.parse(s).toEpochMilli()
    } catch (e: DateTimeParseException) {
        0
    }

/** Where a message is on the server. */
internal data class MailRef(val mailbox: String, val folder: String, val uid: Long, val validity: String) {
    constructor(
        j: JSONObject
    ) : this(j.getString("accountId"), j.getString("folder"), j.getLong("uid"), j.getString("uidValidity"))

    fun json(): JSONObject =
        JSONObject().put("accountId", mailbox).put("folder", folder).put("uid", uid).put("uidValidity", validity)

    val asked
        get() =
            "accountId=${Api.escape(mailbox)}&folder=${Api.escape(folder)}&uid=$uid&uidValidity=${Api.escape(validity)}"
}

internal data class Message(
    val mailRef: MailRef,
    val id: String?,
    val answers: String?,
    val quoted: List<String>,
    val subjectLine: String,
    val from: List<Person>,
    val a: List<Person>,
    val data: Long,
    val preview: String,
    val read: Boolean,
    val star: Boolean,
    val draft: Boolean,
    val attachments: Boolean,
    val cluster: String,
    val answered: Boolean = false,
    /** When it comes back, if it is snoozed. */
    val returnsAt: Long = 0,
    /** The openings, if one had asked to know about them. */
    val openings: JSONObject? = null,
    /** Said by the server, only for incoming mail. */
    val seemsSpam: Boolean = false,
    /** Id of its category. */
    val topic: String? = null,
) {
    constructor(
        j: JSONObject
    ) : this(
        MailRef(j),
        j.str("messageId"),
        j.str("inReplyTo"),
        j.optJSONArray("references").strings(),
        j.optString("subject"),
        j.people("from"),
        j.people("to"),
        instant(j.str("date")),
        j.optString("snippet"),
        j.optBoolean("seen"),
        j.optBoolean("flagged"),
        j.optBoolean("draft"),
        j.optBoolean("hasAttachments"),
        j.str("category") ?: "person",
        j.optBoolean("answered"),
        instant(j.str("snoozedUntil")),
        j.optJSONObject("reads"),
        j.optJSONArray("spam").strings().isNotEmpty(),
        j.str("topic"),
    )
}

/** A row of the list: the newest message of a conversation, which stands for all of it. */
internal class Row(
    val head: Message,
    /** The whole conversation, oldest first. */
    val thread: List<Message>,
    /** Those in this folder: the actions apply to them. */
    val members: List<Message>,
) {
    val isRead
        get() = members.all { it.read }

    val star
        get() = members.any { it.star }

    val attachments
        get() = thread.any { it.attachments }

    /** A conversation you replied to is between people, whoever writes. */
    val cluster
        get() = if (thread.any { it.mailRef.folder != head.mailRef.folder }) "person" else head.cluster
}

/** Groups the messages into conversations, with the same rules as shared/threads.ts. */
internal object Conversations {
    private val PREFIX =
        Regex(
            "^\\s*(?:(?:re|aw|sv|antw|vs|fwd?|wg|tr|rif|ref)(?:\\[\\d+\\])?\\s*:|\\[[^\\]]{1,40}\\])\\s*",
            RegexOption.IGNORE_CASE,
        )

    fun baseSubject(o: String): String {
        var s = o
        while (true) {
            val n = PREFIX.replaceFirst(s, "")
            if (n == s) break
            s = n
        }
        return s.replace(Regex("\\s+"), " ").trim().lowercase()
    }

    fun groupUp(list: List<Message>, rest: List<Message>, joinUp: Boolean = true): List<Row> {
        val byRef = LinkedHashMap<MailRef, Message>()
        for (m in list) byRef.putIfAbsent(m.mailRef, m)
        val ownCount = byRef.size
        if (!joinUp) return byRef.values.map { Row(it, listOf(it), listOf(it)) }
        for (m in rest) byRef.putIfAbsent(m.mailRef, m)
        val l = byRef.values.toList()
        val up = IntArray(l.size) { it }
        fun rootOf(x: Int): Int {
            var i = x
            while (up[i] != i) {
                up[i] = up[up[i]]
                i = up[i]
            }
            return i
        }
        val forWhom = HashMap<Triple<String, String, String>, Int>()
        l.forEachIndexed { i, m ->
            val o = baseSubject(m.subjectLine)
            for (id in (listOfNotNull(m.id, m.answers) + m.quoted)) {
                val earlier = forWhom.putIfAbsent(Triple(m.mailRef.mailbox, o, id), i)
                if (earlier != null) up[rootOf(i)] = rootOf(earlier)
            }
        }
        val groups = l.indices.groupBy(::rootOf)
        val doneAll = HashSet<Int>()
        return (0 until ownCount)
            .filter { doneAll.add(rootOf(it)) }
            .map { i ->
                val head = l[i]
                val g = groups.getValue(rootOf(i)).map { l[it] }
                val (here, elsewhere) = g.partition { it.mailRef.folder == head.mailRef.folder }
                // The same message can be in two folders (written to oneself): it is shown once.
                val seen = HashSet<String>()
                Row(
                    head,
                    (here + elsewhere)
                        .filter { it.id == null || seen.add(it.id) }
                        .sortedWith(compareBy({ it.data }, { it.mailRef.uid })),
                    here,
                )
            }
    }

    /** Who wrote: "Ada Lovelace" when alone, "Ada, me" with several people. */
    fun participants(thread: List<Message>, own: (String) -> Boolean, me: String): String {
        val g =
            thread
                .mapNotNull { it.from.firstOrNull() }
                .distinctBy { if (own(it.address)) "" else it.address.lowercase() }
        if (g.size == 1) return if (own(g[0].address)) me else g[0].view
        val n = g.map {
            if (own(it.address)) me
            else it.label.trim().ifEmpty { it.address.substringBefore('@') }.split(Regex("\\s+"))[0].removeSuffix(",")
        }
        return if (n.size > 3) n.take(2).joinToString(", ") + " … " + n.last() else n.joinToString(", ")
    }
}

internal class Folder(j: JSONObject) {
    val route: String = j.getString("path")
    val label: String = j.optString("name")
    val usage = j.str("specialUse")
    val openable = j.optBoolean("selectable", true)
    val notRead = j.optInt("unread")
    val inner =
        j.optString("parentPath").let {
            if (it.isEmpty()) 0 else 1 + it.count { c -> c.toString() == j.optString("delimiter") }
        }
}

internal class Mailbox(
    /** As it is on the server, to edit it. */
    val store: JSONObject
) {
    val id: String = store.getString("id")
    val label: String = store.optString("name")
    val email: String = store.optString("email")
    var folders: List<Folder>? = null
    var mistake: String? = null
    val hue =
        try {
            android.graphics.Color.parseColor(store.optString("color"))
        } catch (e: IllegalArgumentException) {
            Ui.BLUE
        }

    fun inOrder() = folders.orEmpty().sortedBy { ORDERING.indexOf(it.usage).let { n -> if (n < 0) 99 else n } }

    val unreadOnly
        get() = unreadOnly("inbox")

    fun unreadOnly(usage: String) = folders.orEmpty().find { it.usage == usage }?.notRead ?: 0

    private companion object {
        val ORDERING = listOf("inbox", "snoozed", "drafts", "sent", "archive", "junk", "trash")
    }
}

/**
 * Which list is being looked at; `mailbox` null = everyone's inbox, or one of the folders of all mailboxes together.
 */
internal data class Where(
    val mailbox: String? = null,
    val folder: String = "INBOX",
    val search: String = "",
    val notRead: Boolean = false,
) {
    /** A folder of all mailboxes together: sent, drafts, spam, trash or starred. */
    val singleFolder
        get() = mailbox == null && folder in SINGLE

    /** The inbox of every mailbox together: where the app starts. */
    val singleInbox
        get() = mailbox == null && !singleFolder && topic == null

    /** The id of the category shown, whose messages come from any folder. */
    val topic
        get() = if (mailbox == null && folder.startsWith(TOPIC)) folder.removePrefix(TOPIC) else null

    /** Not the inbox of all mailboxes: the server must be told which list it is. */
    val together
        get() = mailbox == null && !singleInbox

    val usage
        get() =
            if (mailbox == null) (SINGLE[folder]?.first ?: if (topic != null) "topic" else "inbox")
            else Mail.usage(mailbox, folder)

    companion object {
        /** As in web/src/core/routing.ts: each mailbox has its own name for the folder. */
        const val SENT = "\\Sent"
        const val SPAM = "\\Junk"
        const val TRASH = "\\Trash"
        const val DRAFTS = "\\Drafts"
        /** The starred messages of every folder: here each message has its own. */
        const val STARS = "\\Flagged"
        const val TOPIC = "\\Topic:"
        /** What each one is for, and its address in the web page. */
        val SINGLE =
            mapOf(
                SENT to ("sent" to "sent"),
                SPAM to ("junk" to "spam"),
                TRASH to ("trash" to "trash"),
                DRAFTS to ("drafts" to "drafts"),
                STARS to ("flagged" to "starred"),
            )
    }
}

/** The mail kept in memory while the app lives; on disk there is only what `Stash` keeps, encrypted. */
internal object Mail {
    var me: JSONObject? = null
    var mailboxes: List<Mailbox> = emptyList()
    /** The mail that still has to leave. */
    var outbox: List<JSONObject> = emptyList()
    /** Sent, and nobody has answered yet; and whether the automatic answer is on today. */
    var awaited: List<JSONObject> = emptyList()
    var away = false
    /** Starred messages still to read. */
    var stars = 0
    /** The categories; none if they are off or the server is older. */
    var topics: List<Topic> = emptyList()
    /** The server is still sorting the mail into categories. */
    var prepare = false

    /** How many are still to read where they are counted; zero elsewhere. */
    fun unreadOnly(d: Where) =
        when {
            d.topic != null -> topics.find { it.id == d.topic }?.new ?: 0
            d.singleFolder ->
                when (d.folder) {
                    Where.STARS -> stars
                    Where.SPAM -> mailboxes.sumOf { it.unreadOnly("junk") }
                    else -> 0
                }
            d.mailbox == null -> mailboxes.sumOf { it.unreadOnly }
            else ->
                mailboxes
                    .find { it.id == d.mailbox }
                    ?.folders
                    ?.find { it.route == d.folder }
                    ?.takeIf { it.usage !in listOf("sent", "drafts", "snoozed") }
                    ?.notRead ?: 0
        }

    /** False with a server that doesn't have the newer lists yet (starred, spam and trash of all mailboxes, pixels). */
    var recent = true
    /** The server knows all drafts together and how to stop tracking: older ones would answer something else. */
    val sa225
        get() = atLeast(me?.optString("version").orEmpty(), "0.22.5")

    /**
     * The server has something that came with [first], or with [before] while versions still began with 0: two servers,
     * two ways of counting.
     */
    fun knows(first: String, before: String) = has(me?.optString("version").orEmpty(), first, before)

    fun has(v: String, first: String, before: String) = atLeast(v, if (atLeast(v, "1.0")) first else before)

    fun atLeast(v: String, least: String): Boolean {
        val (a, b) = listOf(v, least).map { s -> s.split(".").map { it.toIntOrNull() ?: return false } }
        for (i in 0 until maxOf(a.size, b.size)) {
            val c = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
            if (c != 0) return c > 0
        }
        return true
    }

    var place = Where()
    var messages: List<Message> = emptyList()
    var rest: List<Message> = emptyList()
    var cursor: String? = null
    /** True once at least one answer has arrived for this list: only then can it be called empty. */
    var arrival = false
    /** The rows already read stay in place while this list is being looked at. */
    val keep = HashSet<MailRef>()
    /** The open conversation. */
    var opened: Row? = null
    val fetched =
        object : LinkedHashMap<MailRef, JSONObject>(16, .75f, true) {
            override fun removeEldestEntry(e: MutableMap.MutableEntry<MailRef, JSONObject>) = size > 12
        }

    /**
     * A message already opened, as the server sent it and in a copy of its own: a reply quotes it without asking again.
     */
    fun cached(q: MailRef) = fetched[q]?.let(::arrived)

    /** The same, from what the phone keeps. Not on the main thread. */
    fun kept(c: android.content.Context, q: MailRef) =
        (Stash.readFrom(c, Stash.mailMessage(q, prefs)) ?: Kept.message(c, q))?.let(::arrived)

    private fun arrived(d: JSONObject) =
        JSONObject().also { n ->
            for (k in d.keys()) n.put(k, d.opt(k))
            if (n.optBoolean("inside")) Pec.swapEnvelope(n)
        }

    val prefs: JSONObject
        get() = me?.optJSONObject("preferences") ?: JSONObject()

    /** The sites that allow signing in without a password on this server: google, microsoft. */
    val signIns: List<String>
        get() = me?.optJSONArray("oauth").strings()

    fun own(address: String) = mailboxes.any { it.email.equals(address, true) }

    fun usage(mailbox: String?, folder: String) =
        if (folder == "INBOX") "inbox"
        else mailboxes.find { it.id == mailbox }?.folders?.find { it.route == folder }?.usage

    /** Latest searches, newest first: the server keeps them, the same for every device. */
    var lookups: List<String> = emptyList()

    /** Something changed how messages look: the ones kept are old. */
    fun forget(c: android.content.Context) {
        fetched.clear()
        Stash.emptyOut(c)
    }

    /** Out of sight: pictures, messages already read and the rows of the copy come back from the phone's own disk. */
    fun lighter(c: android.content.Context) {
        Page.forgetPictures()
        SenderPhotos.lighter()
        val now = opened?.thread.orEmpty().mapTo(HashSet()) { it.mailRef }
        fetched.keys.retainAll(now)
        Screen.THREADS.execute { Kept.rest(c) }
    }

    fun forgetIt(c: android.content.Context) {
        me = null
        Page.forgetPictures()
        Stash.emptyOut(c)
        Kept.emptyOut(c)
        Signatures.forgetIt()
        lookups = emptyList()
        SenderPhotos.forgetIt(c.applicationContext)
        outbox = emptyList()
        awaited = emptyList()
        away = false
        mailboxes = emptyList()
        stars = 0
        topics = emptyList()
        prepare = false
        recent = true
        emptyOut(Where())
    }

    fun emptyOut(d: Where) {
        place = d
        messages = emptyList()
        rest = emptyList()
        cursor = null
        arrival = false
        keep.clear()
        opened = null
        fetched.clear()
    }
}
