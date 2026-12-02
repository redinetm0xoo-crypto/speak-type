package uk.m0ptn.speaktype;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The floating mic bubble (like Wispr Flow on Android).
 * Appears when a text box in any app is active and the keyboard is open.
 *   Tap         -> start listening, tap again to stop
 *   Hold        -> listen while held, release to stop
 *   Drag        -> move it (snaps to the nearest side)
 * The text is then typed into the box that was active when you started.
 */
public class BubbleService extends AccessibilityService {

    static volatile BubbleService instance;

    static final long MAX_RECORD_MS = 5 * 60 * 1000;
    static final long HOLD_MS = 450;

    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService pool = Executors.newSingleThreadExecutor();

    Prefs prefs;
    WindowManager wm;
    BubbleView bubble;
    WindowManager.LayoutParams lp;
    boolean shown;
    int size;

    Recorder rec;
    AccessibilityNodeInfo target;

    final Runnable evaluate = this::evaluate;
    final Runnable levelTick = new Runnable() {
        @Override public void run() {
            if (rec != null && rec.isRecording()) {
                bubble.setLevel(rec.poll());
                h.postDelayed(this, 80);
            }
        }
    };
    final Runnable spinTick = new Runnable() {
        @Override public void run() {
            if (bubble.state == BubbleView.BUSY) {
                bubble.tick();
                h.postDelayed(this, 30);
            }
        }
    };
    final Runnable autoStop = () -> { if (bubble.state == BubbleView.REC) stopRecording(); };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        prefs = new Prefs(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        size = dp(64);
        bubble = new BubbleView(this);
        lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        lp.x = prefs.bx() >= 0 ? prefs.bx() : dm.widthPixels - size;
        lp.y = prefs.by() >= 0 ? prefs.by() : (int) (dm.heightPixels * 0.30f);
        setupTouch();
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        cleanup();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    void cleanup() {
        if (rec != null) rec.cancel();
        hide();
        instance = null;
        pool.shutdownNow();
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        h.removeCallbacks(evaluate);
        h.postDelayed(evaluate, 150);
    }

    /** Called from the app when settings change. */
    static void refresh() {
        BubbleService s = instance;
        if (s != null) s.h.post(s.evaluate);
    }

    // ---------- show / hide ----------

    void evaluate() {
        if (bubble == null) return;
        if (bubble.state != BubbleView.IDLE) { show(); return; }
        if (!prefs.bubble()) { hide(); return; }
        AccessibilityNodeInfo f = focused();
        boolean ok = f != null && f.isEditable() && !f.isPassword()
                && !getPackageName().equals(String.valueOf(f.getPackageName()))
                && keyboardOpen();
        if (ok) show(); else hide();
    }

    AccessibilityNodeInfo focused() {
        try { return findFocus(AccessibilityNodeInfo.FOCUS_INPUT); } catch (Exception e) { return null; }
    }

    boolean keyboardOpen() {
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            if (ws == null || ws.isEmpty()) return true;   // can't tell: don't hide
            for (AccessibilityWindowInfo w : ws) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true;
            }
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    void show() {
        if (shown) return;
        try { wm.addView(bubble, lp); shown = true; } catch (Exception ignored) { }
    }

    void hide() {
        if (!shown) return;
        try { wm.removeView(bubble); } catch (Exception ignored) { }
        shown = false;
    }

    // ---------- touch ----------

    void setupTouch() {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop() * 2;
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            boolean dragging, held;
            final Runnable hold = () -> { held = true; startRecording(); };

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getRawX(); downY = ev.getRawY();
                        startX = lp.x; startY = lp.y;
                        dragging = false; held = false;
                        if (bubble.state == BubbleView.IDLE) h.postDelayed(hold, HOLD_MS);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float mx = ev.getRawX() - downX, my = ev.getRawY() - downY;
                        if (!dragging && !held && Math.hypot(mx, my) > slop) {
                            dragging = true;
                            h.removeCallbacks(hold);
                        }
                        if (dragging) {
                            lp.x = startX + (int) mx;
                            lp.y = startY + (int) my;
                            try { wm.updateViewLayout(bubble, lp); } catch (Exception ignored) { }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        h.removeCallbacks(hold);
                        if (dragging) snapToEdge();
                        else if (held) stopRecording();
                        else tap();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        h.removeCallbacks(hold);
                        if (held) stopRecording();
                        return true;
                }
                return false;
            }
        });
    }

    void snapToEdge() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        lp.x = (lp.x + size / 2 < dm.widthPixels / 2) ? 0 : dm.widthPixels - size;
        lp.y = Math.max(0, Math.min(lp.y, dm.heightPixels - size));
        try { wm.updateViewLayout(bubble, lp); } catch (Exception ignored) { }
        prefs.put("bx", lp.x);
        prefs.put("by", lp.y);
    }

    void tap() {
        if (bubble.state == BubbleView.IDLE) startRecording();
        else if (bubble.state == BubbleView.REC) stopRecording();
        // BUSY: ignore taps until the text is in
    }

    // ---------- record / transcribe / insert ----------

    void startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Open Speak Type and allow the microphone first.");
            return;
        }
        if (prefs.key().isEmpty()) {
            toast("Open Speak Type and add your API key first.");
            return;
        }
        target = focused();
        rec = new Recorder(new File(getCacheDir(), "bubble.m4a"));
        try {
            rec.start();
        } catch (Exception e) {
            rec = null;
            toast("Microphone not available: " + e.getMessage());
            return;
        }
        buzz(25);
        bubble.setState(BubbleView.REC);
        h.post(levelTick);
        h.postDelayed(autoStop, MAX_RECORD_MS);
    }

    void stopRecording() {
        h.removeCallbacks(autoStop);
        h.removeCallbacks(levelTick);
        if (rec == null) { bubble.setState(BubbleView.IDLE); return; }
        final Recorder r = rec;
        rec = null;
        long len = r.stop();
        buzz(15);
        if (r.wasSilent(len)) {
            r.file.delete();
            bubble.setState(BubbleView.IDLE);
            toast("Didn't catch that.");
            evaluate();
            return;
        }
        bubble.setState(BubbleView.BUSY);
        h.post(spinTick);
        pool.execute(() -> {
            try {
                Transcriber.Result res = Transcriber.run(prefs, r.file);
                h.post(() -> {
                    if (!res.text.isEmpty()) {
                        AccessibilityNodeInfo n = insert(res.text);
                        prefs.addHistory(res.raw, res.text);
                        if (res.pressEnter) h.postDelayed(() -> pressEnter(n), 250);
                    } else if (res.pressEnter) {
                        pressEnter(target);
                    } else {
                        toast("Didn't catch that.");
                    }
                    done();
                });
            } catch (Exception e) {
                h.post(() -> { toast("Speak Type: " + e.getMessage()); done(); });
            } finally {
                r.file.delete();
            }
        });
    }

    void done() {
        bubble.setState(BubbleView.IDLE);
        evaluate();
    }

    /** Presses the keyboard's Enter / Send key in the box ("send it" / "press enter"). Android 11+ only. */
    void pressEnter(AccessibilityNodeInfo n) {
        if (Build.VERSION.SDK_INT < 30) {
            toast("Press Enter yourself (Android 11 or newer can do this automatically).");
            return;
        }
        boolean ok = false;
        try {
            if (n != null && !n.refresh()) n = null;
            if (n == null) n = focused();
            if (n != null && Build.VERSION.SDK_INT >= 30) ok = n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
        } catch (Exception ignored) { }
        if (!ok) toast("This box has no Enter/Send action. Press it yourself.");
    }

    /** Types the text into the active box. Returns the box (or null if it was only copied). */
    AccessibilityNodeInfo insert(String text) {
        AccessibilityNodeInfo n = target;
        if (n != null) {
            try { if (!n.refresh()) n = null; } catch (Exception e) { n = null; }
        }
        if (n == null || !n.isEditable()) n = focused();
        if (n == null || !n.isEditable()) { copyOnly(text); return null; }

        // Work out what's already in the box and where the cursor is, to add a space if needed.
        CharSequence cs = n.getText();
        String existing = cs == null ? "" : cs.toString();
        try { if (n.isShowingHintText()) existing = ""; } catch (Exception ignored) { }
        int s = n.getTextSelectionStart(), en = n.getTextSelectionEnd();
        if (s < 0 || s > existing.length()) s = existing.length();
        if (en < s || en > existing.length()) en = s;
        String t = text;
        if (s > 0 && !Character.isWhitespace(existing.charAt(s - 1)) && !t.isEmpty()
                && ",.;:!?)".indexOf(t.charAt(0)) < 0) {
            t = " " + t;
        }

        boolean ok = false;
        if (prefs.insert() == Prefs.INSERT_PASTE) {
            ok = paste(n, t);
            if (!ok) ok = setText(n, existing, s, en, t);
        } else {
            ok = setText(n, existing, s, en, t);
            if (!ok) ok = paste(n, t);
        }
        if (!ok) { copyOnly(text); return null; }
        return n;
    }

    boolean paste(AccessibilityNodeInfo n, String t) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Speak Type", t));
            return n.performAction(AccessibilityNodeInfo.ACTION_PASTE);
        } catch (Exception e) {
            return false;
        }
    }

    boolean setText(AccessibilityNodeInfo n, String existing, int s, int en, String t) {
        try {
            String nw = existing.substring(0, s) + t + existing.substring(en);
            Bundle a = new Bundle();
            a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, nw);
            if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a)) return false;
            Bundle sel = new Bundle();
            int pos = s + t.length();
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos);
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos);
            n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    void copyOnly(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Speak Type", text));
            toast("Copied. Long-press the text box and tap Paste.");
        } catch (Exception e) {
            toast("Couldn't insert the text.");
        }
    }

    // ---------- helpers ----------

    void toast(String s) {
        h.post(() -> Toast.makeText(getApplicationContext(), s, Toast.LENGTH_LONG).show());
    }

    void buzz(long ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Exception ignored) { }
    }

    int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
