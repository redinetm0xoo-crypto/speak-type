package uk.m0ptn.speaktype;

import android.Manifest;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/**
 * Quick Settings tile: one tap turns the Speak Type bubble (accessibility service) off or on,
 * e.g. before opening a banking app such as HSBC that refuses to run while it is on.
 *
 * OFF always works (the service switches itself off).
 * ON needs the one-off permission WRITE_SECURE_SETTINGS, granted from a PC with:
 *     adb shell pm grant uk.m0ptn.speaktype android.permission.WRITE_SECURE_SETTINGS
 * Without it, tapping the tile opens Speak Type's switch in Accessibility settings instead.
 */
public class ToggleTile extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        update();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isOn(this)) {
            turnOff(this);
        } else if (!turnOn(this)) {
            openAccessibilitySettings();
        }
        update();
        // The system takes a moment to apply the change; check again shortly after.
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::update, 700);
    }

    void update() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = isOn(this);
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Speak Type");
        if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(on ? "Bubble on" : "Off");
        t.updateTile();
    }

    void openAccessibilitySettings() {
        Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Toast.makeText(this, "Turn Speak Type on here (one-tap ON needs the PC setup in the app).", Toast.LENGTH_LONG).show();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(pi);
            } else {
                startActivityAndCollapseCompat(i);
            }
        } catch (Exception e) {
            try { startActivity(i); } catch (Exception ignored) { }
        }
    }

    @SuppressWarnings("deprecation")
    void startActivityAndCollapseCompat(Intent i) {
        startActivityAndCollapse(i);
    }

    // ---------- shared helpers (also used by MainActivity) ----------

    static String component(Context c) {
        return new ComponentName(c, BubbleService.class).flattenToString();
    }

    static boolean canSwitchOn(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean isOn(Context c) {
        if (BubbleService.instance != null) return true;
        String list = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        String me = component(c);
        String meShort = new ComponentName(c, BubbleService.class).flattenToShortString();
        for (String s : list.split(":")) if (s.equalsIgnoreCase(me) || s.equalsIgnoreCase(meShort)) return true;
        return false;
    }

    /** Switches the bubble off: by editing the setting if allowed, otherwise the service turns itself off. */
    static void turnOff(Context c) {
        if (canSwitchOn(c)) {
            try {
                ContentResolver cr = c.getContentResolver();
                String list = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                StringBuilder sb = new StringBuilder();
                if (list != null) {
                    String me = component(c);
                    String meShort = new ComponentName(c, BubbleService.class).flattenToShortString();
                    for (String s : list.split(":")) {
                        if (s.isEmpty() || s.equalsIgnoreCase(me) || s.equalsIgnoreCase(meShort)) continue;
                        if (sb.length() > 0) sb.append(':');
                        sb.append(s);
                    }
                }
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, sb.toString());
                return;
            } catch (Exception ignored) { }
        }
        BubbleService s = BubbleService.instance;
        if (s != null) s.disableSelf();
    }

    /** Switches the bubble on. Only possible with WRITE_SECURE_SETTINGS; returns false otherwise. */
    static boolean turnOn(Context c) {
        if (!canSwitchOn(c)) return false;
        try {
            ContentResolver cr = c.getContentResolver();
            String list = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            String me = component(c);
            String nw = (list == null || list.isEmpty()) ? me : list + ":" + me;
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, nw);
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
