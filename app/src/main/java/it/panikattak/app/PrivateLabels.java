package it.panikattak.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/** Names follow the credential-protected store. The scheduler uses opaque IDs. */
final class PrivateLabels {
    static final String GENERATION = "labels.generation";
    private static boolean reconciled;

    static String generation(Context c) {
        return Store.prefs(c).getString(GENERATION, null);
    }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("private-labels", Context.MODE_PRIVATE);
    }

    static String viewName(Context c, String id) {
        return visible(c) ? Store.name(c, id) : c.getString(R.string.alarm_public_title);
    }

    static boolean visible(Context c) {
        return HabitHistory.unlocked(c)
                && (AppSettings.showNames(c) || !c.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked());
    }

    static JSONObject read(Context c, String id) {
        String generation = generation(c);
        if (generation == null || !HabitHistory.unlocked(c)) return new JSONObject();
        try {
            return new JSONObject(prefs(c).getString(generation + "/" + id, "{}"));
        } catch (org.json.JSONException invalid) {
            return new JSONObject();
        }
    }

    static void write(Context c, String generation, String id, String name, Map<String,String> states)
            throws IOException {
        try {
            JSONObject data = new JSONObject().put("name", name).put("states", new JSONObject(states));
            if (!prefs(c).edit().putString(generation + "/" + id, data.toString()).commit())
                throw new IOException("Private labels not saved");
        } catch (org.json.JSONException invalid) {
            throw new IOException("Invalid private labels", invalid);
        }
    }

    static synchronized void migrate(Context c) {
        if (!HabitHistory.unlocked(c)) return;
        reconcile(c);
        if (generation(c) != null) return;
        String generation = UUID.randomUUID().toString();
        var routines = Store.routines(c);
        var edit = Store.prefs(c).edit().putString("routines", Store.encode(routines));
        try {
            for (var routine : routines) {
                Plan plan = Store.plan(c, routine.id);
                write(c, generation, routine.id, routine.name, plan.customStates);
                Store.writePlan(edit, routine.id, plan);
            }
            AlarmQueue.scrubLabels(c, edit);
            SequenceStatus.scrubLabels(c, edit);
            edit.putString(GENERATION, generation).commit();
        } catch (IOException | RuntimeException failure) {
            android.util.Log.w("PanikAttak", "Private label migration will retry");
        }
    }

    static synchronized void reconcile(Context c){
        if(reconciled||!HabitHistory.unlocked(c))return;
        String active=generation(c);
        var labels=prefs(c);
        var edit=labels.edit();
        for(String key:labels.getAll().keySet())if(active==null||!key.startsWith(active+"/"))edit.remove(key);
        edit.apply();
        reconciled=true;
    }

    static void discard(Context c, String generation) {
        if (generation == null || generation.equals(generation(c))) return;
        var labels = prefs(c);
        var edit = labels.edit();
        for (String key : labels.getAll().keySet()) {
            if (key.startsWith(generation + "/")) edit.remove(key);
        }
        edit.apply();
    }

    static void save(Context c, String id, String name, Map<String,String> states) {
        migrate(c);
        String generation = generation(c);
        if (generation == null) throw new IllegalStateException("Private labels are unavailable");
        try {
            write(c, generation, id, name, states);
        } catch (IOException failure) {
            throw new IllegalStateException("Private labels are unavailable", failure);
        }
    }
}
