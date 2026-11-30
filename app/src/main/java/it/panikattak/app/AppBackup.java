package it.panikattak.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.Locale;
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
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    static final String CLOUD_HISTORY = "backup.includeHistory";
    static final String CAMERA_PAUSED = "backup.cameraPaused";
    static final String REARM = "it.panikattak.REARM_RESTORED_ALARMS";
    private static final String REARM_PENDING = "backup.rearmPending";
    private static final Set<String> KINDS = set("delivered","displayed","solved","dismissed","stop",
            "pause","finished","superseded","wrong","partial","interrupted");
    private static final Set<String> PURPOSES = set("recall","morning","pause");
    private static final Set<String> RUNTIME = new HashSet<>(java.util.Arrays.asList("activeRoutine", "activeAt", "activeStart", "activePhase",
            "activePhaseName", "activeTest", "activePuzzle", "ringing", "ringQueue", "next", "nextBatch",
            "testRoutine", SequenceStatus.KEY, WakeAdaptation.CACHE, HabitHistory.RESTORE_ID, REARM_PENDING));
    private static final Set<String> ROUTINE_RUNTIME = new HashSet<>(java.util.Arrays.asList("skip", "ignored", "ignoredDay", "ignoredStart", "cameraStart", "cameraEnd"));

    private static Set<String> set(String... values){return new HashSet<>(Arrays.asList(values));}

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

    static byte[] payload(Context c, JSONObject data, boolean history) throws IOException, JSONException {
        JSONArray events = new JSONArray();
        if (history) for (var event : HabitHistory.events(c)) events.put(HabitHistory.json(event));
        byte[] bytes = data.put("events", events).toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Backup is too large");
        return bytes;
    }

    static void write(Context c, Uri uri, JSONObject data, boolean history, char[] phrase) throws Exception {
        byte[] plain = payload(c, data, history);
        byte[] archive;
        try {
            archive = BackupCipher.encrypt(plain, phrase);
        } finally {
            Arrays.fill(plain, (byte)0);
        }
        try (OutputStream output = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (output == null) throw new IOException("Backup file is unavailable");
            output.write(archive);
        }
    }

    static byte[] readDocument(Context c, Uri uri) throws IOException {
        try (InputStream input = c.getContentResolver().openInputStream(uri)) {
            return readBytes(input);
        }
    }

    static byte[] readBytes(InputStream input) throws IOException {
        if (input == null) throw new IOException("Backup file is unavailable");
        var bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int count; (count = input.read(buffer)) != -1;) {
            if (bytes.size() + count > MAX_BYTES + BackupCipher.OVERHEAD) throw new IOException("Backup is too large");
            bytes.write(buffer, 0, count);
        }
        return bytes.toByteArray();
    }

    static Data read(byte[] bytes, char[] phrase, boolean legacyConfirmed) throws Exception {
        if (BackupCipher.encrypted(bytes)) {
            byte[] plain = BackupCipher.decrypt(bytes, phrase);
            try { return decodeBytes(plain); }
            finally { Arrays.fill(plain, (byte)0); }
        }
        if (!legacyConfirmed) throw new IOException("Legacy backup requires confirmation");
        return decodeBytes(bytes);
    }

    static Data decodeBytes(byte[] bytes) throws JSONException {
        if (bytes.length > MAX_BYTES) throw new JSONException("Backup is too large");
        String json=new String(bytes, StandardCharsets.UTF_8);
        boolean quoted=false,escaped=false;
        int depth=0;
        for(int i=0;i<json.length();i++){
            char token=json.charAt(i);
            if(quoted){
                if(escaped)escaped=false;
                else if(token=='\\')escaped=true;
                else if(token=='"')quoted=false;
            }else if(token=='"')quoted=true;
            else if(token=='{'||token=='['){
                if(++depth>20)throw new JSONException("Backup nesting is too deep");
            }else if(token=='}'||token==']'){
                if(--depth<0)throw new JSONException("Invalid backup nesting");
            }
        }
        if(quoted||depth!=0)throw new JSONException("Partial backup");
        return decode(new JSONObject(json));
    }

    static Data decode(JSONObject data) throws JSONException {
        if (!"Panik Attak".equals(data.getString("format")) || data.getInt("version") != VERSION) {
            throw new JSONException("Unsupported backup");
        }
        JSONArray source = data.getJSONArray("routines");
        if(source.length()==0||source.length()>256)throw new JSONException("Invalid number of routines");
        List<Routine> routines = new ArrayList<>();
        Set<String> names = new HashSet<>();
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
            JSONObject phases=row.getJSONObject("phases");
            if(phases.getJSONObject("states").length()>256)throw new JSONException("Too many states");
            Store.readPhases(plan, phases);
            for(String state:plan.customStates.keySet())if(state.length()>80)throw new JSONException("Invalid state ID");
            for(String interval:plan.intervalIds)if(interval.length()>80)throw new JSONException("Invalid interval ID");
            if (!plan.valid()) throw new JSONException("Invalid routine schedule");
            String name=Store.checkedName(row.getString("name"));
            if(!names.add(name.toLowerCase(Locale.ROOT)))throw new JSONException("Duplicate routine name");
            routines.add(new Routine(new Store.Routine(id, name),
                    plan, row.getBoolean("enabled"), row.getBoolean("vibration")));
        }
        String selected = data.getString("selected");
        int retention = data.getInt("retention");
        if (!ids.contains(selected) || retention != 30 && retention != 90 && retention != 365) {
            throw new JSONException("Invalid backup settings");
        }
        JSONArray rows = data.getJSONArray("events");
        if(rows.length()>50_000)throw new JSONException("Too many history events");
        List<HabitStats.Event> events = new ArrayList<>();
        for (int n = 0; n < rows.length(); n++) {
            HabitStats.Event event = HabitHistory.decode(rows.getJSONObject(n).toString());
            ZoneId.of(event.zone);
            ZoneOffset.ofTotalSeconds(event.offset);
            String session=event.routine+":"+event.start;
            String id=session+":"+event.scheduled+":"+event.purpose+":"+event.kind;
            // Archived history can refer to routines deleted before the export.
            if(!Store.DEFAULT.equals(event.routine)&&!UUID.fromString(event.routine).toString().equals(event.routine))
                throw new JSONException("Invalid historical routine");
            if (!session.equals(event.session)||!id.equals(event.id)||!KINDS.contains(event.kind)
                    ||!PURPOSES.contains(event.purpose)||event.phase<0||event.phase>Plan.PANIC
                    ||event.type<0||event.type>Puzzle.CAMERA||event.level<0||event.level>2
                    ||event.start<=0||event.wall<=0||event.elapsed<0||event.scheduled<event.start
                    ||event.count<1||event.name.length()>40||event.phaseName.length()>40||event.config.length()>4096) {
                throw new JSONException("Invalid history event");
            }
            events.add(event);
        }
        return new Data(routines, selected, data.getBoolean("status"), data.getBoolean("names"),
                data.getBoolean("adaptive"), data.optBoolean("nightRinger"), data.getBoolean("history"), retention, data.getLong("since"), events);
    }

    static boolean canArm(Context c, Routine routine){
        return routine.enabled && (!CameraGate.usesCamera(routine.plan)||CameraGate.available(c));
    }

    static boolean canRestore(Context c) {
        if (!HabitHistory.unlocked(c) || c.getSystemService(android.app.KeyguardManager.class).isDeviceLocked()
                || NightRinger.holdingPreviousMode(c) || !AlarmQueue.read(c).isEmpty()) return false;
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

    record Prepared(String id, Data data, boolean includeHistory, boolean system, long historyRevision) {}

    static Prepared prepare(Context c, Data data, boolean includeHistory, boolean system) throws IOException {
        synchronized (HabitHistory.class) {
            PrivateLabels.reconcile(c);
            String id = UUID.randomUUID().toString();
            try {
                for(var routine:data.routines)
                    PrivateLabels.write(c,id,routine.identity.id,routine.identity.name,routine.plan.customStates);
                HabitHistory.stageRestore(c,id,includeHistory?data.events:java.util.Collections.emptyList());
                return new Prepared(id,data,includeHistory,system,HabitHistory.adaptationRevision);
            }catch(IOException|RuntimeException failure){
                PrivateLabels.discard(c,id);
                throw failure;
            }
        }
    }

    static void discard(Context c,Prepared prepared){
        PrivateLabels.discard(c,prepared.id);
        HabitHistory.discardStaging(c);
    }

    /** The preferences commit publishes schedules, private label generation and staged events together. */
    static void apply(Context c, Prepared prepared) throws IOException {
        synchronized (HabitHistory.class) {
            if(!prepared.system && (!canRestore(c)||prepared.historyRevision!=HabitHistory.adaptationRevision))
                throw new IOException("Restore state changed");
            var prefs=Store.prefs(c);
            Map<String,?> previous=prefs.getAll();
            String oldGeneration=PrivateLabels.generation(c);
            armRecovery(c);
            try {
                if(!settings(c,prepared).commit())throw new IOException("Cannot commit restore");
                // Retain the recovery marker until the scheduler has seen the committed configuration.
                recoverSchedule(c);
            } catch(IOException|RuntimeException failure){
                restorePrevious(prefs,previous);
                if(!prepared.system)Scheduler.schedule(c);
                throw failure;
            }
            HabitHistory.adaptationRevision++;
            WakeAdaptation.invalidate(c);
            PrivateLabels.discard(c,oldGeneration);
        }
    }

    private static SharedPreferences.Editor settings(Context c, Prepared prepared) {
        Data data=prepared.data;
        var prefs=Store.prefs(c);
        var edit=clearRuntime(c,prefs.edit());
        for (String key:prefs.getAll().keySet()) {
            if (key.startsWith("routine.") || key.matches("(interval|duration|fixed|fixedMinutes)[0-9]+")
                    || set("hour","minute","days","puzzleType","escalating","phasePlan","enabled","vibration").contains(key))
                edit.remove(key);
        }
        List<Store.Routine> identities=new ArrayList<>();
        boolean pausedCamera=false;
        for(Routine row:data.routines){
            String id=row.identity.id;
            identities.add(row.identity);
            Store.writePlan(edit,id,row.plan);
            boolean armed=canArm(c,row);
            pausedCamera|=row.enabled&&!armed;
            edit.putBoolean(Store.key(id,"enabled"),armed);
            edit.putBoolean(Store.key(id,"vibration"),row.vibration);
        }
        edit.putString(HabitHistory.RESTORE_ID,prepared.id);
        if(pausedCamera&&prepared.system)edit.putBoolean(CAMERA_PAUSED,true);
        else edit.remove(CAMERA_PAUSED);
        if (prepared.system) edit.putBoolean(CLOUD_HISTORY,prepared.includeHistory);
        if (prepared.system || prepared.includeHistory) {
            edit.putBoolean(HabitHistory.INTRO,true).putBoolean(HabitHistory.ENABLED,data.history)
                    .putLong(HabitHistory.SINCE,data.since).putInt(HabitHistory.RETENTION,data.retention);
        }
        return edit.putString("routines",Store.encode(identities)).putString("selectedRoutine",data.selected)
                .putString(PrivateLabels.GENERATION,prepared.id).putBoolean(REARM_PENDING,true)
                .putBoolean(AppSettings.STATUS,data.status).putBoolean(AppSettings.LOCK_NAMES,data.names)
                .putBoolean(WakeAdaptation.ENABLED,data.adaptive).putBoolean(NightRinger.ENABLED,data.nightRinger)
                .remove(HabitHistory.ERROR).remove("history.lastGap");
    }

    private static void restorePrevious(SharedPreferences prefs, Map<String,?> values) throws IOException {
        var edit=prefs.edit().clear();
        for(var item:values.entrySet()){
            String key=item.getKey();
            Object value=item.getValue();
            if(value instanceof String v)edit.putString(key,v);
            else if(value instanceof Integer v)edit.putInt(key,v);
            else if(value instanceof Long v)edit.putLong(key,v);
            else if(value instanceof Boolean v)edit.putBoolean(key,v);
            else if(value instanceof Float v)edit.putFloat(key,v);
            else if(value instanceof Set<?> v){
                Set<String> strings=new HashSet<>();
                for(Object entry:v)strings.add((String)entry);
                edit.putStringSet(key,strings);
            }
        }
        if(!edit.commit())throw new IOException("Cannot restore previous settings");
    }

    private static void armRecovery(Context c) {
        Intent intent = new Intent(c,RestoreReceiver.class).setAction(REARM);
        PendingIntent pending=PendingIntent.getBroadcast(c,24,intent,PendingIntent.FLAG_IMMUTABLE);
        AlarmManager alarms=c.getSystemService(AlarmManager.class);
        // A process death between commit and scheduling still leaves a reconciliation trigger.
        long at=android.os.SystemClock.elapsedRealtime()+5_000L;
        if(Scheduler.allowed(c))alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,at,pending);
        else alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,at,pending);
    }

    static boolean recoverSchedule(Context c) {
        if(!Store.prefs(c).getBoolean(REARM_PENDING,false))return false;
        Scheduler.schedule(c);
        Store.prefs(c).edit().remove(REARM_PENDING).apply();
        return true;
    }
}
