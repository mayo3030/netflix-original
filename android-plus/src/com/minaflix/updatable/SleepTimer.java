package com.minaflix.updatable;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;

import java.util.UUID;

/** One local, elapsed-time alarm. Android picks the recipient of both media key events. */
public final class SleepTimer extends BroadcastReceiver {
    private static final String PREFS = "plus_sleep_timer";
    private static final String ID = "id", START = "started", END = "end", BOOT = "boot";
    private static final String EXACT = "exact", MINUTES = "minutes";
    private static final String ACTION = "com.minaflix.updatable.PAUSE.";
    // An inexact alarm can arrive much later in Doze. Avoid pausing future sessions.
    private static final long MAX_DELAY_MS = 5L * 60_000L;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean supported(int minutes) {
        return minutes == 15 || minutes == 30 || minutes == 45 || minutes == 60 || minutes == 90;
    }

    public static int preset(Context c) {
        int minutes = prefs(c).getInt(MINUTES, 30);
        return supported(minutes) ? minutes : 30;
    }

    public static void setPreset(Context c, int minutes) {
        if (supported(minutes)) prefs(c).edit().putInt(MINUTES, minutes).apply();
    }

    private static int bootCounter(Context c) {
        try {
            return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (RuntimeException unavailable) {
            return -1;
        }
    }

    private static boolean canUseExact(AlarmManager manager) {
        if (manager == null) return false;
        if (Build.VERSION.SDK_INT < 31) return true;
        try {
            return manager.canScheduleExactAlarms();
        } catch (RuntimeException denied) {
            return false;
        }
    }

    private static boolean valid(Context c, SharedPreferences p, long now) {
        long end = p.getLong(END, 0);
        if (p.getString(ID, null) == null || now < p.getLong(START, 0)
                || end <= 0 || now > end + MAX_DELAY_MS) return false;
        int boot = p.getInt(BOOT, -1);
        if (boot >= 0 && boot != bootCounter(c)) return false;
        // Revoking exact alarm access cancels the app's previously scheduled exact alarms.
        return !p.getBoolean(EXACT, false) || canUseExact(c.getSystemService(AlarmManager.class));
    }

    /** True while counting down or waiting briefly for a delayed alarm. */
    public static boolean active(Context c) {
        return valid(c, prefs(c), SystemClock.elapsedRealtime());
    }

    public static long remaining(Context c) {
        long now = SystemClock.elapsedRealtime();
        SharedPreferences p = prefs(c);
        return valid(c, p, now) ? Math.max(0L, p.getLong(END, 0L) - now) : 0L;
    }

    public static boolean precise(Context c) {
        if (active(c)) return prefs(c).getBoolean(EXACT, false);
        return canUseExact(c.getSystemService(AlarmManager.class));
    }

    private static PendingIntent operation(Context c, String token, int flags) {
        Intent intent = new Intent(c, SleepTimer.class).setAction(ACTION + token);
        return PendingIntent.getBroadcast(c, 0, intent, PendingIntent.FLAG_IMMUTABLE | flags);
    }

    private static void unschedule(Context c, String token) {
        if (token == null) return;
        try {
            PendingIntent old = operation(c, token, PendingIntent.FLAG_NO_CREATE);
            if (old == null) return;
            AlarmManager alarms = c.getSystemService(AlarmManager.class);
            if (alarms != null) alarms.cancel(old);
            old.cancel();
        } catch (RuntimeException ignored) {
            // The stored token changed first. Old broadcasts are harmless even if already queued.
        }
    }

    public static synchronized boolean start(Context c, int minutes) {
        if (!supported(minutes)) return false;
        AlarmManager alarms = c.getSystemService(AlarmManager.class);
        if (alarms == null) return false;
        SharedPreferences p = prefs(c);
        String old = p.getString(ID, null);
        String id = UUID.randomUUID().toString();
        long now = SystemClock.elapsedRealtime();
        long end = now + minutes * 60_000L;
        boolean exact = canUseExact(alarms);
        try {
            PendingIntent op = operation(c, id, 0);
            if (exact) {
                try {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, op);
                } catch (SecurityException permissionChanged) {
                    exact = false;
                }
            }
            if (!exact) {
                alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, op);
            }
        } catch (RuntimeException rejected) {
            unschedule(c, id);
            return false;
        }
        p.edit().putString(ID, id).putLong(START, now).putLong(END, end)
                .putBoolean(EXACT, exact).putInt(BOOT, bootCounter(c)).putInt(MINUTES, minutes)
                .apply();
        unschedule(c, old);
        return true;
    }

    private static void forget(SharedPreferences p) {
        p.edit().remove(ID).remove(START).remove(END).remove(EXACT).remove(BOOT).apply();
    }

    public static synchronized void cancel(Context c) {
        SharedPreferences p = prefs(c);
        String old = p.getString(ID, null);
        forget(p);
        unschedule(c, old);
    }

    /** True means the pause request was sent. No playback or account state is read. */
    public static boolean pauseNow(Context c) {
        try {
            AudioManager audio = c.getSystemService(AudioManager.class);
            if (audio == null) return false;
            long down = SystemClock.uptimeMillis();
            audio.dispatchMediaKeyEvent(new KeyEvent(down, down, KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
            audio.dispatchMediaKeyEvent(new KeyEvent(down, SystemClock.uptimeMillis(),
                    KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @Override public void onReceive(Context c, Intent intent) {
        synchronized (SleepTimer.class) {
            SharedPreferences p = prefs(c);
            String token = p.getString(ID, null);
            if (token == null || intent == null || !(ACTION + token).equals(intent.getAction())) return;
            long now = SystemClock.elapsedRealtime();
            if (!valid(c, p, now)) {
                forget(p);
                return;
            }
            if (now < p.getLong(END, 0)) return;
            forget(p);
            pauseNow(c);
        }
    }
}
