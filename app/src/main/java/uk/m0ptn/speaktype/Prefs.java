package uk.m0ptn.speaktype;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/** All settings, stored on the phone only. */
public class Prefs {

    // Groq defaults (OpenAI-compatible API). Checked against console.groq.com/docs/models on 1 Dec 2026.
    static final String DEF_BASE = "https://api.groq.com/openai/v1";
    static final String DEF_STT = "whisper-large-v3-turbo";
    static final String DEF_LLM = "llama-3.3-70b-versatile";

    static final int STYLE_OFF = 0, STYLE_CLEAN = 1, STYLE_FORMAL = 2, STYLE_CASUAL = 3;
    static final int INSERT_PASTE = 0, INSERT_SET = 1;
    static final int MAX_HISTORY = 50;

    final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("speaktype", Context.MODE_PRIVATE);
    }

    String key()      { return sp.getString("key", "").trim(); }
    String base()     { String b = sp.getString("base", DEF_BASE).trim(); if (b.isEmpty()) b = DEF_BASE; return b.replaceAll("/+$", ""); }
    String stt()      { String s = sp.getString("stt", DEF_STT).trim(); return s.isEmpty() ? DEF_STT : s; }
    String llm()      { String s = sp.getString("llm", DEF_LLM).trim(); return s.isEmpty() ? DEF_LLM : s; }
    int style()       { return sp.getInt("style", STYLE_CLEAN); }
    boolean british() { return sp.getBoolean("british", true); }
    String lang()     { return sp.getString("lang", "").trim().toLowerCase(); }
    String dict()     { return sp.getString("dict", ""); }
    int insert()      { return sp.getInt("insert", INSERT_PASTE); }
    boolean bubble()  { return sp.getBoolean("bubble", true); }
    int bx()          { return sp.getInt("bx", -1); }
    int by()          { return sp.getInt("by", -1); }

    void put(String k, String v)  { sp.edit().putString(k, v).apply(); }
    void put(String k, int v)     { sp.edit().putInt(k, v).apply(); }
    void put(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }

    /** Dictionary words, one per line, cleaned up. */
    String[] dictWords() {
        String[] lines = dict().split("\\r?\\n");
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String l : lines) { l = l.trim(); if (!l.isEmpty()) out.add(l); }
        return out.toArray(new String[0]);
    }

    JSONArray history() {
        try { return new JSONArray(sp.getString("history", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    void addHistory(String raw, String out) {
        try {
            JSONArray old = history();
            JSONArray n = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("raw", raw);
            o.put("out", out);
            n.put(o);
            for (int i = 0; i < old.length() && n.length() < MAX_HISTORY; i++) n.put(old.get(i));
            sp.edit().putString("history", n.toString()).apply();
        } catch (Exception ignored) { }
    }

    void clearHistory() { sp.edit().remove("history").apply(); }
}
