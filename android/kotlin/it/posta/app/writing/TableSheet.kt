package it.posta.app

import android.text.*
import android.view.*
import android.widget.*

/** The cells of a table, to write in. `old` null: a new one. `done` gets null when the table is thrown away. */
internal class TableSheet(private val s: Screen, old: List<List<Grid.Cell>>?, done: (List<List<Grid.Cell>>?) -> Unit) {
    private class Box(val cell: Grid.Cell, val field: EditText) {
        /** Untouched, a cell keeps the bold and the colours it came with. */
        fun now(): Grid.Cell { val t = field.text.toString().trim(); return if (t == cell.text) cell else Grid.Cell(cell.tag, if (t.isEmpty()) "<br>" else TextUtils.htmlEncode(t).replace("\n", "<br>")) }
    }
    private val v = s.v; private val f = Sheet(s, s.tr("Tabella"), whole = true)
    private val rows = ArrayList<ArrayList<Box>>(); private val inner = v.stack(0); private var last: Box? = null
    init {
        val start = old ?: List(3) { List(2) { Grid.empty() } }; val wide = start.maxOf { it.size }
        for (r in start) rows.add(ArrayList((r + List(wide - r.size) { Grid.empty() }).map(::box)))
        val push = v.row()
        fun button(t: String, act: (Int, Int) -> Unit) = push.addView(v.button(t, false, tall = 40) { val (y, x) = here(); act(y, x); redraw() }, spot(CORRECT).apply { marginEnd = v.dp(6) })
        button(s.tr("Aggiungi riga")) { y, _ -> rows.add(y + 1, ArrayList(rows[y].map(::like))) }
        button(s.tr("Aggiungi colonna")) { _, x -> for (r in rows) r.add(x + 1, like(r[x])) }
        button(s.tr("Togli riga")) { y, _ -> if (rows.size > 1) rows.removeAt(y) }
        button(s.tr("Togli colonna")) { _, x -> if (rows[0].size > 1) for (r in rows) r.removeAt(x) }
        f.head.addView(HorizontalScrollView(s).apply { isHorizontalScrollBarEnabled = false; addView(push) }, spot(below = v.dp(12)))
        f.bodyOf.addView(HorizontalScrollView(s).apply { addView(inner) })
        val ok = v.button(s.tr("Fatto")) { val l = rows.map { r -> r.map(Box::now) }; f.shut(); done(l) }
        if (old == null) f.push(ok) else f.push(v.button(s.tr("Togli tabella"), false, redOne = true) { f.shut(); done(null) }, ok)
        redraw(); f.openUp()
    }
    private fun box(c: Grid.Cell): Box {
        val b = Box(c, v.inputField("", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply { setText(c.text) })
        b.field.setOnFocusChangeListener { _, yes -> if (yes) last = b }; return b
    }
    /** An empty one, with the borders and the background of its neighbour. */
    private fun like(b: Box) = box(Grid.Cell(b.cell.tag, "<br>"))
    /** Row and column of the cell one wrote in last, or of the one at the end. */
    private fun here(): Pair<Int, Int> {
        for ((y, r) in rows.withIndex()) { val x = r.indexOfFirst { it === last }; if (x >= 0) return y to x }
        return rows.size - 1 to rows[0].size - 1
    }
    private fun redraw() {
        val wide = maxOf(v.dp(120), (s.resources.displayMetrics.widthPixels - v.dp(40)) / rows[0].size - v.dp(6)); val now = last
        inner.removeAllViews()
        for ((y, r) in rows.withIndex()) inner.addView(v.row().apply {
            for ((x, b) in r.withIndex()) { (b.field.parent as ViewGroup?)?.removeView(b.field); b.field.contentDescription = s.tr("Riga {0}, colonna {1}", y + 1, x + 1); addView(b.field, spot(wide).apply { marginEnd = v.dp(6) }) }
        }, spot(CORRECT, below = v.dp(6)))
        last = now
    }
}
