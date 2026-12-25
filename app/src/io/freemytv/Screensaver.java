package io.freemytv;

import android.service.dreams.DreamService;
import android.view.KeyEvent;

import java.io.IOException;

/**
 * The Free My TV screensaver (enabled in Free My TV mode via `settings put secure screensaver_components`). The system
 * still decides when it starts and when the TV turns off (e.g. after 10 min idle, then 2 h later), as before: the app
 * doesn't change those timings. Any key exits; with Watch from the screensaver on (Home Settings), OK first opens the
 * title on screen in its app.
 */
public class Screensaver extends DreamService {
    /**
     * The remote's blue button (Screen Off): the next dream renders black over what's playing, instead of the
     * photos and the clock. Set by ScreenOffKey in this process (:home), read and cleared as the dream attaches.
     */
    static volatile boolean blackNext;
    /** The brightness ScreenOffKey set to 0 for the black dream, to put back when it ends: -1 none. */
    static volatile int restoreBrightness = -1;
    private DreamView view;
    private boolean black;
    private int savedBrightness = -1;

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        boolean black = blackNext;
        blackNext = false;
        if (black) {
            // Screen Off: black and nothing else, over the app that's playing. Music keeps playing (a dream
            // doesn't pause what's under it); any key ends it, as with a dream that isn't interactive.
            this.black = true;
            savedBrightness = restoreBrightness;   // ScreenOffKey's stash, or -1 when it didn't get that far
            restoreBrightness = -1;
            setInteractive(false);
            setFullscreen(true);
            setScreenBright(false);
            android.view.View blackView = new android.view.View(this);
            blackView.setBackgroundColor(0xFF000000);
            setContentView(blackView);
            return;
        }
        Watchdog.install(this);
        Ui.init(this);
        // Also here, not only when the home screen resumes: on Android 11 the dream is in the main process, and a TV
        // that idles here would go days without the home screen's check. ScreensaverAlone has reloaded the settings.
        ImmichPhotos.syncIfDue(this, null);
        setInteractive(Prefs.saverWatch());   // interactive: the keys come here instead of waking the TV
        setFullscreen(true);
        setScreenBright(true);
        view = new DreamView(this);
        setContentView(view);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (!isInteractive()) return super.dispatchKeyEvent(event);
        int code = event.getKeyCode();
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        // OK acts when it's released, so the app it opens doesn't get the release; any other key closes at once.
        if (ok ? event.getAction() == KeyEvent.ACTION_UP : event.getAction() == KeyEvent.ACTION_DOWN) {
            if (ok && view != null) view.watch();
            finish();
        }
        return true;
    }

    @Override public void onDreamingStarted() {
        super.onDreamingStarted();
        if (view != null) view.start();
    }

    @Override public void onDreamingStopped() {
        if (view != null) view.stop();
        restoreBrightness();
        super.onDreamingStopped();
    }

    @Override public void onDetachedFromWindow() {
        if (view != null) view.stop();
        restoreBrightness();
        super.onDetachedFromWindow();
    }

    /** The black dream (Screen Off) ends: the brightness ScreenOffKey set to 0 goes back to what it was. */
    private void restoreBrightness() {
        int back = savedBrightness;
        savedBrightness = -1;   // the first of the two exits does the work
        if (back < 0) return;   // a normal dream, or a black one whose brightness never changed
        android.content.Context c = this;
        new Thread(() -> {
            try (Adb adb = Adb.connect(c, 10_000, null)) {
                adb.shell("settings put system screen_brightness " + back);
                AppLog.w("Screen off: brightness back to " + back);
            } catch (IOException e) {
                AppLog.w("Screen off: brightness back: " + e.getMessage());
            }
        }, "screen-off-restore").start();
    }
}
