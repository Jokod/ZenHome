package tv.zenhome.actions;

import android.content.Context;
import android.media.AudioManager;
import android.view.KeyEvent;

import java.io.IOException;
import java.util.Locale;

import tv.zenhome.TextService;
import tv.zenhome.util.Io;

/** Remote keys sent from the web panel or MQTT. */
public final class KeyInjector {

    /** Runs a system command: an injection point for tests. */
    interface Runner {
        /** The command's exit code. */
        int run(String[] command) throws IOException, InterruptedException;
    }

    private KeyInjector() {}

    /** Runs the command, ignores its output and returns its exit code. */
    static int exec(String[] command) throws IOException, InterruptedException {
        Process p = Runtime.getRuntime().exec(command);
        try {
            Io.closeQuietly(p.getOutputStream());
            Io.closeQuietly(p.getInputStream());
            Io.closeQuietly(p.getErrorStream());
            return p.waitFor();
        } finally {
            p.destroy();
        }
    }

    /** Real command execution (tests inject their own). */
    static final Runner SYSTEM = new Runner() {
        @Override public int run(String[] command) throws IOException, InterruptedException {
            return exec(command);
        }
    };

    /** Sends the key and returns its normalized name. Throws if the key is unknown or the send fails. */
    public static String send(Context c, String key) throws IOException, InterruptedException {
        return send(c, key, SYSTEM);
    }

    static String send(Context c, String key, Runner runner) throws IOException, InterruptedException {
        if (key == null) throw new IllegalArgumentException("missing key");
        key = key.trim().toLowerCase(Locale.ROOT);
        String volume = volumeName(key);
        if (volume != null) {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, volumeAction(volume), AudioManager.FLAG_SHOW_UI);
            return volume;
        }
        int code = keyCode(key);
        if (code == 0) throw new IllegalArgumentException("unknown key: " + key);
        // Home and Back: through the accessibility service when active (reliable), else "input keyevent"
        if (TextService.globalAction(key)) return key;
        int exit = runner.run(new String[]{"input", "keyevent", String.valueOf(code)});
        if (exit != 0) {
            throw new IOException("input keyevent failed (code " + exit + "). On some TVs the web remote is limited.");
        }
        return key;
    }

    /** Normalized volume key name (vol_up, vol_down, mute), or null. */
    private static String volumeName(String key) {
        switch (key) {
            case "vol_up": case "volume_up": return "vol_up";
            case "vol_down": case "volume_down": return "vol_down";
            case "mute": return "mute";
            default: return null;
        }
    }

    private static int volumeAction(String volume) {
        switch (volume) {
            case "vol_up": return AudioManager.ADJUST_RAISE;
            case "vol_down": return AudioManager.ADJUST_LOWER;
            default: return AudioManager.ADJUST_TOGGLE_MUTE;
        }
    }

    /** Android key code, or 0 if unknown. */
    static int keyCode(String key) {
        switch (key) {
            case "home": return KeyEvent.KEYCODE_HOME;
            case "back": return KeyEvent.KEYCODE_BACK;
            case "up": return KeyEvent.KEYCODE_DPAD_UP;
            case "down": return KeyEvent.KEYCODE_DPAD_DOWN;
            case "left": return KeyEvent.KEYCODE_DPAD_LEFT;
            case "right": return KeyEvent.KEYCODE_DPAD_RIGHT;
            case "ok": case "enter": case "center": return KeyEvent.KEYCODE_DPAD_CENTER;
            case "menu": return KeyEvent.KEYCODE_MENU;
            case "tv": case "input": case "source": return KeyEvent.KEYCODE_TV_INPUT;
            // power/sleep: waking from deep sleep depends on the manufacturer
            case "power": case "power_toggle": return KeyEvent.KEYCODE_POWER;
            case "sleep": return KeyEvent.KEYCODE_SLEEP;
            case "wake": case "wakeup": return KeyEvent.KEYCODE_WAKEUP;
            case "play": return KeyEvent.KEYCODE_MEDIA_PLAY;
            case "pause": return KeyEvent.KEYCODE_MEDIA_PAUSE;
            case "play_pause": case "playpause": return KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            case "stop": return KeyEvent.KEYCODE_MEDIA_STOP;
            case "next": return KeyEvent.KEYCODE_MEDIA_NEXT;
            case "prev": case "previous": return KeyEvent.KEYCODE_MEDIA_PREVIOUS;
            case "forward": case "ffwd": case "fast_forward": return KeyEvent.KEYCODE_MEDIA_FAST_FORWARD;
            case "rewind": case "rew": return KeyEvent.KEYCODE_MEDIA_REWIND;
            case "ch_up": case "channel_up": return KeyEvent.KEYCODE_CHANNEL_UP;
            case "ch_down": case "channel_down": return KeyEvent.KEYCODE_CHANNEL_DOWN;
            default: return 0;
        }
    }
}
