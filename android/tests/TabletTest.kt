package it.posta.app

import android.widget.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runners.MethodSorters
import org.robolectric.*
import org.robolectric.annotation.Config

/** On a tablet: the message next to the list, the menu always there, and what happens when the window changes shape. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@Config(qualifiers = "it-w1280dp-h800dp-land-320dpi")
internal class TabletTest : OnScreen() {
    /** Touches a row, and waits for its message: here no other screen opens. */
    private fun beside(x: MainActivity, subjectLine: String) {
        val l = views(x.window.decorView).first { it is ListView } as ListView
        val n = mailRow(x, subjectLine)
        l.performItemClick(null, n, n.toLong())
        // Android's question about the notifications isn't a screen of ours.
        assertEquals(
            "si è aperta un'altra schermata",
            emptyList<String>(),
            generateSequence { Shadows.shadowOf(x).nextStartedActivity }
                .filter { it.action != "android.content.pm.action.REQUEST_PERMISSIONS" }
                .map { it.toString() }
                .toList(),
        )
        waitFor("messaggio accanto") {
            x.conversation != null && views(x.beside).none { it is ProgressBar } && Actions.inRunning == 0
        }
    }

    @Test
    fun a_beside() {
        enter()
        val x = list().get()
        assertTrue(x.panes.two && x.panes.menu > 0)
        waitFor("menu fisso") { c(x, "Tutte le caselle") || c(x, "Calendario") }
        assertTrue("tasto del menu di troppo", lookFor(x, "Cartelle").isEmpty())
        assertTrue(c(x, "Scegli un messaggio da leggere"))
        capture(x, "tablet-vuoto")
        beside(x, "Fattura di dicembre")
        assertFalse(c(x, "Scegli un messaggio da leggere"))
        capture(x, "tablet-mail")
        assertTrue("l'elenco resta", mailRow(x, "Fattura di dicembre") >= 0)
        @Suppress("DEPRECATION") x.onBackPressed()
        thread.idle()
        assertNull(x.conversation)
        assertTrue(c(x, "Scegli un messaggio da leggere"))
    }

    @Test
    fun b_upright() {
        enter()
        val k = list()
        val x = k.get()
        beside(x, "Fattura di dicembre")
        val q = x.conversation!!.mailRef
        // Turned: the menu goes back to being pulled in, and the message stays.
        RuntimeEnvironment.setQualifiers("it-w800dp-h1280dp-port-320dpi")
        k.configurationChange(
            x.resources.configuration.apply { setTo(RuntimeEnvironment.getApplication().resources.configuration) }
        )
        thread.idle()
        waitFor("girato") { x.panes.two && x.panes.menu == 0 && x.conversation?.mailRef == q }
        assertTrue(lookFor(x, "Cartelle").isNotEmpty())
        capture(x, "tablet-dritto")
        x.openMenu()
        thread.idle()
        assertTrue(x.menuIsOpen)
    }
}
