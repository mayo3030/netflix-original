package com.minaflix.updatable;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** A non-active-mode tile. Only refresh the displayed countdown while the shade is open. */
public final class SleepTile extends TileService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean listening;
    private final Runnable tick = this::refresh;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed =
            (prefs, key) -> {
                handler.removeCallbacks(tick);
                if (listening) handler.post(tick);
            };

    @Override public void onStartListening() {
        super.onStartListening();
        listening = true;
        SleepTimer.prefs(this).registerOnSharedPreferenceChangeListener(changed);
        refresh();
    }

    @Override public void onStopListening() {
        listening = false;
        handler.removeCallbacks(tick);
        SleepTimer.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);
        super.onStopListening();
    }

    @Override public void onClick() {
        super.onClick();
        if (SleepTimer.active(this)) {
            SleepTimer.cancel(this);
        } else if (!SleepTimer.start(this, SleepTimer.preset(this))) {
            Toast.makeText(this, "تعذّر تشغيل مؤقت النوم.", Toast.LENGTH_SHORT).show();
        }
        refresh();
    }

    private void refresh() {
        handler.removeCallbacks(tick);
        if (!listening) return;
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean on = SleepTimer.active(this);
        long left = SleepTimer.remaining(this);
        long minutes = on ? (left + 59_999L) / 60_000L : SleepTimer.preset(this);
        String state = on && left == 0 ? "في انتظار أندرويد" :
                (on ? "باقي " : "") + minutes + " د" + (SleepTimer.precise(this) ? "" : " تقريبًا");
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(Build.VERSION.SDK_INT >= 29 ? "مؤقت النوم" : "مؤقت · " + state);
        if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(state);
        tile.setContentDescription("مؤقت إيقاف الوسائط النشطة، " + state
                + (on ? "، اضغط للإلغاء" : "، اضغط للتشغيل"));
        tile.updateTile();
        if (on) handler.postDelayed(tick, left == 0 ? 10_000L : 1 + (left - 1) % 60_000L);
    }
}
