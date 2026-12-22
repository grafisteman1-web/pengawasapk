package com.exambrow.pengawas;

import android.content.Context;
import android.content.SharedPreferences;

public final class PrefStore {
    private static final String PREF = "cbt_pengawas_prefs_v1";
    private final SharedPreferences sp;

    public PrefStore(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public String getServerUrl() {
        return sp.getString("server_url", "http://192.168.1.10:3000");
    }

    public void setServerUrl(String url) {
        String clean = (url == null ? "" : url.trim());
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        sp.edit().putString("server_url", clean).apply();
    }

    public void saveSession(String token, String username, String nama, String nip, String peran, boolean isAdmin) {
        sp.edit()
            .putString("auth_token", token)
            .putString("username", username)
            .putString("nama", nama)
            .putString("nip", nip == null ? "-" : nip)
            .putString("peran", peran == null ? "Pengawas" : peran)
            .putBoolean("is_admin", isAdmin)
            .apply();
    }

    public void clearSession() {
        sp.edit()
            .remove("auth_token")
            .remove("username")
            .remove("nama")
            .remove("nip")
            .remove("peran")
            .remove("is_admin")
            .apply();
    }

    public String getToken() { return sp.getString("auth_token", ""); }
    public String getUsername() { return sp.getString("username", ""); }
    public String getNama() { return sp.getString("nama", "Pengawas Ruang"); }
    public String getNip() { return sp.getString("nip", "-"); }
    public String getPeran() { return sp.getString("peran", "Pengawas"); }
    public boolean isAdmin() { return sp.getBoolean("is_admin", false); }
    public boolean isLoggedIn() { return !getToken().isEmpty(); }

    // Mode Lonceng: 0=Senyap, 1=Pelanggaran Saja (Darurat), 2=Penuh (Semua)
    public int getBellMode() { return sp.getInt("bell_mode", 2); }
    public void setBellMode(int mode) { sp.edit().putInt("bell_mode", mode).apply(); }

    public boolean isBypassSilent() { return sp.getBoolean("bypass_silent", true); }
    public void setBypassSilent(boolean v) { sp.edit().putBoolean("bypass_silent", v).apply(); }

    public boolean isVibrateEnabled() { return sp.getBoolean("vibrate_on", true); }
    public void setVibrateEnabled(boolean v) { sp.edit().putBoolean("vibrate_on", v).apply(); }

    public String getBaCacheJson() { return sp.getString("ba_store_json", "{\"kop\":{},\"records\":{}}"); }
    public void setBaCacheJson(String json) { sp.edit().putString("ba_store_json", json).apply(); }
}