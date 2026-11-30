package it.panikattak.app;

import android.content.Context;
import android.util.Log;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

final class WakeAdaptation {
    static final String ENABLED = "settings.adaptiveWake";
    static final String CACHE = "adaptiveWake.cache";
    private static final AtomicBoolean pending = new AtomicBoolean();

    static android.content.SharedPreferences cache(Context c) {
        return c.getApplicationContext().getSharedPreferences("wake-adaptation",Context.MODE_PRIVATE);
    }

    static void invalidate(Context c) {
        Store.prefs(c).edit().remove(CACHE).apply();
        if(HabitHistory.unlocked(c))cache(c).edit().remove(CACHE).apply();
    }

    static boolean enabled(Context c) {
        return Store.prefs(c).getBoolean(ENABLED, false);
    }

    static void refresh(Context c) {
        if (!enabled(c) || !HabitHistory.enabled(c) || !HabitHistory.unlocked(c)
                || !pending.compareAndSet(false, true)) return;
        Context app = c.getApplicationContext();
        HabitHistory.IO.execute(() -> {
            // Allow a new request if the history changes during this calculation.
            pending.set(false);
            rebuild(app);
        });
    }

    private static void rebuild(Context c) {
        try {
            ZoneId zone = ZoneId.systemDefault();
            LocalDate today = LocalDate.now(zone);
            long revision;
            java.util.List<HabitStats.Event> events;
            synchronized (HabitHistory.class) {
                revision = HabitHistory.adaptationRevision;
                events = HabitHistory.events(c, today.minusDays(AdaptiveWake.LOOKBACK_DAYS + 1)
                        .atStartOfDay(zone).toInstant().toEpochMilli());
            }
            JSONObject cache = new JSONObject().put("zone", zone.getId());
            for (int n = 0; n <= 1; n++) {
                LocalDate date = today.plusDays(n);
                cache.put(date.toString(), new JSONObject(AdaptiveWake.recommendations(events, date, zone)));
            }
            synchronized (HabitHistory.class) {
                if (revision == HabitHistory.adaptationRevision && enabled(c) && HabitHistory.enabled(c)) {
                    cache(c).edit().putString(CACHE, cache.toString()).apply();
                }
            }
        } catch (Exception e) {
            invalidate(c);
            Log.w("PanikAttak", "Cannot update wake adaptation");
        }
    }

    static boolean shouldUseCamera(Context c, String routine, long at) {
        if (!HabitHistory.unlocked(c) || !enabled(c) || !HabitHistory.enabled(c)
                || !CameraGate.available(c)) return false;
        try {
            var cache = new JSONObject(cache(c).getString(CACHE, "{}"));
            ZoneId zone = ZoneId.systemDefault();
            if (!zone.getId().equals(cache.optString("zone"))) return false;
            var date = Instant.ofEpochMilli(at).atZone(zone).toLocalDate();
            JSONObject routines = cache.optJSONObject(date.toString());
            return routines != null && (routines.optLong(routine) & (1L << AdaptiveWake.bucket(at, zone))) != 0;
        } catch (org.json.JSONException invalid) {
            return false;
        }
    }
}
