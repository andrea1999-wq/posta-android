package it.posta.app

import android.content.Context
import org.json.JSONObject

/** The words of the page's scripts, in the language of the app. A test looks in the scripts for those left out here. */
internal object SignatureWords {
    val LIST =
        listOf(
            "Altro…",
            "Cambia foto",
            "Aggiungi foto",
            "Togli foto",
            "Larghezza della foto",
            "I tuoi modelli",
            "I tuoi dati",
            "Saluto, per esempio “Cordiali saluti”",
            "Aspetto",
            "Carattere",
            "Carattere normale",
            "Grandezza del testo",
            "Automatico",
            "Scegli la disposizione",
            "Premine una per metterla nella firma: poi cambi tutto quello che vuoi, a mano.",
            "Numero con il prefisso, per esempio +39",
            "Nome utente o indirizzo",
            "Indirizzo§web",
            "Nome che si legge",
            "Cambia icona",
            "Scegli icona",
            "Sposta prima",
            "Sposta dopo",
            "Togli",
            "Aggiungi un’icona",
            "Forma delle icone",
            "Tonde",
            "Quadrate",
            "Solo il simbolo",
            "Grandezza",
            "Distanza",
            "Di ognuno il suo",
            "Metti nella firma",
            "Sostituire quello che c’è nella firma?",
            "Sostituisci",
            "Annulla",
            "Sito web",
            "Email",
            "Telefono",
            "Indirizzo",
            "Altro",
            "Saluto",
            "Nome",
            "Ruolo",
            "Azienda",
            "Foto a sinistra",
            "Foto a destra",
            "Con una riga colorata",
            "Due colonne",
            "Al centro",
            "Breve",
            "Trascina per spostare l’immagine",
        )

    fun all(c: Context) = JSONObject(LIST.associateWith { Texts.of(c, it) })
}
