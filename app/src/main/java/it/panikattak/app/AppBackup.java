package it.panikattak.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class AppBackup {
    static final int CREATE = 85, OPEN = 86;
    private static final int VERSION = 1;
    private static final int MAX_BYTES = 64 * 1024 * 1024;
    private static final Set<String> RUNTIME = new HashSet<>(java.util.Arrays.asList("activeRoutine", "activeAt", "activeStart", "activePhase",
            "activePhaseName", "activeTest", "activePuzzle", "ringing", "ringQueue", "next", "nextBatch",
            "testRoutine", SequenceStatus.KEY, WakeAdaptation.CACHE));
    private static final Set<String> ROUTINE_RUNTIME = new HashSet<>(java.util.Arrays.asList("skip", "ignored", "ignoredDay", "ignoredStart", "cameraStart", "cameraEnd"));

    static SharedPreferences.Editor clearRuntime(Context c, SharedPreferences.Editor edit) {
        for (String key : Store.prefs(c).getAll().keySet()) {
            if (RUNTIME.contains(key) || ROUTINE_RUNTIME.contains(key.substring(key.lastIndexOf('.') + 1))
                    || key.startsWith("lastPuzzle") || key.startsWith("night.")) edit.remove(key);
        }
        return edit;
    }

    record Routine(Store.Routine identity, Plan plan, boolean enabled, boolean vibration) {}
    record Data(List<Routine> routines, String selected, boolean status, boolean names, boolean adaptive, boolean nightRinger,
                boolean history, int retention, long since, List<HabitStats.Event> events) {}

    static JSONObject configuration(Context c) throws JSONException {
        JSONArray routines = new JSONArray();
        for (var entry : Store.routines(c)) {
            Plan plan = Store.plan(c, entry.id);
            routines.put(new JSONObject().put("id", entry.id).put("name", entry.name)
                    .put("enabled", Store.enabled(c, entry.id)).put("vibration", Store.vibration(c, entry.id))
                    .put("hour", plan.hour).put("minute", plan.minute).put("days", plan.days)
                    .put("puzzle", plan.puzzleType).put("escalating", plan.escalating)
                    .put("phases", new JSONObject(Store.encodePhases(plan))));
        }
        return new JSONObject().put("format", "Panik Attak").put("version", VERSION).put("routines", routines)
                .put("selected", Store.selected(c)).put("status", AppSettings.showStatus(c))
                .put("names", AppSettings.showNames(c)).put("adaptive", WakeAdaptation.enabled(c))
                .put("nightRinger", NightRinger.enabled(c))
                .put("history", HabitHistory.enabled(c)).put("retention", HabitHistory.retention(c))
                .put("since", Store.prefs(c).getLong(HabitHistory.SINCE, System.currentTimeMillis()));
    }

    static void write(Context c, Uri uri, JSONObject data) throws IOException, JSONException {
        JSONArray events = new JSONArray();
        for (var event : HabitHistory.events(c)) events.put(HabitHistory.json(event));
        byte[] bytes = data.put("events", events).toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Backup is too large");
        try (var output = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (output == null) throw new IOException("Backup file is unavailable");
            output.write(bytes);
        }
    }

    static Data read(Context c, Uri uri) throws IOException, JSONException {
        var bytes = new ByteArrayOutputStream();
        try (var input = c.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("Backup file is unavailable");
            byte[] buffer = new byte[8192];
            for (int count; (count = input.read(buffer)) != -1;) {
                if (bytes.size() + count > MAX_BYTES) throw new IOException("Backup is too large");
                bytes.write(buffer, 0, count);
            }
        }
        return decode(new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)));
    }

    static Data decode(JSONObject data) throws JSONException {
        if (!"Panik Attak".equals(data.getString("format")) || data.getInt("version") != VERSION) {
            throw new JSONException("Unsupported backup");
        }
        JSONArray source = data.getJSONArray("routines");
        List<Routine> routines = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int n = 0; n < source.length(); n++) {
            JSONObject row = source.getJSONObject(n);
            String id = row.getString("id");
            if (!Store.DEFAULT.equals(id) && !UUID.fromString(id).toString().equals(id)) throw new JSONException("Invalid routine ID");
            if (!ids.add(id)) throw new JSONException("Duplicate routine ID");
            Plan plan = new Plan();
            plan.hour = row.getInt("hour");
            plan.minute = row.getInt("minute");
            plan.days = row.getInt("days");
            plan.puzzleType = row.getInt("puzzle");
            plan.escalating = row.getBoolean("escalating");
            Store.readPhases(plan, row.getJSONObject("phases"));
            if (!plan.valid()) throw new JSONException("Invalid routine schedule");
            routines.add(new Routine(new Store.Routine(id, Store.checkedName(row.getString("name"))),
                    plan, row.getBoolean("enabled"), row.getBoolean("vibration")));
        }
        String selected = data.getString("selected");
        int retention = data.getInt("retention");
        if (!ids.contains(selected) || retention != 30 && retention != 90 && retention != 365) {
            throw new JSONException("Invalid backup settings");
        }
        JSONArray rows = data.getJSONArray("events");
        List<HabitStats.Event> events = new ArrayList<>();
        for (int n = 0; n < rows.length(); n++) {
            HabitStats.Event event = HabitHistory.decode(rows.getJSONObject(n).toString());
            ZoneId.of(event.zone);
            ZoneOffset.ofTotalSeconds(event.offset);
            if (event.phase < 0 || event.phase > Plan.PANIC || event.start <= 0 || event.count < 1) {
                throw new JSONException("Invalid history event");
            }
            events.add(event);
        }
        return new Data(routines, selected, data.getBoolean("status"), data.getBoolean("names"),
                data.getBoolean("adaptive"), data.optBoolean("nightRinger"), data.getBoolean("history"), retention, data.getLong("since"), events);
    }

    static boolean canRestore(Context c) {
        if (!AlarmQueue.read(c).isEmpty()) return false;
        long now = System.currentTimeMillis();
        for (var run : SequenceStatus.read(c).values()) {
            if (Store.enabled(c, run.routine) && Store.skipped(c, run.routine) != run.start
                    && now < Store.plan(c, run.routine).end(run.start)) return false;
        }
        for (var routine : Store.routines(c)) {
            if (CameraGate.locked(c, routine.id)) return false;
        }
        return true;
    }

    static void restoreSettings(Context c, Data data) throws IOException {
        NightRinger.restore(c);
        var prefs = Store.prefs(c);
        var edit = clearRuntime(c, prefs.edit());
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("routine.") || key.matches("(interval|duration|fixed|fixedMinutes)[0-9]+")
                    || java.util.Arrays.asList("hour", "minute", "days", "puzzleType", "escalating", "phasePlan", "enabled", "vibration").contains(key)) edit.remove(key);
        }
        List<Store.Routine> identities = new ArrayList<>();
        for (Routine row : data.routines) {
            String id = row.identity.id;
            identities.add(row.identity);
            Store.writePlan(edit, id, row.plan);
            edit.putBoolean(Store.key(id, "enabled"), row.enabled);
            edit.putBoolean(Store.key(id, "vibration"), row.vibration);
        }
        if (!edit.putString("routines", Store.encode(identities)).putString("selectedRoutine", data.selected)
                .putBoolean(AppSettings.STATUS, data.status).putBoolean(AppSettings.LOCK_NAMES, data.names)
                .putBoolean(WakeAdaptation.ENABLED, data.adaptive).putBoolean(NightRinger.ENABLED, data.nightRinger)
                .putBoolean(HabitHistory.ENABLED, data.history)
                .putLong(HabitHistory.SINCE, data.since).putInt(HabitHistory.RETENTION, data.retention)
                .remove(HabitHistory.ERROR).remove("history.lastGap").commit()) throw new IOException("Cannot restore settings");
    }
}
