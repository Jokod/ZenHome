package tv.zenhome.actions;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.ContextWrapper;
import android.view.KeyEvent;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import tv.zenhome.TextService;
import tv.zenhome.TextServiceFixture;

public class KeyInjectorTest extends ActionsTestBase {

    /** Fake "input keyevent": records the commands and returns a chosen exit code. */
    private static final class Recorder implements KeyInjector.Runner {
        final List<String[]> commands = new ArrayList<>();
        int exit;

        @Override public int run(String[] command) {
            commands.add(command);
            return exit;
        }
    }

    @Test
    public void everyKeyAndAliasHasItsAndroidCode() {
        Object[][] table = {
                {"home", KeyEvent.KEYCODE_HOME}, {"back", KeyEvent.KEYCODE_BACK},
                {"up", KeyEvent.KEYCODE_DPAD_UP}, {"down", KeyEvent.KEYCODE_DPAD_DOWN},
                {"left", KeyEvent.KEYCODE_DPAD_LEFT}, {"right", KeyEvent.KEYCODE_DPAD_RIGHT},
                {"ok", KeyEvent.KEYCODE_DPAD_CENTER}, {"enter", KeyEvent.KEYCODE_DPAD_CENTER},
                {"center", KeyEvent.KEYCODE_DPAD_CENTER}, {"menu", KeyEvent.KEYCODE_MENU},
                {"tv", KeyEvent.KEYCODE_TV_INPUT}, {"input", KeyEvent.KEYCODE_TV_INPUT},
                {"source", KeyEvent.KEYCODE_TV_INPUT}, {"power", KeyEvent.KEYCODE_POWER},
                {"power_toggle", KeyEvent.KEYCODE_POWER}, {"sleep", KeyEvent.KEYCODE_SLEEP},
                {"wake", KeyEvent.KEYCODE_WAKEUP}, {"wakeup", KeyEvent.KEYCODE_WAKEUP},
                {"play", KeyEvent.KEYCODE_MEDIA_PLAY}, {"pause", KeyEvent.KEYCODE_MEDIA_PAUSE},
                {"play_pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE}, {"playpause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE},
                {"stop", KeyEvent.KEYCODE_MEDIA_STOP}, {"next", KeyEvent.KEYCODE_MEDIA_NEXT},
                {"prev", KeyEvent.KEYCODE_MEDIA_PREVIOUS}, {"previous", KeyEvent.KEYCODE_MEDIA_PREVIOUS},
                {"forward", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD}, {"ffwd", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD},
                {"fast_forward", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD}, {"rewind", KeyEvent.KEYCODE_MEDIA_REWIND},
                {"rew", KeyEvent.KEYCODE_MEDIA_REWIND}, {"ch_up", KeyEvent.KEYCODE_CHANNEL_UP},
                {"channel_up", KeyEvent.KEYCODE_CHANNEL_UP}, {"ch_down", KeyEvent.KEYCODE_CHANNEL_DOWN},
                {"channel_down", KeyEvent.KEYCODE_CHANNEL_DOWN},
        };
        for (Object[] row : table) {
            assertEquals((String) row[0], ((Integer) row[1]).intValue(), KeyInjector.keyCode((String) row[0]));
        }
        assertEquals(0, KeyInjector.keyCode("nope"));
    }

    @Test
    public void sendsTheKeyThroughInputKeyevent() throws Exception {
        Recorder shell = new Recorder();
        assertEquals("up", KeyInjector.send(app, "  UP ", shell));
        assertEquals(1, shell.commands.size());
        assertArrayEquals(new String[] {"input", "keyevent", String.valueOf(KeyEvent.KEYCODE_DPAD_UP)}, shell.commands.get(0));
    }

    @Test
    public void reportsAFailedInputCommand() throws Exception {
        Recorder shell = new Recorder();
        shell.exit = 3;
        try {
            KeyInjector.send(app, "up", shell);
            fail();
        } catch (IOException e) {
            assertEquals(true, e.getMessage().startsWith("input keyevent failed (code 3)"));
        }
    }

    @Test
    public void refusesMissingAndUnknownKeys() throws Exception {
        Recorder shell = new Recorder();
        try { KeyInjector.send(app, null, shell); fail(); } catch (IllegalArgumentException e) { assertEquals("missing key", e.getMessage()); }
        try { KeyInjector.send(app, "banana", shell); fail(); } catch (IllegalArgumentException e) { assertEquals("unknown key: banana", e.getMessage()); }
        assertEquals(0, shell.commands.size());
    }

    @Test
    public void volumeKeysUseTheAudioManagerAndReturnTheirCanonicalName() throws Exception {
        Recorder shell = new Recorder();
        String[][] names = {{"vol_up", "vol_up"}, {"volume_up", "vol_up"}, {"vol_down", "vol_down"},
                {"volume_down", "vol_down"}, {"mute", "mute"}};
        for (String[] n : names) assertEquals(n[0], n[1], KeyInjector.send(app, n[0], shell));
        assertEquals(0, shell.commands.size());
    }

    @Test
    public void volumeWithoutAnAudioManagerStillAnswers() throws Exception {
        Context noAudio = new ContextWrapper(app) {
            @Override public Object getSystemService(String name) { return Context.AUDIO_SERVICE.equals(name) ? null : super.getSystemService(name); }
        };
        assertEquals("vol_up", KeyInjector.send(noAudio, "vol_up", new Recorder()));
    }

    @Test
    public void homeAndBackGoThroughTheAccessibilityServiceWhenItIsActive() throws Exception {
        Recorder shell = new Recorder();
        TextService svc = TextServiceFixture.connect(false);
        try {
            assertEquals("home", KeyInjector.send(app, "home", shell));
            assertEquals("back", KeyInjector.send(app, "back", shell));
            assertEquals(0, shell.commands.size());
            assertEquals("up", KeyInjector.send(app, "up", shell));        // other keys do not go through it
            assertEquals(1, shell.commands.size());
        } finally {
            TextServiceFixture.disconnect(svc);
        }
        assertEquals("home", KeyInjector.send(app, "home", shell));         // service absent: fallback
        assertEquals(2, shell.commands.size());
    }

    @Test
    public void execRunsACommandAndReturnsItsExitCode() throws Exception {
        assertEquals(0, KeyInjector.exec(new String[] {"sh", "-c", "exit 0"}));
        assertEquals(3, KeyInjector.exec(new String[] {"sh", "-c", "exit 3"}));
        try {
            KeyInjector.exec(new String[] {"zenhome-no-such-command"});
            fail();
        } catch (IOException expected) { }
    }

    @Test
    public void theDefaultRunnerExecutesRealCommands() throws Exception {
        assertEquals(0, KeyInjector.SYSTEM.run(new String[] {"sh", "-c", "exit 0"}));
        try {
            KeyInjector.send(app, "up");                       // no "input" binary on the test machine
            fail();
        } catch (IOException expected) { }
    }
}
