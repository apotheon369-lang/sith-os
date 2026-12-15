package com.sith.os;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Settings and the home layout. Reads never throw: broken data gives the default. */
final class Store {
    /** Keys views may use. */
    static final String PAGES = "pages", DOCK = "dock", HIDDEN = "hidden", RECENT = "recent", WALL = "wall", LABELS = "labels",
            TERM_SIZE = "termSize", MOTION = "motion", NOTE = "note";
    private final SharedPreferences p;
    Store(Context c) { p = c.getSharedPreferences("sithos", 0); }
    String get(String k, String d) { return p.getString(k, d); }
    int get(String k, int d) { return p.getInt(k, d); }
    boolean get(String k, boolean d) { return p.getBoolean(k, d); }
    void put(String k, String v) { p.edit().putString(k, v).apply(); }
    void put(String k, int v) { p.edit().putInt(k, v).apply(); }
    void put(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    JSONArray array(String k) { try { return new JSONArray(p.getString(k, "[]")); } catch (JSONException | ClassCastException e) { return new JSONArray(); } }
    JSONObject object(String k) { try { return new JSONObject(p.getString(k, "{}")); } catch (JSONException | ClassCastException e) { return new JSONObject(); } }
    void put(String k, JSONArray v) { put(k, v.toString()); }
    void put(String k, JSONObject v) { put(k, v.toString()); }
    void onChange(SharedPreferences.OnSharedPreferenceChangeListener l) { p.registerOnSharedPreferenceChangeListener(l); }
    void off(SharedPreferences.OnSharedPreferenceChangeListener l) { p.unregisterOnSharedPreferenceChangeListener(l); }
}
