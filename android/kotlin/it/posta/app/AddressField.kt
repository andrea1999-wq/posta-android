package it.posta.app

import android.text.InputType
import android.view.View
import android.widget.*

/** A field for several addresses, with the contacts suggested while typing: in a message and for the guests of an event. */
internal fun Schermata.campoIndirizzi() = MultiAutoCompleteTextView(this).apply {
    // Si cambia solo il pezzo diverso, così il cursore resta dov'è.
    addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(e: android.text.Editable) {
            val prima = e.toString(); val dopo = Destinatari.dividi(prima); if (dopo == prima) return
            val i = prima.commonPrefixWith(dopo).length; val f = prima.substring(i).commonSuffixWith(dopo.substring(i)).length
            e.replace(i, prima.length - f, dopo.substring(i, dopo.length - f))
        }
    })
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_MULTI_LINE; background = null; textSize = 16f; setTextColor(v.col.testo); setHintTextColor(v.col.tenue); threshold = 2; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    setTokenizer(MultiAutoCompleteTextView.CommaTokenizer())
    setAdapter(object : ArrayAdapter<String>(context, android.R.layout.simple_list_item_1) {
        override fun getFilter() = object : Filter() {
            override fun performFiltering(s: CharSequence?): FilterResults { val l = if (s.isNullOrBlank()) emptyList() else try { Api.lista(this@campoIndirizzi, "/api/recipients?q=" + Api.q(s.trim())).map { Persona(it).intero } } catch (e: Exception) { emptyList() }; return FilterResults().apply { values = l; count = l.size } }
            @Suppress("UNCHECKED_CAST") override fun publishResults(s: CharSequence?, r: FilterResults) { clear(); addAll(r.values as List<String>); if (r.count > 0) notifyDataSetChanged() else notifyDataSetInvalidated() }
        }
    })
}
