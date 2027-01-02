package it.posta.ci;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.webkit.WebView;

import java.util.ArrayList;
import java.util.List;

/**
 * The mail as one uses it, with real touches: opening a message, answering, stopping it while the
 * seconds go by, sending it at once, and the help of an assistant, a ready-made reply, an answer
 * awaited and a summary. With `-e tablet 1`, the message next to the list. What really left is
 * looked for by run.sh, on the server.
 */
public final class MailChecks extends Checks {
    private static final String COMPOSE = "it.posta.app.Compose";

    @Override
    protected int run() throws Exception {
        signIn("light", 100, 1f);
        startActivitySync(
                new Intent()
                        .setClassName(getTargetContext(), "it.posta.app.MainActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        if ("2".equals(args.getString("tablet"))) {
            find("Fattura di dicembre", 60);
            shot("rete-privata");
            tap("Fattura di dicembre");
            find("Rispondi", 30);
            return 1;
        }
        if ("1".equals(args.getString("tablet"))) {
            besideTheList();
            return 1;
        }
        answerAndSend();
        swipedAway();
        readyAndAwaited(assistant());
        summary();
        return 5;
    }

    private void besideTheList() throws Exception {
        find("Scegli un messaggio da leggere", 40);
        tap("Fattura di dicembre");
        find("Rispondi", 20);
        waitFor(
                "the empty side goes away",
                () -> look("Scegli un messaggio da leggere") == null ? true : null);
        find("Cena di sabato", 5);
        shot("tablet-mail");
        sendStatus(0, message("tablet: elenco e messaggio insieme ok"));
    }

    private void answerAndSend() throws Exception {
        find("Fattura di dicembre", 40);
        shot("elenco");
        ActivityMonitor writing = addMonitor(COMPOSE, null, false);
        tap("Fattura di dicembre");
        find("Rispondi", 20);
        shot("messaggio");
        tap("Rispondi");
        WebView web = editor(writing, "");
        type(web, "Risposta CI");
        tap("Invia");
        int first = seconds(null);
        shot("conto-alla-rovescia");
        int then = seconds(first);
        if (first > 30 || then >= first)
            throw new AssertionError("The seconds don't go by: " + first + ", " + then);
        sendStatus(
                0,
                message("invio: il conto alla rovescia scorre (" + first + ", " + then + ") ok"));

        // Stopped: it comes back as it was. Then away, without waiting.
        writing = addMonitor(COMPOSE, null, false);
        tap("Annulla");
        web = editor(writing, "Risposta CI");
        sendStatus(0, message("annulla: il messaggio torna da scrivere ok"));
        tap("Invia");
        seconds(null);
        tap("Invia ora");
        waitFor("the countdown goes away", () -> look("Parte fra") == null ? true : null);
        sendStatus(0, message("invia ora: ok"));
    }

    /** The message answered is still open: pushed aside it shows the list behind, then it is gone. */
    private void swipedAway() throws Exception {
        find("Rispondi", 20);
        android.util.DisplayMetrics m = getTargetContext().getResources().getDisplayMetrics();
        float w = m.widthPixels, y = m.heightPixels * .5f;
        long start = SystemClock.uptimeMillis();
        finger(start, 0, MotionEvent.ACTION_DOWN, w * .1f, y);
        for (int i = 1; i <= 12; i++)
            finger(start, i * 16, MotionEvent.ACTION_MOVE, w * (.1f + .05f * i), y);
        SystemClock.sleep(700);
        shot("scorrimento");
        // Left of the page there are the rows of the list, not a plain colour.
        android.graphics.Bitmap b =
                getUiAutomation()
                        .takeScreenshot()
                        .copy(android.graphics.Bitmap.Config.ARGB_8888, false);
        java.util.Set<Integer> colours = new java.util.HashSet<>();
        for (int px = 0; px < b.getWidth() * .5f; px += 2)
            for (int py = b.getHeight() / 8; py < b.getHeight() / 2; py += 2)
                colours.add(b.getPixel(px, py));
        if (colours.size() < 20)
            throw new AssertionError("No list behind the message: " + colours.size() + " colours");
        finger(start, 1000, MotionEvent.ACTION_MOVE, w * .9f, y);
        finger(start, 1016, MotionEvent.ACTION_UP, w * .9f, y);
        waitFor("the message goes away", () -> look("Rispondi") == null ? true : null);
        find("Fattura di dicembre", 10);
        sendStatus(0, message("scorrimento: l'elenco si vede sotto, poi il messaggio si chiude ok"));
    }

    private void finger(long start, long after, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(start, start + after, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        if (!getUiAutomation().injectInputEvent(e, true))
            throw new AssertionError("The finger was not felt");
        e.recycle();
    }

    private WebView assistant() throws Exception {
        ActivityMonitor writing = addMonitor(COMPOSE, null, false);
        getTargetContext()
                .startActivity(
                        new Intent()
                                .setClassName(getTargetContext(), COMPOSE)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                .putExtra(
                                        "mailto",
                                        "mailto:marco@example.com?subject=Aiuto%20CI&body=Testo%20da%20migliorare"));
        WebView web = editor(writing, "Testo da migliorare");
        // The assistant's page isn't opened for real: what matters is that it's asked for.
        IntentFilter outside = new IntentFilter(Intent.ACTION_VIEW);
        outside.addDataScheme("https");
        outside.addCategory(Intent.CATEGORY_BROWSABLE);
        ActivityMonitor page =
                addMonitor(
                        outside,
                        new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
                        true);
        tap("Assistente: scrivi o migliora il testo");
        find("Scrivi meglio il mio testo", 10);
        shot("assistente-richiesta");
        tap("Scrivi meglio il mio testo");
        // Straight into the message, as the settings say from the start; it can be taken back.
        find("Il testo di Assistente CI è nel messaggio", 30);
        shot("assistente-testo");
        if (page.getHits() != 1)
            throw new AssertionError(
                    "The assistant's page was opened " + page.getHits() + " times");
        awaitPage(
                web,
                "the text of the assistant",
                "(()=>{const t=document.body.innerText;return t.includes('Testo migliorato') && !t.includes('Testo da migliorare')})()");
        sendStatus(0, message("assistente: richiesta e testo nel messaggio ok"));
        return web;
    }

    /**
     * In the same message: a ready-made reply with its details filled in, and the hourglass. Then
     * it's in the menu.
     */
    private void readyAndAwaited(WebView web) throws Exception {
        tap("Risposte pronte");
        tap("Conferma CI");
        awaitPage(
                web,
                "the ready-made reply",
                "(()=>{const t=document.body.innerText;return t.includes(', confermo.') && !t.includes('{{') && t.includes('Testo migliorato')})()");
        tap("Aspetto risposta");
        shot("clessidra");
        tap("3 giorni");
        tap("Invia");
        seconds(null);
        tap("Invia ora");
        waitFor("the countdown goes away", () -> look("Parte fra") == null ? true : null);
        tap("Cartelle");
        // The menu is drawn again when its numbers arrive, and a touch in that very moment is lost:
        // as a person would, once more.
        for (int i = 0; i < 3 && look("Aiuto CI") == null; i++) {
            tap("Aspetto risposta");
            for (int j = 0; j < 30 && look("Aiuto CI") == null; j++) SystemClock.sleep(150);
        }
        find("Aiuto CI", 15);
        find("Ti avviso", 5);
        shot("aspetto-risposta");
        tap("Chiudi");
        sendStatus(0, message("risposta pronta nel testo, e messaggio che aspetta risposta ok"));
    }

    private void summary() throws Exception {
        tap("Cena di sabato");
        tap("Riassumi la conversazione");
        find("Riassunto di Assistente CI", 30);
        find("Testo migliorato", 5);
        shot("riassunto");
        sendStatus(0, message("riassunto di una conversazione ok"));
    }

    /** The page of the text of the screen for writing that opens now. */
    private WebView editor(ActivityMonitor writing, String has) throws Exception {
        Activity a = waitForMonitorWithTimeout(writing, 20000);
        if (a == null) throw new AssertionError("The screen for writing didn't open");
        WebView web =
                waitFor(
                        "composer WebView",
                        () -> main(() -> findWeb(a.getWindow().getDecorView())));
        awaitPage(
                web,
                "editable text with: " + has,
                "!!window.posta && document.body.isContentEditable && document.body.innerText.includes('"
                        + has
                        + "')");
        waitFor(
                "the button to send",
                () -> {
                    AccessibilityNodeInfo n = look("Invia");
                    return n != null && n.isEnabled() ? true : null;
                });
        return web;
    }

    private void type(WebView web, String text) throws Exception {
        runOnMainSync(web::requestFocus);
        awaitPage(
                web,
                "typing",
                "(()=>{posta.focus();const p=document.body.firstElementChild;getSelection().collapse(p,0);document.execCommand('insertText',false,'"
                        + text
                        + "');return posta.read().includes('"
                        + text
                        + "')})()");
    }

    /** The seconds left, as the bar says them; other than `not`, if given. */
    private int seconds(Integer not) {
        return waitFor(
                "the countdown",
                () -> {
                    AccessibilityNodeInfo n = look("Parte fra");
                    if (n == null || n.getText() == null) return null;
                    java.util.regex.Matcher m =
                            java.util.regex.Pattern.compile("Parte fra (\\d+) second")
                                    .matcher(n.getText());
                    if (!m.find()) return null;
                    int s = Integer.parseInt(m.group(1));
                    return not != null && s == not ? null : (Integer) s;
                });
    }

    // ---- as a person: what is seen, and touching it ----

    private AccessibilityNodeInfo look(String text) {
        AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
        if (root == null) return null;
        List<AccessibilityNodeInfo> exact = new ArrayList<>(), part = new ArrayList<>();
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text)) {
            if (!n.isVisibleToUser()) continue;
            (is(n.getText(), text) || is(n.getContentDescription(), text) ? exact : part).add(n);
        }
        // The last one is the one on top.
        return !exact.isEmpty() ? exact.get(exact.size() - 1) : part.isEmpty() ? null : part.get(0);
    }

    private static boolean is(CharSequence a, String b) {
        return a != null && a.toString().trim().equals(b);
    }

    private AccessibilityNodeInfo find(String text, int seconds) {
        long end = SystemClock.elapsedRealtime() + seconds * 1000L;
        do {
            AccessibilityNodeInfo n = look(text);
            if (n != null) return n;
            SystemClock.sleep(150);
        } while (SystemClock.elapsedRealtime() < end);
        throw new AssertionError("Not on the screen: " + text);
    }

    private void tap(String text) throws Exception {
        find(text, 15);
        // It may still be coming up from below: touched only once it stands still.
        Rect r = new Rect(), before = new Rect();
        for (int i = 0; i < 30; i++) {
            find(text, 5).getBoundsInScreen(r);
            if (!r.isEmpty() && r.equals(before)) break;
            before.set(r);
            SystemClock.sleep(150);
        }
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e =
                    MotionEvent.obtain(
                            now,
                            SystemClock.uptimeMillis(),
                            action,
                            r.exactCenterX(),
                            r.exactCenterY(),
                            0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            if (!getUiAutomation().injectInputEvent(e, true))
                throw new AssertionError("Not touched: " + text);
            e.recycle();
            SystemClock.sleep(40);
        }
    }
}
