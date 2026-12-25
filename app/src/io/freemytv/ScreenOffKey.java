package io.freemytv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import java.io.IOException;

/**
 * A remote button set to Screen Off was pressed (RemoteKeys). The key service's process (:keys) only sends
 * this; the work is :home's, through the TV's own ADB, the one the switch uses. KEYCODE_SLEEP is standby
 * here (sound stops with it), so instead the screensaver is started in a black rendering (Screensaver.black):
 * the dream draws over what's playing without pausing it, and any key ends it. Not exported.
 */
public class ScreenOffKey extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        try {
            Context c = context.getApplicationContext();
            if (!c.getSystemService(PowerManager.class).isInteractive()) return;
            if (!Capabilities.adb(c)) {   // as the Sleep Timer's button: needs Free My TV mode
                AppLog.w("Screen off button: needs Free My TV mode");
                return;
            }
            // The connection can wait for an approval: not on this thread, which the watchdog counts.
            new Thread(() -> {
                try (Adb adb = Adb.connect(c, 10_000, null)) {
                    // Backlight to the floor: the kernel's node is root-only, the system brightness reaches the
                    // panel (read as 102 on this TV). Stash what it was; the dream puts it back when it ends.
                    // 0 left over from a restore that never ran goes back to the TV's own 102.
                    String now = adb.shell("settings get system screen_brightness").trim();
                    int restore = now.matches("\\d+") ? Integer.parseInt(now) : 102;
                    Screensaver.restoreBrightness = restore == 0 ? 102 : restore;
                    adb.shell("settings put system screen_brightness 0");
                    Screensaver.blackNext = true;   // read and cleared as the dream attaches (:home)
                    adb.shell("am start -n com.android.systemui/.Somnambulator");
                    AppLog.w("Screen off: black screensaver, brightness 0 (back to " + Screensaver.restoreBrightness + ")");
                } catch (IOException e) {
                    Screensaver.blackNext = false;
                    Screensaver.restoreBrightness = -1;
                    AppLog.w("Screen off: " + e.getMessage());
                }
            }, "screen-off").start();
        } catch (RuntimeException e) {   // never a crash here: :home's watchdog counts it as the home screen's
            AppLog.w("Screen off button: " + e);
        }
    }
}
