package it.panikattak.app;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.TimeUnit;

public final class WakeReliabilitySmoke extends Instrumentation {
    private static final String NAME = "Backup emulator";
    private String eventId;
    private String mode;
    private int checks;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        mode = arguments.getString("mode", "portable");
        start();
    }

    @Override public void onStart() {
        Context c = getTargetContext();
        Bundle result = new Bundle();
        int code = Activity.RESULT_CANCELED;
        try {
            String hardware = android.os.Build.HARDWARE;
            check(hardware.equals("ranchu") || hardware.equals("goldfish"), "requires an Android emulator");
            switch (mode) {
                case "seed": seed(c); break;
                case "restore": verify(c); break;
                case "ringer": ringer(c); break;
                case "adaptive": adaptive(c); break;
                case "portable": portable(c,true); break;
                case "restore-stage": portable(c,false); break;
                case "migration": migration(c); break;
                default: throw new IllegalArgumentException(mode);
            }
            result.putString("stream", "PASS " + mode + " (" + checks + " checks)\n");
            code = Activity.RESULT_OK;
        } catch (Throwable failure) {
            failure.printStackTrace();
            result.putString("stream", "FAIL " + mode + " after " + checks + " checks: " + failure + "\n");
        }
        finish(code, result);
    }

    private void check(boolean result, String message) {
        checks++;
        if (!result) throw new AssertionError(message);
    }

    // Run these fixtures on a disposable emulator. The native backup uses the production database name.
    private void seed(Context c) {
        Plan plan = new Plan();
        plan.hour = 6;
        plan.minute = 45;
        plan.puzzleType = Puzzle.CAMERA;
        plan.statePuzzles.put("panic", Puzzle.CAMERA);
        Store.save(c, plan);
        Store.rename(c, Store.DEFAULT, NAME);
        Store.setEnabled(c, Store.DEFAULT, false);
        var prefs = Store.prefs(c);
        prefs.edit().putBoolean(HabitHistory.ENABLED, true).putBoolean(WakeAdaptation.ENABLED, true)
                .putLong("next", 42L).putLong("night.target", 42L).putLong("cameraEnd", 42L).commit();
        HabitStats.Event event = new HabitStats.Event();

        event.routine = Store.DEFAULT;
        event.name = NAME;
        event.kind = "delivered";
        event.start = event.wall = event.scheduled = System.currentTimeMillis() - 60_000L;
        event.session = Store.DEFAULT + ":" + event.start;
        event.id = event.session + ":" + event.scheduled + ":recall:delivered";
        eventId = event.id;
        event.zone = ZoneId.systemDefault().getId();
        event.phase = Plan.PANIC;
        HabitHistory.append(c, event, false);
        check(HabitHistory.events(c).stream().anyMatch(row -> row.id.equals(eventId)), "fixture written to SQLite");
    }

    private void verify(Context c) {
        var plan = Store.plan(c);
        check(Store.name(c, Store.DEFAULT).equals(NAME), "routine restored");
        check(plan.hour == 6 && plan.minute == 45 && plan.puzzleFor(3) == Puzzle.CAMERA, "schedule and puzzle restored");
        check(WakeAdaptation.enabled(c), "feature setting restored");
        var prefs = Store.prefs(c);
        check(!prefs.contains("next") && !prefs.contains("night.target") && !prefs.contains("cameraEnd"),
                "transient alarm state discarded");
        check(HabitHistory.events(c).stream().filter(row -> row.name.equals(NAME)&&row.kind.equals("delivered")).count() == 1,
                "one history event restored");
    }

    private void portable(Context c,boolean crypto) throws Exception {
        HabitHistory.testNamespace = "backup-test-"+java.util.UUID.randomUUID()+"-";
        var prefs = Store.prefs(c);
        try {
            prefs.edit().clear().commit();
            seed(c);
            File file = new File(c.getCacheDir(), HabitHistory.testNamespace+"archive.panik");
            Uri uri = Uri.fromFile(file);
            char[] phrase="Sole valle lampada alba".toCharArray();
            AppBackup.Data data;
            if(crypto){
                var config=AppBackup.configuration(c);
                AppBackup.write(c,uri,config,true,phrase);
                byte[] encrypted=AppBackup.readDocument(c,uri);
                check(BackupCipher.encrypted(encrypted),"encrypted format has a versioned envelope");
                check(!new String(encrypted,java.nio.charset.StandardCharsets.ISO_8859_1).contains(NAME),"routine label is not in cleartext");
                data=AppBackup.read(encrypted,phrase,false);
                check(data.events().size()==1,"archive authenticates and decodes");
                reject(()->AppBackup.read(encrypted,"Frase diversa da quella originale".toCharArray(),false),"wrong phrase");
                byte[] changed=encrypted.clone();
                changed[changed.length-1]^=1;
                reject(()->AppBackup.read(changed,phrase,false),"modified tag or ciphertext");
                reject(()->AppBackup.read(java.util.Arrays.copyOf(encrypted,encrypted.length-1),phrase,false),"truncated file");
            }else{
                data=AppBackup.read(AppBackup.payload(c,AppBackup.configuration(c),true),new char[0],true);
            }
            byte[] legacy=AppBackup.payload(c,AppBackup.configuration(c),false);
            reject(()->AppBackup.read(legacy,new char[0],false),"legacy requires confirmation");
            check(AppBackup.read(legacy,new char[0],true).events().isEmpty(),"settings-only copy contains no history");
            check(!Store.prefs(c).getString("routines","").contains(NAME),"device-protected preferences contain no routine name");
            HabitHistory.erase(c);
            Store.rename(c,Store.DEFAULT,"Before restore");
            var staged=AppBackup.prepare(c,data,true,false);
            check(HabitHistory.events(c).isEmpty()&&Store.name(c,Store.DEFAULT).equals("Before restore"),
                    "staging does not replace the old routine or reveal imported events");
            var prefsAfterStage=Store.prefs(c);
            prefsAfterStage.edit().putBoolean("ringing",true).commit();
            reject(()->AppBackup.apply(c,staged),"restore during an active recall");
            AlarmQueue.clear(c);
            HabitHistory.erase(c);
            reject(()->AppBackup.apply(c,staged),"erasing history invalidates pending restore");
            AppBackup.discard(c,staged);
            var prepared=AppBackup.prepare(c,data,true,false);
            AppBackup.apply(c,prepared);
            verify(c);
            AppBackup.apply(c,AppBackup.prepare(c,data,true,false));
            verify(c);
            file.delete();
        } finally {
            HabitHistory.erase(c);
            HabitHistory.testNamespace = "";
            prefs.edit().clear().commit();
        }
    }

    private void migration(Context c) throws Exception {
        var prefs=Store.prefs(c);
        prefs.edit().clear().commit();
        try{
            HabitHistory.preparePreferences(c);
            check(!HabitHistory.enabled(c)&&HabitHistory.retention(c)==90,"new installations ask before collecting history");
            prefs.edit().clear().putLong(HabitHistory.SINCE,42L).putInt(HabitHistory.RETENTION,30)
                    .putString("routines","[{\"id\":\"default\",\"name\":\"Mattina privata\"}]").commit();
            var plan=new Plan();
            plan.hour=8;
            plan.minute=37;
            plan.customStates.put("private-state","Nome fase privato");
            plan.setState(0,"private-state");
            prefs.edit().putInt("hour",plan.hour).putInt("minute",plan.minute)
                    .putString("phasePlan",Store.encodePhases(plan)).commit();
            HabitHistory.preparePreferences(c);
            PrivateLabels.migrate(c);
            check(HabitHistory.enabled(c)&&HabitHistory.retention(c)==30,"existing history choices survive migration");
            check(Store.name(c,Store.DEFAULT).equals("Mattina privata"),"routine label migrated");
            check(Store.plan(c).phaseName(0).equals("Nome fase privato"),"custom phase label migrated");
            check(Store.plan(c).hour==8&&Store.plan(c).minute==37,"routine schedule migrated");
            check(prefs.getAll().values().stream().noneMatch(v->v.toString().contains("Mattina privata")||v.toString().contains("Nome fase privato")),
                    "device-protected snapshot excludes names");
        }finally{
            String generation=PrivateLabels.generation(c);
            prefs.edit().clear().commit();
            PrivateLabels.discard(c,generation);
        }
    }

    private interface Operation { void run() throws Exception; }

    private void reject(Operation operation,String description) throws Exception {
        boolean rejected=false;
        try{operation.run();}catch(java.io.IOException | java.security.GeneralSecurityException expected){rejected=true;}
        check(rejected,description);
    }

    private void adaptive(Context c) throws Exception {
        HabitHistory.testNamespace = "adaptive-test-";
        var prefs = Store.prefs(c);
        try {
            prefs.edit().putBoolean(HabitHistory.ENABLED, true).putBoolean(WakeAdaptation.ENABLED, true).commit();
            Store.save(c, new Plan());
            long at = System.currentTimeMillis();
            var zone = ZoneId.systemDefault();
            var scheduled = Instant.ofEpochMilli(at).atZone(zone);
            for (int day = 1; day <= 4; day++) {
                long earlier = scheduled.minusDays(day).toInstant().toEpochMilli();
                for (String kind : new String[]{"delivered", "dismissed"}) {
                    var event = new HabitStats.Event();
                    event.id = earlier + ":" + kind;
                    event.session = Long.toString(earlier);
                    event.routine = Store.DEFAULT;
                    event.zone = zone.getId();
                    event.kind = kind;
                    event.start = event.scheduled = earlier;
                    event.phase = Plan.PANIC;
                    event.boot = "1";
                    long delay = kind.equals("dismissed") ? 100_000L : 0L;
                    event.wall = earlier + delay;
                    event.elapsed = 1_000L + delay;
                    HabitHistory.append(c, event, false);
                }
            }
            WakeAdaptation.refresh(c);
            HabitHistory.IO.submit(() -> {}).get(30, TimeUnit.SECONDS);
            check(WakeAdaptation.shouldUseCamera(c, Store.DEFAULT, at), "history selects camera in this time slot");
            runOnMainSync(() -> AlarmQueue.offer(c, Store.DEFAULT, at, at, Plan.PANIC, false));
            check(Store.activePuzzle(c).type == Puzzle.CAMERA, "live Panic Mode opens the camera challenge");
            check(Store.plan(c).puzzleFor(Plan.PANIC) == Puzzle.MATH, "saved routine keeps its preferred puzzle");
        } finally {
            runOnMainSync(() -> AlarmQueue.clear(c));
            HabitHistory.erase(c);
            HabitHistory.testNamespace = "";
            prefs.edit().clear().commit();
        }
    }

    private void setDnd(String mode) throws Exception {
        var descriptor = getUiAutomation().executeShellCommand("cmd notification set_dnd " + mode);
        try (var result = new ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
            byte[] buffer = new byte[256];
            while (result.read(buffer) != -1) { }
        }
    }

    private void ringer(Context c) throws Exception {
        var audio = c.getSystemService(AudioManager.class);
        var notifications = c.getSystemService(NotificationManager.class);
        check(notifications.isNotificationPolicyAccessGranted(), "DND access granted on emulator");
        int filter = notifications.getCurrentInterruptionFilter();
        check(filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY, "priority DND active");
        var policy = CallRinger.policy(notifications);
        check((policy.priorityCategories & NotificationManager.Policy.PRIORITY_CATEGORY_CALLS) != 0,
                "priority DND permits some callers");

        var prefs = Store.prefs(c);
        Plan plan = new Plan();
        LocalTime time = LocalTime.now().minusMinutes(1);
        plan.hour = time.getHour();
        plan.minute = time.getMinute();
        Store.save(c, plan);
        Store.setEnabled(c, Store.DEFAULT, true);
        prefs.edit().putBoolean(NightRinger.ENABLED, true).commit();
        try {
            for (int previous : new int[]{AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_SILENT}) {
                setDnd("off");
                audio.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
                audio.setRingerMode(previous);
                setDnd("priority");
                Thread.sleep(1_000);
                check(notifications.getCurrentInterruptionFilter() == filter, "fixture enabled priority DND");
                check(NightRinger.mode(c) == previous && !CallRinger.audible(audio),
                        "fixture placed ringer in mode " + previous + " (actual " + NightRinger.mode(c) + ")");
                var before = CallRinger.policy(notifications);
                long watchedSince = SystemClock.elapsedRealtime() - 20 * 60_000L;
                runOnMainSync(() -> NightRinger.startPulse(c, watchedSince, true));
                Thread.sleep(300);
                check(CallRinger.audible(audio),
                        "ringer audible in priority DND (status " + prefs.getString("night.status", "")
                                + ", mode " + audio.getRingerMode() + ", volume " + audio.getStreamVolume(AudioManager.STREAM_RING)
                                + ", filter " + notifications.getCurrentInterruptionFilter() + ")");
                check(filter == notifications.getCurrentInterruptionFilter() && before.equals(CallRinger.policy(notifications)),
                        "same DND filter and policy after starting the window");
                long beforeUnlock = System.currentTimeMillis();
                runOnMainSync(() -> NightRinger.finished(c, Store.DEFAULT, 0));
                long until = prefs.getLong("night.until", 0);
                check(until >= beforeUnlock + 600_000L && until <= System.currentTimeMillis() + 600_000L,
                        "scheduled restoration moved to ten minutes after early completion");
                runOnMainSync(() -> NightRinger.restore(c));
                Thread.sleep(1_000);
                check(!CallRinger.audible(audio) && NightRinger.mode(c) == previous,
                        "restored quiet mode " + previous + " (actual " + NightRinger.mode(c) + ")");
                check(filter == notifications.getCurrentInterruptionFilter() && before.equals(CallRinger.policy(notifications)),
                        "same DND filter and policy after restoration");
            }
        } finally {
            runOnMainSync(() -> NightRinger.restore(c));
            prefs.edit().clear().commit();
        }
    }
}
