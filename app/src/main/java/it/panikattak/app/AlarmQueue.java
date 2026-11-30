package it.panikattak.app;

import android.content.*;
import org.json.*;
import java.util.*;

/** Persisted outstanding alarms. At most one current recall per routine and test mode. */
final class AlarmQueue {
    static final class Entry {
        final String routine,puzzle,phaseName;final long at,start,end;final int phase;final boolean test;
        Entry(String routine,long at,long start,int phase,boolean test,String puzzle){
            this(routine,at,start,0,phase,legacyName(phase),test,puzzle);
        }
        Entry(String routine,long at,long start,int phase,String phaseName,boolean test,String puzzle){
            this(routine,at,start,0,phase,phaseName,test,puzzle);
        }
        Entry(String routine,long at,long start,long end,int phase,String phaseName,boolean test,String puzzle){
            this.routine=routine;this.at=at;this.start=start;this.end=end;this.phase=phase;this.phaseName=phaseName;
            this.test=test;this.puzzle=puzzle;
        }
        JSONObject json() throws JSONException{return new JSONObject().put("routine",routine).put("at",at).put("start",start).put("end",end).put("phase",phase).put("test",test).put("puzzle",puzzle);}
    }
    static String legacyName(int phase){
        return Plan.NAMES[Math.max(0,Math.min(Plan.NAMES.length-1,phase))];
    }
    static String activePhaseName(Context c,int phase){
        var prefs=Store.prefs(c);
        return displayPhase(c,Store.activeRoutine(c),prefs.getLong("activeStart",0),
                prefs.getLong("activeAt",0),phase,prefs.getBoolean("activeTest",false));
    }
    static String displayPhase(Context c,String routine,long start,long at,int phase,boolean test){
        if(!HabitHistory.unlocked(c)||test||start<=0)return legacyName(phase);
        Plan plan=Store.plan(c,routine);
        return plan.phaseName(plan.phaseAt(start,at));
    }
    static void scrubLabels(Context c,android.content.SharedPreferences.Editor edit){
        JSONArray array=new JSONArray();
        try{for(var entry:read(c))array.put(entry.json());}catch(JSONException invalid){throw new IllegalStateException(invalid);}
        if(array.length()>0)edit.putString("ringQueue",array.toString());
        edit.remove("activePhaseName");
    }
    static List<Entry> read(Context c){
        var prefs=Store.prefs(c);ArrayList<Entry> entries=new ArrayList<>();
        if(!prefs.getBoolean("ringing",false))return entries;
        try{JSONArray array=new JSONArray(prefs.getString("ringQueue","[]"));for(int i=0;i<array.length();i++){JSONObject o=array.getJSONObject(i);entries.add(new Entry(o.getString("routine"),o.getLong("at"),o.getLong("start"),o.optLong("end"),o.getInt("phase"),displayPhase(c,o.getString("routine"),o.getLong("start"),o.getLong("at"),o.getInt("phase"),o.getBoolean("test")),o.getBoolean("test"),o.getString("puzzle")));}}catch(JSONException e){throw new IllegalStateException("Cannot read pending alarms",e);}
        if(entries.isEmpty())entries.add(new Entry(Store.activeRoutine(c),prefs.getLong("activeAt",0),prefs.getLong("activeStart",0),prefs.getInt("activePhase",0),activePhaseName(c,prefs.getInt("activePhase",0)),prefs.getBoolean("activeTest",false),Store.activePuzzle(c).encode()));
        return entries;
    }
    static boolean contains(Context c,String id){for(Entry e:read(c))if(e.routine.equals(id))return true;return false;}
    static void write(Context c,List<Entry> entries){
        JSONArray array=new JSONArray();try{for(Entry e:entries)array.put(e.json());}catch(JSONException e){throw new IllegalStateException(e);}
        var edit=Store.prefs(c).edit().putString("ringQueue",array.toString()).putBoolean("ringing",!entries.isEmpty());
        if(!entries.isEmpty()){Entry e=entries.get(0);edit.putString("activeRoutine",e.routine).putLong("activeAt",e.at).putLong("activeStart",e.start).putInt("activePhase",e.phase).putBoolean("activeTest",e.test).putString("activePuzzle",e.puzzle);}
        edit.commit();
    }
    static void offer(Context c,String id,long at,long start,int phase,boolean test){
        List<Entry> entries=read(c);int index=-1;
        for(int i=0;i<entries.size();i++){Entry e=entries.get(i);if(e.routine.equals(id)&&e.test==test){if(e.at==at&&e.start==start)return;index=i;break;}}
        var prefs=Store.prefs(c);String day=java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
        boolean same=!test&&prefs.getLong(Store.key(id,"ignoredStart"),-1)==start&&day.equals(prefs.getString(Store.key(id,"ignoredDay"),""));
        int ignored=same?prefs.getInt(Store.key(id,"ignored"),0):0;
        if(same&&index>=0)ignored++;
        if(!test)prefs.edit().putLong(Store.key(id,"ignoredStart"),start).putString(Store.key(id,"ignoredDay"),day).putInt(Store.key(id,"ignored"),ignored).apply();
        Plan plan=Store.plan(c,id);
        int intensity=test?Plan.PANIC:plan.phaseLevel(phase);
        String name=test?legacyName(Plan.PANIC):plan.phaseName(phase);
        int type=test?plan.puzzleType:plan.puzzleFor(phase);
        if(!test&&intensity==Plan.PANIC&&type==Puzzle.MATH&&WakeAdaptation.shouldUseCamera(c,id,at))type=Puzzle.CAMERA;
        Puzzle puzzle=Store.newPuzzle(c,type,Puzzle.level(!test&&plan.escalating,ignored));
        Entry previous=index<0?null:entries.get(index);
        long end=previous!=null&&previous.start==start&&previous.end>0?previous.end:plan.end(start);
        if(!test&&puzzle.type==Puzzle.CAMERA)CameraGate.remember(c,id,start,end);
        Entry entry=new Entry(id,at,start,end,intensity,name,test,puzzle.encode());if(index<0)entries.add(entry);else entries.set(index,entry);write(c,entries);
        if(previous!=null){HabitHistory.record(c,previous,"superseded","recall");if(previous.start!=start)HabitHistory.record(c,previous,"interrupted","recall");}
        HabitHistory.record(c,entry,"delivered","recall");
        if(!test){SequenceStatus.delivered(c,id,start,at,intensity,name);if(previous==null||previous.start!=start)WakeAdaptation.refresh(c); }
    }
    static void removeRoutine(Context c,String id){List<Entry> entries=read(c);entries.removeIf(e->e.routine.equals(id));write(c,entries);}
    static void clear(Context c){write(c,new ArrayList<>());}
}
