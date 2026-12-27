package org.valhallaos.ponte;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;

/**
 * Between the Valhalla launcher and AYN's firmware: a closed list of three
 * settings that AYN's own service obeys, and the list of idle apps that
 * stock/scripts/teto.sh may end. Answers only apps signed with the same
 * key. No free key, path, command or root.
 */
public class Bridge extends ContentProvider {
    @Override public Bundle call(String method, String arg, Bundle in) {
        if (getContext().getPackageManager().checkSignatures(Binder.getCallingUid(), Process.myUid())
                != PackageManager.SIGNATURE_MATCH) throw new SecurityException("only the Valhalla launcher");
        ContentResolver settings = getContext().getContentResolver();
        long caller = Binder.clearCallingIdentity();
        try {
            if ("set".equals(method) && in != null) {
                // Everything is checked before anything is written.
                int mode = asked(in, "mode", 0, 1, 2), fan = asked(in, "fan", 1, 4, 5), hz = asked(in, "hz", 60, 90, 120);
                if (mode >= 0) Settings.System.putInt(settings, "performance_mode", mode);
                if (fan >= 0) Settings.System.putInt(settings, "fan_mode", fan);
                if (hz >= 0) rate(settings, hz);
            } else if ("free".equals(method) && in != null) {
                String apps = in.getString("apps", "");
                if (!apps.matches("[0-9]+( [A-Za-z0-9._]+){0,200}")) throw new IllegalArgumentException("apps");
                Settings.System.putString(settings, "valhalla_liberar", apps);
            } else if (!"get".equals(method)) {
                throw new IllegalArgumentException(method);
            }
            Bundle out = new Bundle();
            out.putInt("mode", Settings.System.getInt(settings, "performance_mode", -1));
            out.putInt("fan", Settings.System.getInt(settings, "fan_mode", -1));
            out.putInt("hz", Math.round(Settings.System.getFloat(settings, "peak_refresh_rate", -1)));
            return out;
        } finally {
            Binder.restoreCallingIdentity(caller);
        }
    }

    /** Minimum and maximum together, as AYN's own button does; the minimum never passes the maximum. */
    private static void rate(ContentResolver settings, int hz) {
        String first = "peak_refresh_rate", second = "min_refresh_rate";
        if (Settings.System.getFloat(settings, second, 0) > hz) { String s = first; first = second; second = s; }
        Settings.System.putFloat(settings, first, hz);
        Settings.System.putFloat(settings, second, hz);
    }

    private static int asked(Bundle in, String key, int... allowed) {
        if (!in.containsKey(key)) return -1;
        int value = in.getInt(key, -1);
        for (int a : allowed) if (a == value) return value;
        throw new IllegalArgumentException(key + "=" + value);
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
