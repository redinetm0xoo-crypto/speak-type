package uk.m0ptn.speaktype;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Speak Type main screen:
 *   header, update banner, setup (bubble + mic + key), style, dictionary, try-it box, history, advanced,
 *   footer:  Built by M0PTN  |  v1.x  |  Update
 */
public class MainActivity extends Activity {

    static final String APP_NAME = "Speak Type";
    static final String BUILT_BY = "M0PTN";
    static final String BUILT_BY_LINK = "https://www.qrz.com/db/M0PTN";
    static final String REPO = "redinetm0xoo-crypto/speak-type";
    static final String LATEST_RELEASE = "https://github.com/" + REPO + "/releases/latest";
    static final String GROQ_KEYS = "https://console.groq.com/keys";

    // Colours (dark theme with amber accent, same as Find Pete)
    static final int BG = 0xFF0B1220, CARD = 0xFF131C2E, HDR = 0xFF0F1A30, LINE = 0xFF24314A,
            TX = 0xFFE6EDF7, MUT = 0xFF93A3BD, ACC = 0xFFF5A524, ACC_DARK = 0xFF1A1206,
            GOOD = 0xFF3DD68C, BAD = 0xFFE5484D, BTN2 = 0xFF2A3550;

    static final int REQ_MIC = 7;

    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService pool = Executors.newFixedThreadPool(2);
    Prefs prefs;

    TextView tvUpdate, tvBubbleStatus, tvMicStatus, tvKeyStatus, btnTry, tvTileStatus;
    EditText etKey, etDict, etLang, etBase, etStt, etLlm, etTry;
    LinearLayout historyBox;
    Recorder tryRec;
    boolean tryBusy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        try {
            getWindow().setStatusBarColor(HDR);
            getWindow().setNavigationBarColor(HDR);
        } catch (Exception ignored) { }
        buildUi();
        checkForUpdate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        refreshHistory();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveFields();
        if (tryRec != null && tryRec.isRecording()) { tryRec.cancel(); tryRec = null; setTryButton(); }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
    }

    // ---------- UI building helpers ----------

    int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 14));
        c.setPadding(dp(14), dp(12), dp(14), dp(14));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(12);
        parent.addView(c, p);
        TextView t = text(15, ACC, true);
        t.setText(title);
        t.setPadding(0, 0, 0, dp(6));
        c.addView(t);
        return c;
    }

    TextView note(LinearLayout parent, String s) {
        TextView t = text(13, MUT, false);
        t.setText(s);
        t.setPadding(0, dp(2), 0, dp(6));
        parent.addView(t);
        return t;
    }

    TextView button(LinearLayout parent, String label, boolean primary, View.OnClickListener l) {
        TextView b = text(14, primary ? ACC_DARK : TX, true);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(primary ? ACC : BTN2, 10));
        b.setPadding(dp(12), dp(11), dp(12), dp(11));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6);
        parent.addView(b, p);
        return b;
    }

    EditText field(LinearLayout parent, String hint, String value, boolean multi) {
        EditText e = new EditText(this);
        e.setTextColor(TX);
        e.setHintTextColor(0xFF5E6B85);
        e.setHint(hint);
        e.setText(value);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setBackground(round(BG, 10));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(3);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setSingleLine(true);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(4);
        p.bottomMargin = dp(4);
        parent.addView(e, p);
        return e;
    }

    interface Pick { void on(int i); }

    /** A row of choice chips; the selected one is amber. */
    void chips(LinearLayout parent, String[] labels, int selected, Pick pick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] cs = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView c = text(13, TX, true);
            c.setText(labels[i]);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(4), dp(9), dp(4), dp(9));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) p.leftMargin = dp(6);
            row.addView(c, p);
            cs[i] = c;
            c.setOnClickListener(v -> {
                for (int k = 0; k < cs.length; k++) styleChip(cs[k], k == idx);
                pick.on(idx);
            });
            styleChip(c, i == selected);
        }
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(4);
        rp.bottomMargin = dp(6);
        parent.addView(row, rp);
    }

    void styleChip(TextView c, boolean on) {
        c.setBackground(round(on ? ACC : BTN2, 18));
        c.setTextColor(on ? ACC_DARK : TX);
    }

    TextView label(LinearLayout parent, String s) {
        TextView t = text(13, TX, true);
        t.setText(s);
        t.setPadding(0, dp(8), 0, 0);
        parent.addView(t);
        return t;
    }

    // ---------- screen ----------

    void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(HDR);
        root.setFitsSystemWindows(true);

        // Header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(16), dp(12), dp(16), dp(12));
        TextView title = text(20, TX, true);
        title.setText(APP_NAME);
        head.addView(title);
        TextView sub = text(12, ACC, false);
        sub.setText("Talk instead of type, in any app");
        head.addView(sub);
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // Update banner
        tvUpdate = text(14, ACC_DARK, true);
        tvUpdate.setBackgroundColor(ACC);
        tvUpdate.setPadding(dp(16), dp(10), dp(16), dp(10));
        tvUpdate.setVisibility(View.GONE);
        root.addView(tvUpdate, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(14), dp(14), dp(14));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        buildSetup(content);
        buildBanking(content);
        buildStyle(content);
        buildTry(content);
        buildDictionary(content);
        buildHistory(content);
        buildAdvanced(content);

        // Footer: "Built by M0PTN  |  v1.x  |  Update"
        View line = new View(this);
        line.setBackgroundColor(LINE);
        root.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(9), 0, dp(9));
        foot.addView(plain("Built by "));
        foot.addView(link(BUILT_BY, v -> open(BUILT_BY_LINK)));
        foot.addView(plain("   |   "));
        foot.addView(link("v" + BuildConfig.VERSION_NAME, v -> showHistory()));
        foot.addView(plain("   |   "));
        foot.addView(link("Update", v -> open(LATEST_RELEASE)));
        root.addView(foot, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
    }

    void buildSetup(LinearLayout content) {
        LinearLayout c = card(content, "1 · Set up");

        tvBubbleStatus = text(14, TX, true);
        c.addView(tvBubbleStatus);
        button(c, "Turn on the bubble (Accessibility)", true, v -> {
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { }
            Toast.makeText(this, "Tap Speak Type (may be under Installed apps / Downloaded apps), then turn it on.", Toast.LENGTH_LONG).show();
        });
        note(c, "If Speak Type is greyed out or says \"Restricted setting\": tap App info below, then the ⋮ menu (top right) → "
                + "Allow restricted settings, then try again. Android does this for apps installed from outside the Play Store.");
        button(c, "App info", false, v -> {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) { }
        });

        tvMicStatus = text(14, TX, true);
        tvMicStatus.setPadding(0, dp(12), 0, 0);
        c.addView(tvMicStatus);
        button(c, "Allow microphone", false, v -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC));

        tvKeyStatus = text(14, TX, true);
        tvKeyStatus.setPadding(0, dp(12), 0, 0);
        c.addView(tvKeyStatus);
        note(c, "Speak Type uses Groq's Whisper to hear you and a language model to tidy the text. "
                + "Get a free key at console.groq.com/keys and paste it here. The key is stored only on this phone.");
        etKey = field(c, "gsk_…", prefs.key(), false);
        etKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout row = new LinearLayout(this);
        c.addView(row, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout l1 = new LinearLayout(this); l1.setOrientation(LinearLayout.VERTICAL);
        LinearLayout l2 = new LinearLayout(this); l2.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, -2, 1f);
        half2.leftMargin = dp(8);
        row.addView(l1, half);
        row.addView(l2, half2);
        button(l1, "Get a free key", false, v -> open(GROQ_KEYS));
        button(l2, "Save & test key", true, v -> testKey());

        label(c, "Show the bubble");
        chips(c, new String[]{"On", "Off"}, prefs.bubble() ? 0 : 1, i -> {
            prefs.put("bubble", i == 0);
            BubbleService.refresh();
        });
        note(c, "The bubble appears at the side of the screen when you tap into a text box and the keyboard opens. "
                + "Tap it to talk and tap again to stop, or hold it while you talk. Drag it to move it.");
    }

    static final String ADB_GRANT = "adb shell pm grant uk.m0ptn.speaktype android.permission.WRITE_SECURE_SETTINGS";

    void buildBanking(LinearLayout content) {
        LinearLayout c = card(content, "Banking apps (HSBC etc.)");
        note(c, "Some banking apps won't open while the bubble is on. Add the Speak Type tile to your quick settings: "
                + "pull down from the top of the screen twice, tap the pencil (Edit), and drag \"Speak Type\" into your tiles. "
                + "Then one tap turns the bubble off before banking.");
        if (Build.VERSION.SDK_INT >= 33) button(c, "Add the Speak Type tile", true, v -> addTile());
        tvTileStatus = text(14, TX, true);
        c.addView(tvTileStatus);
        note(c, "Turning it back ON from the tile needs a one-off setup from a PC with a USB cable "
                + "(Google's free adb tool, about 5 minutes; steps in ONE-TAP-ON-SETUP.md on the Speak Type GitHub page). "
                + "Run this once with the phone connected:");
        TextView cmd = text(12, ACC, false);
        cmd.setTypeface(Typeface.MONOSPACE);
        cmd.setText(ADB_GRANT);
        cmd.setTextIsSelectable(true);
        cmd.setBackground(round(BG, 8));
        cmd.setPadding(dp(10), dp(8), dp(10), dp(8));
        c.addView(cmd);
        button(c, "Copy command", false, v -> copy(ADB_GRANT));
        note(c, "Without the setup the tile still turns the bubble off; tapping it again opens the switch in Accessibility settings.");
    }

    /** Asks Android to add the tile to the quick settings panel (Android 13+), instead of finding it in Edit. */
    void addTile() {
        if (Build.VERSION.SDK_INT < 33) return;
        try {
            StatusBarManager sbm = getSystemService(StatusBarManager.class);
            sbm.requestAddTileService(new ComponentName(this, ToggleTile.class), "Speak Type",
                    Icon.createWithResource(this, R.drawable.ic_tile), getMainExecutor(), result -> {
                        String msg;
                        if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) msg = "Tile added. Swipe down to see it.";
                        else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) msg = "The tile is already in your quick panel (swipe down twice and look through the pages).";
                        else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) msg = "Tile not added.";
                        else msg = "Android couldn't add the tile (code " + result + "). Add it from the quick panel's Edit screen.";
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                    });
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't ask Android to add the tile: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    void buildStyle(LinearLayout content) {
        LinearLayout c = card(content, "2 · How your words are written");
        label(c, "Clean-up");
        chips(c, new String[]{"Off", "Clean", "Formal", "Casual"}, prefs.style(), i -> prefs.put("style", i));
        note(c, "Off: exactly what was heard.  Clean: removes um/uh, false starts and self-corrections, adds punctuation.  "
                + "Formal: also tidies for work emails.  Casual: relaxed, for messages.");
        label(c, "Spelling");
        chips(c, new String[]{"British", "American"}, prefs.british() ? 0 : 1, i -> prefs.put("british", i == 0));
        label(c, "Insert text by");
        chips(c, new String[]{"Paste", "Set text"}, prefs.insert(), i -> prefs.put("insert", i));
        note(c, "Paste works in most apps and keeps formatting (it uses the clipboard). If an app ignores it, try Set text. "
                + "If neither works the text is left on the clipboard for you to paste.");
        label(c, "Language");
        etLang = field(c, "Blank = detect automatically, or a code like en, fr, de", prefs.lang(), false);
    }

    void buildTry(LinearLayout content) {
        LinearLayout c = card(content, "3 · Try it here");
        note(c, "Tap the button, speak, then tap again. The result is added where the cursor is.");
        etTry = field(c, "Your words appear here…", "", true);
        btnTry = button(c, "", true, v -> tryToggle());
        setTryButton();
        button(c, "Copy all", false, v -> copy(etTry.getText().toString()));
    }

    void buildDictionary(LinearLayout content) {
        LinearLayout c = card(content, "Dictionary");
        note(c, "Names and unusual words to spell correctly, one per line (e.g. M0PTN, Thorlux, Find Pete).");
        etDict = field(c, "One word or name per line", prefs.dict(), true);
    }

    void buildHistory(LinearLayout content) {
        LinearLayout c = card(content, "History");
        note(c, "Your last " + Prefs.MAX_HISTORY + " dictations, kept on this phone only. Tap one to copy it.");
        historyBox = new LinearLayout(this);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(historyBox);
        button(c, "Clear history", false, v -> { prefs.clearHistory(); refreshHistory(); });
    }

    void buildAdvanced(LinearLayout content) {
        LinearLayout c = card(content, "Advanced");
        note(c, "Any OpenAI-compatible service works. Defaults are Groq: "
                + Prefs.DEF_STT + " to hear you, " + Prefs.DEF_LLM + " to tidy the text.");
        label(c, "API address");
        etBase = field(c, Prefs.DEF_BASE, prefs.sp.getString("base", ""), false);
        label(c, "Speech-to-text model");
        etStt = field(c, Prefs.DEF_STT, prefs.sp.getString("stt", ""), false);
        label(c, "Clean-up model");
        etLlm = field(c, Prefs.DEF_LLM, prefs.sp.getString("llm", ""), false);
        button(c, "Reset to Groq defaults", false, v -> {
            etBase.setText(""); etStt.setText(""); etLlm.setText("");
            saveFields();
            Toast.makeText(this, "Reset to Groq defaults", Toast.LENGTH_SHORT).show();
        });
    }

    // ---------- status ----------

    void saveFields() {
        if (etKey == null) return;
        prefs.put("key", etKey.getText().toString().trim());
        prefs.put("dict", etDict.getText().toString());
        prefs.put("lang", etLang.getText().toString().trim());
        prefs.put("base", etBase.getText().toString().trim());
        prefs.put("stt", etStt.getText().toString().trim());
        prefs.put("llm", etLlm.getText().toString().trim());
        BubbleService.refresh();
    }

    boolean bubbleEnabled() {
        if (BubbleService.instance != null) return true;
        String on = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on == null) return false;
        String me = new ComponentName(this, BubbleService.class).flattenToString();
        String meShort = new ComponentName(this, BubbleService.class).flattenToShortString();
        for (String s : on.split(":")) if (s.equalsIgnoreCase(me) || s.equalsIgnoreCase(meShort)) return true;
        return false;
    }

    boolean micAllowed() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    void refreshStatus() {
        boolean b = bubbleEnabled();
        tvBubbleStatus.setText(b ? "✓ Bubble service is on" : "✗ Bubble service is off");
        tvBubbleStatus.setTextColor(b ? GOOD : BAD);
        boolean m = micAllowed();
        tvMicStatus.setText(m ? "✓ Microphone allowed" : "✗ Microphone not allowed yet");
        tvMicStatus.setTextColor(m ? GOOD : BAD);
        if (tvTileStatus != null) {
            boolean g = ToggleTile.canSwitchOn(this);
            tvTileStatus.setText(g ? "✓ One-tap ON is set up" : "✗ One-tap ON not set up yet (tile can still turn it off)");
            tvTileStatus.setTextColor(g ? GOOD : MUT);
        }
        boolean k = !prefs.key().isEmpty();
        tvKeyStatus.setText(k ? "✓ API key saved" : "✗ No API key yet");
        tvKeyStatus.setTextColor(k ? GOOD : BAD);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshStatus();
        if (requestCode == REQ_MIC && !micAllowed() && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            Toast.makeText(this, "Allow the microphone in App info → Permissions.", Toast.LENGTH_LONG).show();
        }
    }

    void testKey() {
        saveFields();
        refreshStatus();
        if (prefs.key().isEmpty()) { Toast.makeText(this, "Paste your key first.", Toast.LENGTH_SHORT).show(); return; }
        tvKeyStatus.setText("… testing key");
        tvKeyStatus.setTextColor(MUT);
        pool.execute(() -> {
            String err = Transcriber.testKey(prefs);
            ui.post(() -> {
                if (err == null) {
                    tvKeyStatus.setText("✓ API key works");
                    tvKeyStatus.setTextColor(GOOD);
                } else {
                    tvKeyStatus.setText("✗ " + err);
                    tvKeyStatus.setTextColor(BAD);
                }
            });
        });
    }

    // ---------- try-it box ----------

    void setTryButton() {
        if (btnTry == null) return;
        if (tryBusy) {
            btnTry.setText("Working…");
            btnTry.setBackground(round(BTN2, 10));
            btnTry.setTextColor(TX);
        } else if (tryRec != null && tryRec.isRecording()) {
            btnTry.setText("■  Stop");
            btnTry.setBackground(round(BAD, 10));
            btnTry.setTextColor(0xFFFFFFFF);
        } else {
            btnTry.setText("●  Tap to talk");
            btnTry.setBackground(round(ACC, 10));
            btnTry.setTextColor(ACC_DARK);
        }
    }

    void tryToggle() {
        if (tryBusy) return;
        saveFields();
        if (tryRec != null && tryRec.isRecording()) {
            final Recorder r = tryRec;
            tryRec = null;
            ui.removeCallbacks(tryPoll);
            long len = r.stop();
            if (r.wasSilent(len)) {
                Toast.makeText(this, "Didn't catch that.", Toast.LENGTH_SHORT).show();
                setTryButton();
                return;
            }
            tryBusy = true;
            setTryButton();
            pool.execute(() -> {
                String err = null;
                Transcriber.Result res = null;
                try { res = Transcriber.run(prefs, r.file); } catch (Exception e) { err = e.getMessage(); }
                final String fe = err;
                final Transcriber.Result fr = res;
                ui.post(() -> {
                    tryBusy = false;
                    setTryButton();
                    if (fe != null) { Toast.makeText(this, fe, Toast.LENGTH_LONG).show(); return; }
                    if (fr == null || fr.text.isEmpty()) { Toast.makeText(this, "Didn't catch that.", Toast.LENGTH_SHORT).show(); return; }
                    insertTry(fr.text);
                    prefs.addHistory(fr.raw, fr.text);
                    refreshHistory();
                });
            });
            return;
        }
        if (!micAllowed()) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC); return; }
        if (prefs.key().isEmpty()) { Toast.makeText(this, "Add your API key in step 1 first.", Toast.LENGTH_LONG).show(); return; }
        tryRec = new Recorder(new File(getCacheDir(), "try.m4a"));
        try {
            tryRec.start();
        } catch (Exception e) {
            tryRec = null;
            Toast.makeText(this, "Microphone not available: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        ui.post(tryPoll);
        setTryButton();
    }

    final Runnable tryPoll = new Runnable() {
        @Override public void run() {
            if (tryRec != null && tryRec.isRecording()) {
                tryRec.poll();
                ui.postDelayed(this, 80);
            }
        }
    };

    void insertTry(String t) {
        String cur = etTry.getText().toString();
        int s = Math.max(0, etTry.getSelectionStart()), e = Math.max(s, etTry.getSelectionEnd());
        if (s > cur.length()) s = cur.length();
        if (e > cur.length()) e = cur.length();
        if (s > 0 && !Character.isWhitespace(cur.charAt(s - 1))) t = " " + t;
        etTry.getText().replace(s, e, t);
        etTry.setSelection(Math.min(etTry.length(), s + t.length()));
    }

    // ---------- history ----------

    void refreshHistory() {
        if (historyBox == null) return;
        historyBox.removeAllViews();
        JSONArray h = prefs.history();
        if (h.length() == 0) {
            TextView t = text(13, MUT, false);
            t.setText("Nothing yet.");
            historyBox.addView(t);
            return;
        }
        for (int i = 0; i < h.length(); i++) {
            JSONObject o = h.optJSONObject(i);
            if (o == null) continue;
            final String out = o.optString("out");
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setBackground(round(BG, 10));
            item.setPadding(dp(10), dp(8), dp(10), dp(8));
            TextView when = text(11, MUT, false);
            when.setText(DateFormat.format("d MMM HH:mm", o.optLong("t")));
            item.addView(when);
            TextView body = text(14, TX, false);
            body.setText(out);
            body.setMaxLines(4);
            body.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(body);
            item.setOnClickListener(v -> copy(out));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.bottomMargin = dp(6);
            historyBox.addView(item, p);
        }
    }

    void copy(String s) {
        if (s == null || s.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("Speak Type", s));
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
    }

    // ---------- footer, version history, update check (same as Find Pete) ----------

    TextView plain(String s) {
        TextView t = text(13, MUT, false);
        t.setText(s);
        return t;
    }

    TextView link(String s, View.OnClickListener l) {
        TextView t = text(13, ACC, true);
        SpannableString ss = new SpannableString(s);
        ss.setSpan(new UnderlineSpan(), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(ss);
        t.setOnClickListener(l);
        return t;
    }

    void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { }
    }

    void showHistory() {
        String body;
        try (InputStream in = getAssets().open("version_history.txt")) {
            body = new String(Transcriber.readAll(in), StandardCharsets.UTF_8);
        } catch (Exception e) {
            body = "Version history unavailable.";
        }
        TextView t = text(14, TX, false);
        t.setText(body);
        t.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Version History").setView(sv).setPositiveButton("Back", null).show();
    }

    static String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "SpeakType/" + BuildConfig.VERSION_NAME);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) { return new String(Transcriber.readAll(in), StandardCharsets.UTF_8); }
        } finally {
            c.disconnect();
        }
    }

    /** Shows the amber banner when GitHub's newest release tag is higher than this app's version. */
    void checkForUpdate() {
        pool.execute(() -> {
            try {
                JSONObject r = new JSONObject(httpGet("https://api.github.com/repos/" + REPO + "/releases/latest"));
                String tag = r.optString("tag_name", "").replaceFirst("^[vV]", "");
                if (tag.isEmpty() || compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) return;
                String link = LATEST_RELEASE;
                JSONArray assets = r.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        if (a.optString("name").endsWith(".apk")) { link = a.optString("browser_download_url", link); break; }
                    }
                }
                final String fl = link;
                ui.post(() -> {
                    tvUpdate.setText("Update available: v" + tag + " – tap to download");
                    tvUpdate.setOnClickListener(v -> open(fl));
                    tvUpdate.setVisibility(View.VISIBLE);
                });
            } catch (Exception ignored) { }
        });
    }

    static int compareVersions(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? parseIntSafe(x[i]) : 0;
            int q = i < y.length ? parseIntSafe(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    static int parseIntSafe(String s) {
        try { return Integer.parseInt(s.replaceAll("[^0-9]", "")); } catch (Exception e) { return 0; }
    }
}
