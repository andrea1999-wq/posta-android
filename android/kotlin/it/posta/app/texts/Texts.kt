package it.posta.app

import android.content.Context
import android.os.LocaleList

/**
 * The languages of the app. The Italian text is in the code and is the key; android/tests/Tests.kt checks that nothing
 * is missing. The sentences are in the files next to this one.
 */
internal object Texts {
    private val LANGUAGES = listOf("it", "en", "de")
    private val FOR_KEY: Map<String, List<String>> by lazy { ALL.associateBy { it[0] } }
    private val SPOT = Regex("\\{(\\d)\\}")

    /**
     * Puts the values in place of {0}, {1}…, without reading what they contain again. After "§" there is only what
     * tells apart two texts equal in Italian.
     */
    fun translate(language: String, keyName: String, vararg values: Any?): String =
        SPOT.replace(FOR_KEY[keyName]?.get(maxOf(0, LANGUAGES.indexOf(language)))?.substringBefore('§') ?: keyName) { m
            ->
            val n = m.groupValues[1].toInt()
            if (n < values.size) values[n].toString() else m.value
        }

    fun of(c: Context, keyName: String, vararg values: Any?) = translate(language(c), keyName, *values)

    /** The one chosen in Posta, otherwise the first of the phone's that the app knows, otherwise English. */
    fun language(c: Context): String {
        Store.of(c).getString("lingua", null)?.let {
            return it
        }
        val l = LocaleList.getDefault()
        return (0 until l.size()).map { l[it].language }.firstOrNull { it in LANGUAGES } ?: "en"
    }

    /** The language is chosen in Posta's settings and applies on every device. True if it changed. */
    fun follow(c: Context, chosen: String?): Boolean {
        val before = language(c)
        Store.of(c).edit().putString("lingua", chosen?.takeIf { it in LANGUAGES }).apply()
        return language(c) != before
    }

    /** Italian, English, German. */
    val ALL =
        TEXTS_APP +
            TEXTS_MAIL +
            TEXTS_WRITING +
            TEXTS_CALENDAR +
            TEXTS_SIGNATURES +
            TEXTS_COPIES +
            TEXTS_ANSWERS +
            TEXTS_SETTINGS +
            TEXTS_SECURITY +
            TEXTS_SITE
}
