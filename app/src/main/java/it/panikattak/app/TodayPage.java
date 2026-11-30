package it.panikattak.app;

import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class TodayPage {
    static final class Upcoming {
        final Store.Routine routine;final Plan.Event event;
        Upcoming(Store.Routine routine,Plan.Event event){this.routine=routine;this.event=event;}
    }
    static List<Upcoming> upcoming(Context context,long now){
        return upcoming(context,now,ZoneId.systemDefault());
    }
    static List<Upcoming> upcoming(Context context,long now,ZoneId zone){
        List<Upcoming> result=new ArrayList<>();
        for(var routine:Store.routines(context))if(Store.enabled(context,routine.id)){
            Plan.Event event=Store.plan(context,routine.id).next(now,Store.skipped(context,routine.id),zone);
            if(event!=null)result.add(new Upcoming(routine,event));
        }
        result.sort(Comparator.comparingLong((Upcoming u)->u.event.at).thenComparing(u->u.routine.name));return result;
    }
    static String date(long at){
        ZoneId zone=ZoneId.systemDefault();
        return date(Instant.ofEpochMilli(at).atZone(zone).toLocalDate(),LocalDate.now(zone));
    }
    static String date(LocalDate day,LocalDate today){
        return day.equals(today)?"Oggi":day.equals(today.plusDays(1))?"Domani":day.format(DateTimeFormatter.ofPattern("EEE d MMM",Locale.ITALIAN));
    }
    static void add(MainActivity a,LinearLayout page){
        long now=System.currentTimeMillis();
        ZoneId zone=ZoneId.systemDefault();
        LocalDate today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        page.addView(Ui.bold(a,a.getString(R.string.page_today),28,Ui.TEXT));Ui.space(page,6);
        page.addView(Ui.text(a,today.format(DateTimeFormatter.ofPattern("EEEE d MMMM",Locale.ITALIAN)),14,Ui.MUTED));Ui.space(page,24);
        if(Store.prefs(a).getBoolean(AppBackup.CAMERA_PAUSED,false)){
            page.addView(Ui.text(a,a.getString(R.string.backup_camera_paused),15,Ui.ORANGE));
            page.addView(Ui.button(a,a.getString(R.string.see_routines),Ui.CARD,Ui.TEXT,()->{
                Store.prefs(a).edit().remove(AppBackup.CAMERA_PAUSED).apply();
                a.navigate(MainActivity.ROUTINES);
            }));
            Ui.space(page,16);
        }
        List<SequenceStatus.Run> runs=SequenceStatus.current(a,now);
        if(!runs.isEmpty()){
            long nextEnd=Long.MAX_VALUE;
            for(var run:runs)if(!run.ringing)nextEnd=Math.min(nextEnd,run.endAt);
            if(a.visible&&nextEnd!=Long.MAX_VALUE)a.countdownHandler.postDelayed(a.todayRefresh,nextEnd-now);
            page.addView(Ui.bold(a,a.getString(R.string.running_count,runs.size()),18,Ui.TEXT));Ui.space(page,12);
            for(var run:runs){
                LinearLayout card=Ui.card(a,Ui.CARD);card.addView(Ui.bold(a,Store.name(a,run.routine),18,Ui.LIME));Ui.space(card,8);
                card.addView(Ui.text(a,run.currentName+" · "+(run.ringing?a.getString(R.string.recall_pending):run.nextAt==0?a.getString(R.string.sequence_ends_at,Store.time(run.endAt)):a.getString(R.string.recall_at,Store.time(run.nextAt))),14,Ui.MUTED));Ui.space(card,14);
                card.addView(Ui.button(a,a.getString(run.ringing?R.string.open_puzzle:R.string.open_routine),0x12FFFFFF,Ui.TEXT,()->{if(run.ringing)a.startActivity(new Intent(a,AlarmActivity.class));else a.openRoutine(run.routine,run.currentPhase);}));page.addView(card);Ui.space(page,12);
            }
            Ui.space(page,12);
        }
        List<Upcoming> next=upcoming(a,now,zone);
        LocalDate nextDay=next.isEmpty()?null:Instant.ofEpochMilli(next.get(0).event.at).atZone(zone).toLocalDate();
        boolean freeWeekend=RoutineSchedule.freeWeekend(today,!runs.isEmpty(),nextDay);
        if(next.isEmpty()){
            LinearLayout card=freeWeekend?weekendCard(a):Ui.card(a,Ui.CARD);
            if(!freeWeekend){
                card.addView(Ui.bold(a,a.getString(R.string.no_active_routines),22,Ui.TEXT));Ui.space(card,10);
                card.addView(Ui.text(a,a.getString(R.string.choose_routine_hint),14,Ui.MUTED));
            }
            Ui.space(card,20);
            card.addView(Ui.button(a,a.getString(R.string.choose_routine),Ui.LIME,Ui.INK,()->a.navigate(MainActivity.ROUTINES)));page.addView(card);
        }else{
            Upcoming first=next.get(0);List<Upcoming> tied=new ArrayList<>();for(var item:next)if(item.event.at==first.event.at)tied.add(item);
            LinearLayout card=Ui.column(a);
            card.addView(Ui.text(a,a.getString(R.string.next_alarm)+" · "+date(first.event.at),15,Ui.MUTED));
            card.addView(Ui.clock(a,Store.time(first.event.at),64));
            card.addView(Ui.bold(a,first.routine.name,22,Ui.TEXT));
            if(tied.size()>1)card.addView(Ui.text(a,a.getString(R.string.more_routines,tied.size()-1),14,Ui.MUTED));
            a.countdown=Ui.text(a,"",16,Ui.MUTED);
            a.countdownAt=first.event.at;
            card.addView(a.countdown);
            Ui.space(card,16);
            addReadiness(a,card);
            card.addView(Ui.button(a,a.getString(tied.size()>1?R.string.choose_routine:R.string.open_routine),Ui.CARD,Ui.TEXT,()->{
                if(tied.size()==1)a.openRoutine(first.routine.id);
                else a.chooseRoutine(tied);
            }));page.addView(card);
            if(next.size()>tied.size()){
                Ui.space(page,26);page.addView(Ui.bold(a,a.getString(R.string.also_scheduled),18,Ui.TEXT));Ui.space(page,12);
                for(int i=tied.size();i<Math.min(next.size(),tied.size()+3);i++){
                    Upcoming item=next.get(i);TextView row=Ui.button(a,item.routine.name+"\n"+date(item.event.at)+" · "+Store.time(item.event.at),Ui.CARD,Ui.TEXT,()->a.openRoutine(item.routine.id));row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);page.addView(row);Ui.space(page,8);
                }
            }
            Ui.space(page,16);page.addView(Ui.button(a,a.getString(R.string.see_routines),Ui.CARD,Ui.TEXT,()->a.navigate(MainActivity.ROUTINES)));
        }
        if(next.isEmpty())addReadiness(a,page);
    }

    private static void addReadiness(MainActivity a,LinearLayout parent){
        String action;
        SettingsPage.Target target;
        if(!a.notifications()){action="Consenti le notifiche";target=SettingsPage.Target.NOTIFICATIONS;}
        else if(!Scheduler.allowed(a)){action="Consenti le sveglie esatte";target=SettingsPage.Target.EXACT;}
        else if(!a.fullscreen()){action="Consenti la sveglia a schermo intero";target=SettingsPage.Target.FULLSCREEN;}
        else if(a.getSystemService(android.media.AudioManager.class).getStreamVolume(android.media.AudioManager.STREAM_ALARM)==0){
            action="Volume sveglia a zero · Apri audio";target=SettingsPage.Target.SOUND;
        }else return;
        Ui.space(parent,8);
        parent.addView(Ui.button(a,action,Ui.CARD,Ui.ORANGE,()->SettingsPage.open(a,target)));
        Ui.space(parent,8);
    }

    private static LinearLayout weekendCard(MainActivity a){
        LinearLayout card=Ui.card(a,Ui.CARD);
        card.addView(Ui.bold(a,a.getString(R.string.good_weekend),22,Ui.TEXT));
        return card;
    }
}
