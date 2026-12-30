package it.posta.app

import android.content.Context
import android.os.LocaleList

/** The languages of the app. The Italian text is in the code and is the key; android/tests/Tests.kt checks that nothing is missing. The sentences are in the files next to this one. */
internal object Texts {
    private val LANGUAGES = listOf("it", "en", "de")
    private val FOR_KEY: Map<String, List<String>> by lazy { ALL.associateBy { it[0] } }
    private val SPOT = Regex("\\{(\\d)\\}")

    /** Mette i valori al posto di {0}, {1}…, senza rileggere quello che contengono. After "§" there is only what tells apart two texts equal in Italian. */
    fun inThe(languageNow: String, keyName: String, vararg valuesOf: Any?): String =
        SPOT.replace(FOR_KEY[keyName]?.get(maxOf(0, LANGUAGES.indexOf(languageNow)))?.substringBefore('§') ?: keyName) { m -> val n = m.groupValues[1].toInt(); if (n < valuesOf.size) valuesOf[n].toString() else m.value }
    fun of(c: Context, keyName: String, vararg valuesOf: Any?) = inThe(languageNow(c), keyName, *valuesOf)
    /** Quella scelta in Posta, altrimenti la prima del telefono che l'app conosce, altrimenti l'inglese. */
    fun languageNow(c: Context): String {
        Store.of(c).getString("lingua", null)?.let { return it }
        val l = LocaleList.getDefault()
        return (0 until l.size()).map { l[it].language }.firstOrNull { it in LANGUAGES } ?: "en"
    }
    /** La lingua si sceglie nelle impostazioni di Posta e vale su ogni dispositivo. Vero se è cambiata. */
    fun follow(c: Context, chosen: String?): Boolean {
        val before = languageNow(c)
        Store.of(c).edit().putString("lingua", chosen?.takeIf { it in LANGUAGES }).apply()
        return languageNow(c) != before
    }

    /** Italian, English, German. */
    val ALL = TEXTS_APP + TEXTS_MAIL + TEXTS_WRITING + TEXTS_CALENDAR + TEXTS_SIGNATURES + TEXTS_COPIES + TEXTS_ANSWERS + TEXTS_SETTINGS + TEXTS_SITE
}
