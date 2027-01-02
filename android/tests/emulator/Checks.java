package it.posta.ci;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/** What the checks on the emulator share: starting, looking inside a page, waiting, and a picture of the screen. */
abstract class Checks extends Instrumentation {
    protected Bundle args;

    /** The checks; how many were done. */
    protected abstract int run() throws Exception;

    @Override public void onCreate(Bundle b) { args = b; start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            result.putString("screen-checks", String.valueOf(run()));
            finish(Activity.RESULT_OK, result);
        } catch (Throwable t) {
            try { shot("errore-" + getClass().getSimpleName()); } catch (Exception ignored) { }
            StringWriter message = new StringWriter();
            t.printStackTrace(new PrintWriter(message));
            result.putString("failure", message.toString());
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    /** Signed in to the fixture, as if it had been done by hand. */
    protected void signIn(String theme, int zoom, float fontSize) {
        Context c = getTargetContext();
        // With `-e way openvpn`, through a real OpenVPN server: 10.99.0.1 is there only inside it.
        // With `-e way http` or `socks5`, through a proxy that is the only one to know the server's name.
        String way = args.getString("way");
        c.getSharedPreferences("posta", Context.MODE_PRIVATE).edit()
            .putString("indirizzo", way == null ? "https://127.0.0.1:18443" : "openvpn".equals(way) ? "https://10.99.0.1:18443" : "https://posta.rete-privata:18443")
            .putString("via", way == null ? "" : way).putString("viaIndirizzo", "127.0.0.1")
            .putInt("viaPorta", "http".equals(way) ? 18448 : 18449).putString("viaNome", "anna").putString("viaPassword", "segreta").putString("viaFile", way == null || !way.equals("openvpn") ? "" : new String(android.util.Base64.decode(args.getString("profile"), 0))).putString("chiave", args.getString("pin"))
            .putString("accesso", args.getString("cookie")).putBoolean("avvisi", false)
            .putBoolean("avvisiCalendario", false).putString("lingua", "it").putString("tema", theme)
            .putInt("scala", zoom).putFloat("dimensione", fontSize).commit();
    }

    protected void shot(String label) throws Exception {
        ParcelFileDescriptor p = getUiAutomation().executeShellCommand(
            "screencap -p /data/local/tmp/posta-foto/" + label + ".png");
        try (InputStream output = new ParcelFileDescriptor.AutoCloseInputStream(p)) {
            output.readAllBytes();
        }
    }

    protected String eval(WebView web, String code) throws Exception {
        AtomicReference<String> result = new AtomicReference<>();
        CountDownLatch returned = new CountDownLatch(1);
        runOnMainSync(() -> web.evaluateJavascript(code, value -> { result.set(value); returned.countDown(); }));
        if (!returned.await(4, TimeUnit.SECONDS)) throw new AssertionError("WebView did not evaluate: " + code);
        return result.get();
    }

    protected void awaitPage(WebView web, String label, String code) throws Exception {
        long end = SystemClock.elapsedRealtime() + 15000;
        do {
            if ("true".equals(eval(web, code))) return;
            SystemClock.sleep(110);
        } while (SystemClock.elapsedRealtime() < end);
        throw new AssertionError("Timed out: " + label);
    }

    protected static WebView findWeb(View view) {
        if (view instanceof WebView) return (WebView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                WebView web = findWeb(group.getChildAt(i));
                if (web != null) return web;
            }
        }
        return null;
    }

    protected <T> T main(Supplier<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> {
            try { result.set(task.get()); } catch (Throwable t) { error.set(t); }
        });
        if (error.get() != null) throw new AssertionError(error.get());
        return result.get();
    }

    protected static <T> T waitFor(String label, Supplier<T> read) {
        long end = SystemClock.elapsedRealtime() + 18000;
        do {
            T result = read.get();
            if (result != null) return result;
            SystemClock.sleep(120);
        } while (SystemClock.elapsedRealtime() < end);
        throw new AssertionError("Timed out: " + label);
    }

    protected static Bundle message(String value) {
        Bundle b = new Bundle();
        b.putString("stream", value + "\n");
        return b;
    }
}
