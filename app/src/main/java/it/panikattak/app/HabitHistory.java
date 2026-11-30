package it.panikattak.app;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import org.json.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/** Append-only SQLite journal. History failure never blocks an alarm action. */
final class HabitHistory {
    static final String ENABLED="history.enabled",SINCE="history.since",RETENTION="history.retention",ERROR="history.error";
    static final String DATABASE="habits.db",OUTBOX="habit-outbox.db";
    static final ExecutorService IO=Executors.newSingleThreadExecutor();
    // Instrumentation uses separate databases, never the user's history.
    static String testNamespace="";
    static long adaptationRevision;
    private static String liveStage;
    static final String INTRO="history.introSeen";
    static final String RESTORE_ID="history.restoreId";
    static boolean enabled(Context c){return Store.prefs(c).getBoolean(ENABLED,Store.prefs(c).contains(SINCE));}
    static int retention(Context c){return Store.prefs(c).getInt(RETENTION,Store.prefs(c).contains(SINCE)?365:90);}
    static boolean unlocked(Context c){return c.getSystemService(UserManager.class).isUserUnlocked();}
    static synchronized void preparePreferences(Context c){
        var prefs=Store.prefs(c);
        if(!prefs.contains(ENABLED)){
            boolean previousUser=prefs.contains(SINCE)||prefs.contains(INTRO);
            var edit=prefs.edit().putBoolean(ENABLED,previousUser).putInt(RETENTION,retention(c));
            if(previousUser)edit.putBoolean(INTRO,true);
            edit.commit();
        }else if(prefs.contains(SINCE)&&!prefs.contains(INTRO)){
            prefs.edit().putBoolean(INTRO,true).apply();
        }
        if(prefs.contains(WakeAdaptation.CACHE))WakeAdaptation.invalidate(c);
    }
    static void initialize(Context c){if(!Store.prefs(c).contains(SINCE))Store.prefs(c).edit().putLong(SINCE,System.currentTimeMillis()).commit();}
    static void failed(Context c,RuntimeException e){Log.e("PanikAttak","History unavailable; alarm state is unchanged");try{Store.prefs(c).edit().putBoolean(ERROR,true).putLong("history.lastGap",System.currentTimeMillis()).apply();}catch(RuntimeException ignored){}}
    static final class Database extends SQLiteOpenHelper {
        Database(Context c,boolean outbox){super(outbox?c.createDeviceProtectedStorageContext():c.getApplicationContext(),testNamespace+(outbox?OUTBOX:DATABASE),null,2);setWriteAheadLoggingEnabled(true);}
        @Override public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE events (id TEXT PRIMARY KEY, session TEXT NOT NULL, start INTEGER NOT NULL, wall INTEGER NOT NULL, data TEXT NOT NULL)");db.execSQL("CREATE INDEX session_start ON events(start)");createStaging(db);}
        @Override public void onUpgrade(SQLiteDatabase db,int from,int to){
            if(from==1&&to==2)createStaging(db);
            else throw new IllegalStateException("Unsupported history schema");
        }
        private void createStaging(SQLiteDatabase db){
            db.execSQL("CREATE TABLE pending_restore (archive TEXT NOT NULL, id TEXT NOT NULL, session TEXT NOT NULL, start INTEGER NOT NULL, wall INTEGER NOT NULL, data TEXT NOT NULL, PRIMARY KEY (archive,id))");
        }
    }
    static JSONObject json(HabitStats.Event e){try{return new JSONObject().put("id",e.id).put("session",e.session).put("routine",e.routine).put("name",e.name).put("kind",e.kind).put("purpose",e.purpose).put("zone",e.zone).put("boot",e.boot).put("config",e.config).put("start",e.start).put("scheduled",e.scheduled).put("wall",e.wall).put("elapsed",e.elapsed).put("first",e.first).put("last",e.last).put("phase",e.phase).put("phaseName",e.phaseName).put("type",e.type).put("level",e.level).put("expected",e.expected).put("ordinal",e.ordinal).put("offset",e.offset).put("count",e.count).put("covered",e.covered);}catch(JSONException impossible){throw new IllegalStateException(impossible);}}
    static HabitStats.Event decode(String value){try{JSONObject o=new JSONObject(value);HabitStats.Event e=new HabitStats.Event();e.id=o.getString("id");e.session=o.getString("session");e.routine=o.getString("routine");e.name=o.optString("name");e.kind=o.getString("kind");e.purpose=o.getString("purpose");e.zone=o.getString("zone");e.boot=o.getString("boot");e.config=o.optString("config");e.start=o.getLong("start");e.scheduled=o.getLong("scheduled");e.wall=o.getLong("wall");e.elapsed=o.getLong("elapsed");e.first=o.getLong("first");e.last=o.getLong("last");e.phase=o.getInt("phase");e.phaseName=o.optString("phaseName");e.type=o.getInt("type");e.level=o.getInt("level");e.expected=o.getInt("expected");e.ordinal=o.getInt("ordinal");e.offset=o.getInt("offset");e.count=o.getInt("count");e.covered=o.getBoolean("covered");return e;}catch(JSONException invalid){throw new IllegalStateException("Unreadable history event",invalid);}}
    static ContentValues values(HabitStats.Event e){ContentValues v=new ContentValues();v.put("id",e.id);v.put("session",e.session);v.put("start",e.start);v.put("wall",e.wall);v.put("data",json(e).toString());return v;}
    static void insert(SQLiteDatabase db,HabitStats.Event e,boolean accumulate){
        if(accumulate){try(Cursor previous=db.query("events",new String[]{"data"},"id=?",new String[]{e.id},null,null,null)){if(previous.moveToFirst())e.count+=decode(previous.getString(0)).count;}db.insertWithOnConflict("events",null,values(e),SQLiteDatabase.CONFLICT_REPLACE);}
        else db.insertWithOnConflict("events",null,values(e),SQLiteDatabase.CONFLICT_IGNORE);
    }
    static HabitStats.Event event(Context c,AlarmQueue.Entry entry,String kind,String purpose){
        initialize(c);HabitStats.Event e=new HabitStats.Event();ZoneId zone=ZoneId.systemDefault();e.routine=entry.routine;e.start=entry.start;e.scheduled=entry.at;e.session=entry.routine+":"+entry.start;e.kind=kind;e.purpose=purpose;e.id=e.session+":"+entry.at+":"+purpose+":"+kind;
        e.wall=System.currentTimeMillis();e.elapsed=SystemClock.elapsedRealtime();e.boot=Integer.toString(Settings.Global.getInt(c.getContentResolver(),Settings.Global.BOOT_COUNT,-1));if(e.boot.equals("-1"))e.boot="";
        e.zone=zone.getId();e.offset=Instant.ofEpochMilli(e.wall).atZone(zone).getOffset().getTotalSeconds();e.phase=entry.phase;
        Plan plan=Store.plan(c,entry.routine);Puzzle puzzle=Puzzle.decode(entry.puzzle);e.type=puzzle.type;e.level=purpose.equals("recall")?puzzle.level:2;
        List<Plan.Event> planned=plan.events(Instant.ofEpochMilli(entry.start).atZone(zone).toLocalDate(),zone);e.first=planned.isEmpty()?entry.start:planned.get(0).at;e.last=planned.isEmpty()?entry.at:planned.get(planned.size()-1).at;e.expected=planned.size();e.ordinal=-1;
        for(int n=0;n<planned.size();n++)if(planned.get(n).at==entry.at)e.ordinal=n;
        e.covered=e.ordinal>=0&&Store.prefs(c).getLong(SINCE,e.wall)<=e.first&&Store.prefs(c).getLong("history.lastGap",0)<e.first;
        if(unlocked(c)){e.name=Store.name(c,entry.routine);if(!entry.phaseName.equals(AlarmQueue.legacyName(entry.phase)))e.phaseName=entry.phaseName;e.config=plan.hour+":"+plan.minute+";days="+plan.days+";durations="+Arrays.toString(plan.durations)+";intervals="+Arrays.toString(plan.intervals)+";fixed="+Arrays.toString(plan.fixed)+";times="+Arrays.toString(plan.fixedMinutes)+";puzzle="+plan.puzzleType+";escalating="+plan.escalating;}
        else e.covered=false;
        return e;
    }
    static synchronized void append(Context c,HabitStats.Event e,boolean accumulate){
        if(!enabled(c))return;
        boolean privateStore=unlocked(c);
        try(Database helper=new Database(c,!privateStore)){
            if(!privateStore){e.name="";e.phaseName="";e.config="";e.covered=false;}
            SQLiteDatabase db=helper.getWritableDatabase();
            if(privateStore)finishRestore(c,db);
            insert(db,e,accumulate);
        }catch(RuntimeException failure){
            failed(c,failure);
        }
    }
    static void record(Context c,AlarmQueue.Entry e,String kind,String purpose){
        if(e==null||e.test||!enabled(c)||purpose.equals("preview")||purpose.equals("edit"))return;
        try{append(c,event(c,e,kind,purpose),kind.equals("wrong"));
            if(kind.equals("dismissed")||kind.equals("stop"))WakeAdaptation.refresh(c);
        }catch(RuntimeException failure){failed(c,failure);}
    }
    static void current(Context c,String kind){try{List<AlarmQueue.Entry> queue=AlarmQueue.read(c);if(!queue.isEmpty())record(c,queue.get(0),kind,"recall");}catch(RuntimeException failure){failed(c,failure);}}
    static AlarmQueue.Entry running(Context c,String id){
        for(AlarmQueue.Entry e:AlarmQueue.read(c))if(!e.test&&e.routine.equals(id))return e;
        SequenceStatus.Run run=SequenceStatus.read(c).get(id);if(run==null)return null;
        // Only the type/level is needed by history, never an answer or actual challenge contents.
        return fromRun(c,run);
    }
    static AlarmQueue.Entry fromRun(Context c,SequenceStatus.Run run){
        Plan plan=Store.plan(c,run.routine);
        int puzzle=plan.puzzleFor(plan.phaseAt(run.start,run.lastAt));
        return new AlarmQueue.Entry(run.routine,run.lastAt,run.start,run.phase,run.phaseName,false,Puzzle.create(puzzle,0,"").encode());
    }
    static void runEvent(Context c,SequenceStatus.Run run,String kind){try{record(c,fromRun(c,run),kind,"recall");}catch(RuntimeException failure){failed(c,failure);}}
    static void runningEvent(Context c,String id,String kind,String purpose){try{record(c,running(c,id),kind,purpose);}catch(RuntimeException failure){failed(c,failure);}}
    static void gate(Context c,String id,long start,String purpose,String kind,boolean test){
        if(test||purpose.equals("preview")||purpose.equals("edit"))return;
        try{AlarmQueue.Entry e=running(c,id);if(e!=null&&(!purpose.equals("morning")||e.start==start))record(c,e,kind,purpose);}catch(RuntimeException failure){failed(c,failure);}
    }
    static synchronized void drain(Context c){
        if(!unlocked(c))return;
        try(Database source=new Database(c,true);Database destination=new Database(c,false)){
            SQLiteDatabase from=source.getWritableDatabase(),to=destination.getWritableDatabase();
            finishRestore(c,to);
            if(liveStage==null)to.delete("pending_restore",null,null);
            try(Cursor rows=from.query("events",new String[]{"data"},null,null,null,null,"rowid")){
                to.beginTransaction();try{while(rows.moveToNext())insert(to,decode(rows.getString(0)),false);to.setTransactionSuccessful();}finally{to.endTransaction();}
            }
            from.delete("events",null,null);prune(from,retention(c));prune(to,retention(c));
        }catch(RuntimeException failure){failed(c,failure);}
    }
    static void maintenance(Context c){Context app=c.getApplicationContext();IO.execute(()->drain(app));WakeAdaptation.refresh(app);}
    static void prune(SQLiteDatabase db,int days){long cutoff=System.currentTimeMillis()-days*86400000L;db.delete("events","start<?",new String[]{Long.toString(cutoff)});}
    static List<HabitStats.Event> events(Context c){return events(c,0);}
    static synchronized List<HabitStats.Event> events(Context c,long since){
        drain(c);List<HabitStats.Event> events=new ArrayList<>();if(!unlocked(c))return events;
        try(Database helper=new Database(c,false);Cursor rows=helper.getReadableDatabase().query("events",new String[]{"data"},"start>=?",new String[]{Long.toString(since)},null,null,"rowid")){while(rows.moveToNext())events.add(decode(rows.getString(0)));}
        return events;
    }
    static synchronized void importEvents(Context c,List<HabitStats.Event> events){
        try(Database helper=new Database(c,false)){
            SQLiteDatabase db=helper.getWritableDatabase();
            db.beginTransaction();
            try{
                for(var event:events)insert(db,event,false);
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
        }
    }
    // The staged rows are invisible until the settings commit publishes their ID.
    static synchronized void stageRestore(Context c,String id,List<HabitStats.Event> events){
        try(Database helper=new Database(c,false)){
            SQLiteDatabase db=helper.getWritableDatabase();
            finishRestore(c,db);
            db.beginTransaction();
            try{
                db.delete("pending_restore",null,null);
                for(var event:events){
                    var row=values(event);
                    row.put("archive",id);
                    db.insertWithOnConflict("pending_restore",null,row,SQLiteDatabase.CONFLICT_IGNORE);
                }
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            liveStage=id;
        }
    }
    static synchronized void discardStaging(Context c){
        try(Database helper=new Database(c,false)){
            SQLiteDatabase db=helper.getWritableDatabase();
            finishRestore(c,db);
            db.delete("pending_restore",null,null);
            liveStage=null;
        }
    }
    private static void finishRestore(Context c,SQLiteDatabase db){
        var prefs=Store.prefs(c);
        String id=prefs.getString(RESTORE_ID,null);
        if(id==null)return;
        db.beginTransaction();
        try{
            db.execSQL("INSERT OR IGNORE INTO events(id,session,start,wall,data) SELECT id,session,start,wall,data FROM pending_restore WHERE archive=?",new Object[]{id});
            db.delete("pending_restore","archive=?",new String[]{id});
            prune(db,retention(c));
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        if(id.equals(liveStage))liveStage=null;
        prefs.edit().remove(RESTORE_ID).apply();
    }

    static synchronized void setEnabled(Context c,boolean value){
        if(value==enabled(c)&&Store.prefs(c).contains(ENABLED))return;
        if(!value)for(SequenceStatus.Run run:SequenceStatus.read(c).values())runningEvent(c,run.routine,"partial","recall");
        adaptationRevision++;
        WakeAdaptation.invalidate(c);
        Store.prefs(c).edit().putBoolean(ENABLED,value).putBoolean(INTRO,true).putInt(RETENTION,retention(c))
                .putLong(SINCE,System.currentTimeMillis()).commit();
        drain(c);
        WakeAdaptation.refresh(c);
    }
    static synchronized void retain(Context c,int days){if(days!=30&&days!=90&&days!=365)throw new IllegalArgumentException("Invalid retention");adaptationRevision++;WakeAdaptation.invalidate(c);Store.prefs(c).edit().putInt(RETENTION,days).commit();drain(c);WakeAdaptation.refresh(c);}
    static synchronized void erase(Context c){
        // Serializes with import and appends: pending pre-erasure events cannot reappear.
        try(Database outbox=new Database(c,true);Database history=new Database(c,false)){
            outbox.getWritableDatabase().delete("events",null,null);
            SQLiteDatabase db=history.getWritableDatabase();
            db.beginTransaction();
            try{
                db.delete("events",null,null);
                db.delete("pending_restore",null,null);
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            liveStage=null;
            WakeAdaptation.invalidate(c);
            adaptationRevision++;
            Store.prefs(c).edit().putLong(SINCE,System.currentTimeMillis()).putBoolean(ERROR,false).remove(RESTORE_ID).remove("history.lastGap").commit();
            new android.app.backup.BackupManager(c).dataChanged();
        }
    }
}
