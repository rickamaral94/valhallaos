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
 * Between the Valhalla launcher and AYN's firmware: a closed list of settings
 * that AYN's own service obeys (three of energy, two of the sticks' lights),
 * the screen's brightness,
 * and three requests that stock/scripts/teto.sh carries out: the idle apps it
 * may end, the processor plan of the game in front, and whether it asked
 * for sound without the equalizer.
 * Answers only apps signed with the same key. No free key, path, command or root.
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
            } else if ("boost".equals(method) && in != null) {
                int cpu = asked(in, "cpu", 0, 1, 2, 3, 4);
                if (cpu < 0) cpu = in.getBoolean("on") ? 1 : 0; // launcher before 0.22.0
                Settings.System.putInt(settings, "valhalla_impulso", cpu);
                Settings.System.putInt(settings, "valhalla_som_direto", in.getBoolean("direct") ? 1 : 0);
            } else if ("light".equals(method)) {
                return light(settings, in);
            } else if ("screen".equals(method)) {
                return screen(settings, in);
            } else if (!"get".equals(method)) {
                throw new IllegalArgumentException(method);
            }
            Bundle out = new Bundle();
            out.putInt("cpu", Settings.System.getInt(settings, "valhalla_impulso", 0));
            out.putInt("mode", Settings.System.getInt(settings, "performance_mode", -1));
            out.putInt("fan", Settings.System.getInt(settings, "fan_mode", -1));
            out.putInt("hz", Math.round(Settings.System.getFloat(settings, "peak_refresh_rate", -1)));
            return out;
        } finally {
            Binder.restoreCallingIdentity(caller);
        }
    }

    /** The screen's brightness, 1 to 255. With Android's automatic one on, it answers 0 and writes nothing. */
    private static Bundle screen(ContentResolver settings, Bundle in) {
        int wanted = in == null ? -1 : in.getInt("brightness", -1);
        if (in != null && (wanted < 1 || wanted > 255)) throw new IllegalArgumentException("brightness=" + wanted);
        boolean automatic = Settings.System.getInt(settings, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) != 0;
        if (in != null && !automatic) Settings.System.putInt(settings, Settings.System.SCREEN_BRIGHTNESS, wanted);
        Bundle out = new Bundle();
        out.putInt("brightness", automatic ? 0 : Settings.System.getInt(settings, Settings.System.SCREEN_BRIGHTNESS, 0));
        return out;
    }

    /** Left and right stick. Unchanged values are not written: each write makes AYN's app set the lights again. */
    private static Bundle light(ContentResolver settings, Bundle in) {
        String[] keys = {"joystick_light_enabled", "joystick_led_light_picker_color"};
        String[] names = {"on", "colors"}, usual = {"0,0", "#2BE0D8,#2BE0D8"};
        String[] shapes = {"[01],[01]", "#([0-9A-Fa-f]{2}){3,4},#([0-9A-Fa-f]{2}){3,4}"};
        String[] wanted = new String[2];
        for (int i = 0; in != null && i < 2; i++) {
            wanted[i] = in.getString(names[i]);
            if (wanted[i] != null && !wanted[i].matches(shapes[i])) throw new IllegalArgumentException(names[i]);
        }
        Bundle out = new Bundle();
        for (int i = 1; i >= 0; i--) { // the colour first, so the lights never come on in the old one
            String now = Settings.System.getString(settings, keys[i]);
            if (now == null) now = usual[i];
            if (wanted[i] != null && !wanted[i].equals(now)) {
                Settings.System.putString(settings, keys[i], wanted[i]);
                now = Settings.System.getString(settings, keys[i]);
            }
            out.putString(names[i], now);
        }
        return out;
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
