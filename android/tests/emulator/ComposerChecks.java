package it.posta.ci;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import org.json.JSONObject;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/** Runs the actual Compose activity and Chromium WebView on the Android emulator. */
public final class ComposerChecks extends Instrumentation {
    private Bundle args;

    @Override public void onCreate(Bundle b) { args = b; start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context app = getTargetContext();
            long code = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).getLongVersionCode();
            if (code <= 4000) throw new AssertionError("APK cannot upgrade 0.40.0: versionCode=" + code);
            checkTheme("light", 100, 1f);
            checkTheme("sepia", 130, 1.15f);
            checkTheme("dark", 100, 1f);
            result.putString("screen-checks", "3");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable t) {
            StringWriter message = new StringWriter();
            t.printStackTrace(new PrintWriter(message));
            result.putString("failure", message.toString());
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void checkTheme(String theme, int zoom, float fontSize) throws Exception {
        Context c = getTargetContext();
        c.getSharedPreferences("posta", Context.MODE_PRIVATE).edit()
            .putString("indirizzo", "https://127.0.0.1:18443").putString("chiave", args.getString("pin"))
            .putString("accesso", args.getString("cookie")).putBoolean("avvisi", false)
            .putBoolean("avvisiCalendario", false).putString("lingua", "it").putString("tema", theme)
            .putInt("scala", zoom).putFloat("dimensione", fontSize).commit();
        Intent intent = new Intent().setClassName(c, "it.posta.app.Compose")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("mailto", "mailto:anna@example.com?subject=Prova%20CI&body=Prima%20riga");
        Activity screen = startActivitySync(intent);
        try {
            WebView web = waitFor("composer WebView", () -> main(() -> findWeb(screen.getWindow().getDecorView())));
            awaitPage(web, "editable body", "window.posta && typeof window.ipc?.postMessage === 'function' && document.body.isContentEditable && document.body.innerText.includes('Prima riga')");
            checkLayout(web, theme, false);
            shot(theme + "-editor");
            runOnMainSync(() -> {
                web.requestFocus();
                c.getSystemService(InputMethodManager.class).showSoftInput(web, InputMethodManager.SHOW_IMPLICIT);
            });
            awaitPage(web, "focus", "(()=>{const b=document.body;b.focus();getSelection().selectAllChildren(b);getSelection().collapseToEnd();return b===document.activeElement})()");
            waitFor("keyboard", () -> main(() -> {
                WindowInsets insets = web.getRootWindowInsets();
                return insets != null && insets.isVisible(WindowInsets.Type.ime()) ? Boolean.TRUE : null;
            }));
            awaitPage(web, "multi-line text", "(()=>{let s='';for(let i=1;i<=24;i++)s+='\\nRiga di prova '+i;document.execCommand('insertText',false,s+'\\nUltima riga CI');return posta.leggi().includes('Ultima riga CI')})()");
            checkLayout(web, theme, true);
            shot(theme + "-tastiera");
            sendStatus(0, message(theme + ": tema, larghezza, crescita e ultima riga sopra la tastiera ok"));
        } finally {
            runOnMainSync(screen::finish);
        }
    }

    private void checkLayout(WebView web, String theme, boolean longText) throws Exception {
        final String expr = "(()=>{const b=document.body,r=b.getBoundingClientRect(),"
            + "s=getSelection(),p=s.rangeCount?s.getRangeAt(0).getBoundingClientRect():r,"
            + "c=getComputedStyle(b);return {width:document.documentElement.clientWidth,bodyWidth:r.width,"
            + "height:r.height,scroll:b.scrollWidth,caret:p.bottom,bg:c.backgroundColor,fg:c.color}})()";
        JSONObject last = null;
        long deadline = SystemClock.elapsedRealtime() + 12000;
        while (SystemClock.elapsedRealtime() < deadline) {
            JSONObject dom = new JSONObject(eval(web, expr));
            JSONObject nativeBox = main(() -> nativeBox(web));
            last = new JSONObject().put("dom", dom).put("native", nativeBox).put("theme", theme);
            int visibleWidth = nativeBox.getInt("width");
            double cssWidth = dom.getDouble("width"), measuredCSS = dom.getDouble("height");
            double scale = visibleWidth / Math.max(1, cssWidth);
            int height = nativeBox.getInt("height");
            double caretOnScreen = nativeBox.getInt("top") + dom.getDouble("caret") * scale;
            boolean bodyFits = Math.abs(cssWidth - dom.getDouble("bodyWidth")) <= 2 && dom.getDouble("scroll") <= cssWidth + 2;
            boolean exactWidth = Math.abs(visibleWidth - nativeBox.getInt("available")) <= 1;
            boolean exactHeight = Math.abs(height - measuredCSS * scale) <= 4;
            boolean currentColors = nativeBox.getString("bg").equals(dom.getString("bg"))
                && !dom.getString("fg").equals(dom.getString("bg"));
            boolean bottomVisible = dom.getDouble("caret") > 0 && caretOnScreen >= nativeBox.getInt("clipTop") - 4
                && caretOnScreen <= nativeBox.getInt("clipBottom") + 4;
            if (bodyFits && exactWidth && exactHeight && currentColors
                && (longText ? measuredCSS > 450 && bottomVisible : measuredCSS >= 190)) return;
            SystemClock.sleep(120);
        }
        throw new AssertionError((longText ? "Editor with keyboard: " : "Editor: ") + last);
    }

    private static JSONObject nativeBox(WebView web) {
        try {
            View editor = (View) web.getParent(), content = (View) editor.getParent();
            View background = content;
            while (!(background.getBackground() instanceof ColorDrawable)) background = (View) background.getParent();
            int rgb = ((ColorDrawable) background.getBackground()).getColor();
            Rect clip = new Rect();
            web.getGlobalVisibleRect(clip);
            int[] pos = new int[2];
            web.getLocationInWindow(pos);
            return new JSONObject().put("width", web.getWidth()).put("height", web.getHeight())
                .put("available", content.getWidth() - content.getPaddingLeft() - content.getPaddingRight())
                .put("top", pos[1]).put("clipTop", clip.top).put("clipBottom", clip.bottom)
                .put("bg", String.format(java.util.Locale.ROOT, "rgb(%d, %d, %d)", (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255));
        } catch (Exception e) { throw new AssertionError(e); }
    }

    private void shot(String label) throws Exception {
        Bitmap image = getUiAutomation().takeScreenshot();
        if (image == null) throw new AssertionError("No emulator screenshot: " + label);
        ParcelFileDescriptor[] pipes = getUiAutomation().executeShellCommandRw("cat > /data/local/tmp/posta-foto/" + label + ".png");
        try (ParcelFileDescriptor output = pipes[0]; OutputStream input = new ParcelFileDescriptor.AutoCloseOutputStream(pipes[1])) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, input)) throw new AssertionError("Cannot save " + label);
        } finally { image.recycle(); }
    }

    private String eval(WebView web, String code) throws Exception {
        AtomicReference<String> result = new AtomicReference<>();
        CountDownLatch returned = new CountDownLatch(1);
        runOnMainSync(() -> web.evaluateJavascript(code, value -> { result.set(value); returned.countDown(); }));
        if (!returned.await(4, TimeUnit.SECONDS)) throw new AssertionError("WebView did not evaluate: " + code);
        return result.get();
    }

    private void awaitPage(WebView web, String label, String code) throws Exception {
        long end = SystemClock.elapsedRealtime() + 15000;
        do {
            if ("true".equals(eval(web, code))) return;
            SystemClock.sleep(110);
        } while (SystemClock.elapsedRealtime() < end);
        throw new AssertionError("Timed out: " + label);
    }

    private static WebView findWeb(View view) {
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

    private <T> T main(Supplier<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> {
            try { result.set(task.get()); } catch (Throwable t) { error.set(t); }
        });
        if (error.get() != null) throw new AssertionError(error.get());
        return result.get();
    }

    private static <T> T waitFor(String label, Supplier<T> read) {
        long end = SystemClock.elapsedRealtime() + 18000;
        do {
            T result = read.get();
            if (result != null) return result;
            SystemClock.sleep(120);
        } while (SystemClock.elapsedRealtime() < end);
        throw new AssertionError("Timed out: " + label);
    }

    private static Bundle message(String value) {
        Bundle b = new Bundle();
        b.putString("stream", value + "\n");
        return b;
    }
}
