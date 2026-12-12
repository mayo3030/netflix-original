import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.view.KeyEvent;
import com.minaflix.updatable.SleepTile;
import com.minaflix.updatable.SleepTimer;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm;
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowSystemClock;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TimerTest {
    private Context context;
    private ShadowAlarmManager manager;
    private ShadowAudioManager audio;

    @Before public void prepare() {
        context = RuntimeEnvironment.getApplication();
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 12);
        manager = Shadows.shadowOf(context.getSystemService(AlarmManager.class));
        audio = Shadows.shadowOf(context.getSystemService(AudioManager.class));
        ShadowAlarmManager.setAutoSchedule(false);
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
    }

    @SuppressWarnings("deprecation")
    private Intent event() {
        ScheduledAlarm alarm = manager.peekNextScheduledAlarm();
        assertNotNull(alarm);
        assertNotNull(alarm.operation);
        assertTrue(alarm.operation.isImmutable());
        Intent i = Shadows.shadowOf(alarm.operation).getSavedIntent();
        assertEquals(SleepTimer.class.getName(), i.getComponent().getClassName());
        return new Intent(i);
    }

    private void deliver(Intent event) { new SleepTimer().onReceive(context, event); }
    private void advance(int minutes) { ShadowSystemClock.advanceBy(minutes, TimeUnit.MINUTES); }

    private void assertPause() {
        List<KeyEvent> events = audio.getDispatchedMediaKeyEvents();
        assertEquals(2, events.size());
        assertEquals(KeyEvent.ACTION_DOWN, events.get(0).getAction());
        assertEquals(KeyEvent.ACTION_UP, events.get(1).getAction());
        for (KeyEvent e : events) assertEquals(KeyEvent.KEYCODE_MEDIA_PAUSE, e.getKeyCode());
        assertNull(audio.getLastAudioFocusRequest());
    }

    @Test public void exactOneShotWithNoReplay() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        long now = SystemClock.elapsedRealtime();
        assertTrue(SleepTimer.start(context, 30));
        ScheduledAlarm alarm = manager.peekNextScheduledAlarm();
        assertEquals(AlarmManager.ELAPSED_REALTIME_WAKEUP, alarm.getType());
        assertEquals(now + 30 * 60_000L, alarm.getTriggerAtMs());
        assertTrue(alarm.isAllowWhileIdle());
        assertEquals(0L, alarm.getWindowLengthMs());
        assertEquals(0L, alarm.getIntervalMs());
        assertTrue(SleepTimer.precise(context));
        Intent i = event();
        deliver(i);
        assertTrue(audio.getDispatchedMediaKeyEvents().isEmpty());
        advance(29);
        assertEquals(60_000L, SleepTimer.remaining(context));
        advance(1);
        deliver(i);
        deliver(i);
        assertPause();
        assertFalse(SleepTimer.active(context));
    }

    @Test public void approximateWithGracePeriodAndStaleGuard() {
        assertTrue(SleepTimer.start(context, 15));
        assertFalse(SleepTimer.precise(context));
        assertNotEquals(0L, manager.peekNextScheduledAlarm().getWindowLengthMs());
        Intent i = event();
        advance(16);
        assertEquals(0, SleepTimer.remaining(context));
        assertTrue(SleepTimer.active(context));
        deliver(i);
        assertPause();
    }

    @Test public void veryLateAlarmCannotPauseAnotherSession() {
        assertTrue(SleepTimer.start(context, 45));
        Intent i = event();
        advance(51);
        deliver(i);
        assertFalse(SleepTimer.active(context));
        assertTrue(audio.getDispatchedMediaKeyEvents().isEmpty());
    }

    @Test public void replacementAndCancellationInvalidatePendingBroadcasts() {
        assertTrue(SleepTimer.start(context, 15));
        Intent first = event();
        assertTrue(SleepTimer.start(context, 15));
        Intent second = event();
        assertNotEquals(first.getAction(), second.getAction());
        assertEquals(1, manager.getScheduledAlarms().size());
        advance(15);
        deliver(first);
        assertTrue(SleepTimer.active(context));
        SleepTimer.cancel(context);
        assertTrue(manager.getScheduledAlarms().isEmpty());
        deliver(second);
        assertFalse(SleepTimer.active(context));
        assertTrue(audio.getDispatchedMediaKeyEvents().isEmpty());
    }

    @Test public void rebootInvalidatesSavedTimer() {
        assertTrue(SleepTimer.start(context, 90));
        Intent i = event();
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 13);
        advance(90);
        assertFalse(SleepTimer.active(context));
        deliver(i);
        assertTrue(audio.getDispatchedMediaKeyEvents().isEmpty());
    }

    @Test public void revokedExactAlarmIsNotShownAsActive() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        assertTrue(SleepTimer.start(context, 45));
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        assertFalse(SleepTimer.active(context));
        assertTrue(SleepTimer.start(context, 45));
        assertFalse(SleepTimer.precise(context));
    }

    @Test public void manualPauseAndInvalidPreset() {
        assertFalse(SleepTimer.start(context, -1));
        assertFalse(SleepTimer.start(context, Integer.MAX_VALUE));
        SleepTimer.setPreset(context, 0);
        assertEquals(30, SleepTimer.preset(context));
        assertTrue(manager.getScheduledAlarms().isEmpty());
        assertTrue(SleepTimer.pauseNow(context));
        assertPause();
    }

    @Test public void quickSettingsTileTogglesSelectedDuration() {
        SleepTimer.setPreset(context, 60);
        ServiceController<SleepTile> controller = Robolectric.buildService(SleepTile.class).create();
        SleepTile tile = controller.get();
        try {
            tile.onStartListening();
            assertEquals(Tile.STATE_INACTIVE, tile.getQsTile().getState());
            tile.onClick();
            assertEquals(Tile.STATE_ACTIVE, tile.getQsTile().getState());
            assertEquals(60 * 60_000L, SleepTimer.remaining(context));
            tile.onClick();
            assertEquals(Tile.STATE_INACTIVE, tile.getQsTile().getState());
            assertFalse(SleepTimer.active(context));
            assertTrue(manager.getScheduledAlarms().isEmpty());
        } finally {
            tile.onStopListening();
            // Robolectric 4.16's ShadowTileService cannot cast to ShadowService on destroy.
            // The test sandbox disposes the service after the listening lifecycle ends.
        }
    }
}
