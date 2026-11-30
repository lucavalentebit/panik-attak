package it.panikattak.app;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class NightRinger {
    static final String ENABLED = "settings.nightRinger";
    static final String WATCH = "night.watch", CHECK = "night.check", RESTORE = "night.restore";
    private static final String TARGET = "night.target", MODE = "night.mode", VOLUME = "night.volume";
    private static final String FILTER = "night.filter", UNTIL = "night.until", STATUS = "night.status";
    private static final String RUNS = "night.runs", ACTIVE_MODE = "night.activeMode";
    private static final long WINDOW = 20 * 60_000L, MAX_OBSERVATION_DELAY = 10 * 60_000L;
    private static final LocalTime OBSERVATION_START = LocalTime.of(3, 40);

    static boolean enabled(Context c) {
        return Store.prefs(c).getBoolean(ENABLED, false);
    }

    private static boolean needed(Context c) {
        if (!enabled(c)) return false;
        for (var routine : Store.routines(c)) {
            if (Store.enabled(c, routine.id)) return true;
        }
        return false;
    }

    static boolean quiet(int mode) {
        return mode == AudioManager.RINGER_MODE_SILENT || mode == AudioManager.RINGER_MODE_VIBRATE;
    }

    static int mode(Context c) {
        int reported = c.getSystemService(AudioManager.class).getRingerMode();
        // Priority DND can mask vibration as silent in the public AudioManager mode.
        if (reported == AudioManager.RINGER_MODE_SILENT && Settings.Global.getInt(c.getContentResolver(),
                Settings.Global.MODE_RINGER, reported) == AudioManager.RINGER_MODE_VIBRATE) {
            return AudioManager.RINGER_MODE_VIBRATE;
        }
        return reported;
    }

    static boolean isQuiet(Context c) {
        return quiet(mode(c)) && !CallRinger.audible(c.getSystemService(AudioManager.class));
    }

    static long nextObservation(long now, ZoneId zone) {
        var date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        long at = date.atTime(OBSERVATION_START).atZone(zone).toInstant().toEpochMilli();
        return at > now ? at : date.plusDays(1).atTime(OBSERVATION_START).atZone(zone).toInstant().toEpochMilli();
    }

    private static PendingIntent pending(Context c, String action) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, NightRingerReceiver.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean holdingPreviousMode(Context c){return Store.prefs(c).contains(MODE);}

    static void schedule(Context c) {
        try {
            var manager = c.getSystemService(AlarmManager.class);
            var prefs = Store.prefs(c);
            long now = System.currentTimeMillis();
            if (prefs.contains(MODE) && prefs.getLong(UNTIL, 0) <= now) restore(c);
            if (!needed(c) || !Scheduler.allowed(c)) {
                manager.cancel(pending(c, WATCH));
                manager.cancel(pending(c, CHECK));
                prefs.edit().remove(TARGET).apply();
                c.stopService(new Intent(c, NightRingerService.class));
                if (!enabled(c)) restore(c);
                return;
            }
            long next = nextObservation(now, ZoneId.systemDefault());
            long existing = prefs.getLong(TARGET, 0);
            if (existing == next || existing <= now && now - existing < MAX_OBSERVATION_DELAY) return;
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending(c, WATCH));
            prefs.edit().putLong(TARGET, next).apply();
        } catch (RuntimeException error) {
            Log.w("PanikAttak", "Cannot schedule overnight ringer check", error);
        }
    }

    static void recover(Context c) {
        var prefs = Store.prefs(c);
        prefs.edit().remove(TARGET).apply();
        if (prefs.contains(MODE)) {
            try {
                long until = prefs.getLong(UNTIL, 0);
                if (until <= System.currentTimeMillis()) restore(c);
                else scheduleRestore(c, until);
            } catch (RuntimeException error) {
                Log.w("PanikAttak", "Cannot recover overnight ringer window", error);
                restore(c);
            }
        }
        schedule(c);
    }

    static void startObservation(Context c) {
        long at = Store.prefs(c).getLong(TARGET, 0);
        long now = System.currentTimeMillis();
        if (at <= 0 || at > now) return;
        Store.prefs(c).edit().remove(TARGET).apply();
        schedule(c);
        if (!needed(c) || now - at >= MAX_OBSERVATION_DELAY) return;
        try {
            c.startForegroundService(new Intent(c, NightRingerService.class));
        } catch (RuntimeException error) {
            status(c, "unavailable");
            Log.w("PanikAttak", "Cannot observe ringer mode", error);
        }
    }

    static void scheduleCheck(Context c, long started) {
        c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                started + WINDOW, pending(c, CHECK));
    }

    private static List<NightRingerWindow.Run> occurrences(Context c, long now) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        List<NightRingerWindow.Run> result = new ArrayList<>();
        for (var routine : Store.routines(c)) {
            if (!Store.enabled(c, routine.id)) continue;
            Plan plan = Store.plan(c, routine.id);
            for (int day = -1; day <= 0; day++) {
                LocalDate date = today.plusDays(day);
                if ((plan.days & (1 << (date.getDayOfWeek().getValue() - 1))) == 0) continue;
                var events = plan.events(date, zone);
                if (events.isEmpty()) continue;
                long start = events.get(0).start;
                long end = plan.end(start);
                if (end > now && Store.skipped(c, routine.id) != start) {
                    result.add(new NightRingerWindow.Run(routine.id, start, end));
                }
            }
        }
        return result;
    }

    private static String encode(List<NightRingerWindow.Run> runs) {
        JSONArray rows = new JSONArray();
        try {
            for (var run : runs) rows.put(new JSONObject().put("id", run.routine())
                    .put("start", run.start()).put("end", run.end()));
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return rows.toString();
    }

    static void finished(Context c, String routine, long start) {
        var prefs = Store.prefs(c);
        String value = prefs.getString(RUNS, null);
        if (value == null) return;
        try {
            JSONArray rows = new JSONArray(value);
            List<NightRingerWindow.Run> runs = new ArrayList<>();
            for (int n = 0; n < rows.length(); n++) {
                JSONObject row = rows.getJSONObject(n);
                runs.add(new NightRingerWindow.Run(row.getString("id"), row.getLong("start"), row.getLong("end")));
            }
            var updated = NightRingerWindow.finished(runs, routine, start, System.currentTimeMillis());
            if (updated.equals(runs)) return;
            long until = NightRingerWindow.restoreAt(updated);
            scheduleRestore(c, until);
            prefs.edit().putString(RUNS, encode(updated)).putLong(UNTIL, until).commit();
        } catch (JSONException | RuntimeException error) {
            Log.w("PanikAttak", "Cannot advance overnight ringer restoration", error);
        }
    }

    private static void scheduleRestore(Context c, long until) {
        c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, pending(c, RESTORE));
    }

    static void startPulse(Context c, long started, boolean stayedQuiet) {
        if (!needed(c) || !stayedQuiet || SystemClock.elapsedRealtime() - started < WINDOW) {
            status(c, "not_quiet");
            return;
        }
        var audio = c.getSystemService(AudioManager.class);
        var notifications = c.getSystemService(NotificationManager.class);
        int mode = mode(c);
        int filter = notifications.getCurrentInterruptionFilter();
        if (!quiet(mode) || CallRinger.audible(audio)) {
            status(c, "not_quiet");
            return;
        }
        if (filter != NotificationManager.INTERRUPTION_FILTER_PRIORITY
                || !notifications.isNotificationPolicyAccessGranted()) {
            // Priority DND is the only filter that can allow the user's chosen callers.
            status(c, "dnd");
            return;
        }
        var runs = occurrences(c, System.currentTimeMillis());
        if (runs.isEmpty()) {
            status(c, "no_schedule");
            return;
        }
        long until = NightRingerWindow.restoreAt(runs);
        var prefs = Store.prefs(c);
        if (prefs.contains(MODE)) return;
        if (!prefs.edit().putInt(MODE, mode).putInt(FILTER, filter).putInt(VOLUME, CallRinger.target(audio)).putLong(UNTIL, until).putString(RUNS, encode(runs)).commit()) return;
        try {
            scheduleRestore(c, until);
            var result = CallRinger.enable(c);
            boolean audible = CallRinger.audible(audio);
            if (audible) prefs.edit().putInt(VOLUME, audio.getStreamVolume(AudioManager.STREAM_RING))
                    .putInt(ACTIVE_MODE, audio.getRingerMode()).commit();
            if (result == CallRinger.Result.READY && audible) status(c, "active");
            else {
                restore(c);
                status(c, "dnd");
            }
        } catch (RuntimeException error) {
            restore(c);
            status(c, "unavailable");
            Log.w("PanikAttak", "Cannot start overnight ringer window", error);
        }
    }

    static void restore(Context c) {
        var prefs = Store.prefs(c);
        if (!prefs.contains(MODE)) return;
        var audio = c.getSystemService(AudioManager.class);
        var notifications = c.getSystemService(NotificationManager.class);
        try {
            int reported = audio.getRingerMode();
            int filter = prefs.getInt(FILTER, -1);
            if (reported == prefs.getInt(ACTIVE_MODE, reported) && CallRinger.audible(audio)
                    && audio.getStreamVolume(AudioManager.STREAM_RING) == prefs.getInt(VOLUME, -1)
                    && notifications.getCurrentInterruptionFilter() == filter) {
                int original = prefs.getInt(MODE, AudioManager.RINGER_MODE_SILENT);
                if (original == AudioManager.RINGER_MODE_VIBRATE) {
                    // setRingerMode(VIBRATE) may disable priority DND on Android.
                    audio.setStreamVolume(AudioManager.STREAM_RING, 0, AudioManager.FLAG_ALLOW_RINGER_MODES);
                } else {
                    audio.setRingerMode(AudioManager.RINGER_MODE_SILENT);
                    // On Android that already reports SILENT under DND, the mode setter can be a no-op.
                    if (CallRinger.audible(audio)) audio.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0);
                }
                status(c, !CallRinger.audible(audio) && notifications.getCurrentInterruptionFilter() == filter
                        ? "restored" : "unavailable");
            } else {
                status(c, "changed");
            }
        } catch (RuntimeException error) {
            status(c, "unavailable");
            Log.w("PanikAttak", "Cannot restore previous ringer mode", error);
        } finally {
            prefs.edit().remove(MODE).remove(VOLUME).remove(FILTER).remove(UNTIL).remove(RUNS).remove(ACTIVE_MODE).commit();
            c.getSystemService(AlarmManager.class).cancel(pending(c, RESTORE));
        }
    }

    static void status(Context c, String value) {
        Store.prefs(c).edit().putString(STATUS, value).apply();
    }

    static int summary(Context c) {
        switch (Store.prefs(c).getString(STATUS, "")) {
            case "active": return R.string.night_ringer_active;
            case "not_quiet": return R.string.night_ringer_not_quiet;
            case "no_schedule": return R.string.night_ringer_no_schedule;
            case "dnd": return R.string.night_ringer_dnd;
            case "restored": return R.string.night_ringer_restored;
            case "changed": return R.string.night_ringer_changed;
            case "unavailable": return R.string.night_ringer_unavailable;
            default: return 0;
        }
    }
}
