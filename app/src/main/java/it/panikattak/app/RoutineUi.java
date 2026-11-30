package it.panikattak.app;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import androidx.appcompat.widget.SwitchCompat;
import java.util.*;

final class RoutineUi {
    static void add(MainActivity a,LinearLayout page){
        page.addView(Ui.bold(a,a.getString(R.string.routines_title),28,Ui.TEXT));Ui.space(page,8);
        Ui.space(page,16);
        for(Store.Routine routine:Store.routines(a)){
            LinearLayout card=Ui.column(a),row=Ui.row(a);
            LinearLayout words=Ui.column(a);words.addView(Ui.bold(a,routine.name,18,Ui.TEXT));Ui.space(words,7);
            Plan plan=Store.plan(a,routine.id);List<String> days=new ArrayList<>();String[] labels=a.getResources().getStringArray(R.array.routine_days);for(int d=0;d<7;d++)if((plan.days&(1<<d))!=0)days.add(labels[d]);
            words.addView(Ui.text(a,a.getString(R.string.routine_summary,MainActivity.formatMinutes(plan.hour*60+plan.minute),String.join(" · ",days)),11,Ui.MUTED));
            words.setPadding(0,Ui.dp(a,5),Ui.dp(a,8),Ui.dp(a,5));words.setMinimumHeight(Ui.dp(a,56));words.setOnClickListener(v->a.openRoutine(routine.id));words.setFocusable(true);words.setContentDescription("Apri routine "+routine.name);Ui.weighted(row,words);
            SwitchCompat toggle=new SwitchCompat(a);toggle.setMinHeight(Ui.dp(a,56));toggle.setChecked(Store.enabled(a,routine.id));toggle.setContentDescription(a.getString(R.string.routine_switch,routine.name));
            toggle.setOnClickListener(v->{toggle.setChecked(Store.enabled(a,routine.id));if(Store.enabled(a,routine.id))a.startActivity(ChallengeActivity.intent(a,ChallengeActivity.PAUSE,routine.id));else a.activate(routine.id);});row.addView(toggle);card.addView(row);Ui.space(card,8);
            LinearLayout bottom=Ui.row(a);Plan.Event next=Store.enabled(a,routine.id)?plan.next(System.currentTimeMillis(),Store.skipped(a,routine.id),java.time.ZoneId.systemDefault()):null;
            Ui.weighted(bottom,Ui.text(a,next==null?"In pausa":"Attiva · "+TodayPage.date(next.at)+" "+Store.time(next.at),12,next==null?Ui.MUTED:Ui.LIME));
            TextView menu=Ui.button(a,"⋮",0x12FFFFFF,Ui.TEXT,()->{Store.select(a,routine.id);manage(a);});menu.setContentDescription("Gestisci "+routine.name);menu.setMinHeight(Ui.dp(a,48));menu.setPadding(0,0,0,0);Ui.textSize(menu,22);bottom.addView(menu,new LinearLayout.LayoutParams(Ui.dp(a,48),Ui.dp(a,48)));card.addView(bottom);page.addView(card);View rule=new View(a);rule.setBackgroundColor(0xFF394437);page.addView(rule,new LinearLayout.LayoutParams(-1,Ui.dp(a,1)));Ui.space(page,12);
        }
        Ui.space(page,8);page.addView(Ui.button(a,a.getString(R.string.new_routine),Ui.LIME,Ui.INK,()->nameDialog(a,0)));
    }
    static void manage(MainActivity a){Ui.dialog(a).setTitle(Store.name(a,Store.selected(a))).setItems(new String[]{a.getString(R.string.rename_routine),a.getString(R.string.duplicate_routine),a.getString(R.string.delete_routine)},(d,n)->{if(n<2)nameDialog(a,n==0?1:2);else delete(a);}).setNegativeButton(R.string.cancel,null).show();}
    static void nameDialog(MainActivity a,int mode){
        String id=Store.selected(a);LinearLayout content=Ui.column(a);content.setPadding(Ui.dp(a,20),Ui.dp(a,8),Ui.dp(a,20),0);
        EditText input=new EditText(a);input.setSingleLine(true);input.setHint(R.string.routine_name_hint);input.setTextColor(Ui.TEXT);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        if(mode==1)input.setText(Store.name(a,id));if(mode==2)input.setText(a.getString(R.string.routine_copy,Store.name(a,id)));input.setSelectAllOnFocus(true);content.addView(input);
        TextView error=Ui.text(a,"",13,Ui.RED);content.addView(error);
        AlertDialog dialog=Ui.dialog(a).setTitle(mode==1?R.string.rename_routine:mode==2?R.string.duplicate_routine:R.string.new_routine).setView(content).setPositiveButton(R.string.save,null).setNegativeButton(R.string.cancel,null).create();
        dialog.setOnShowListener(v->{input.requestFocus();dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);Ui.styleDialog(dialog);dialog.getButton(-1).setOnClickListener(b->{
            String name=input.getText().toString().trim();if(name.isEmpty()||!Store.nameAvailable(a,name,mode==1?id:"")){error.setText(R.string.routine_name_error);return;}
            if(mode==1)Store.rename(a,id,name);else{Store.create(a,name,mode==2);Toast.makeText(a,R.string.routine_created,Toast.LENGTH_LONG).show();}dialog.dismiss();SequenceStatus.refresh(a);if(mode==1){TodayWidget.refresh(a);a.render();}else a.openRoutine(Store.selected(a));
        });});dialog.show();
    }
    static void delete(MainActivity a){
        String id=Store.selected(a);if(Store.routines(a).size()==1){Toast.makeText(a,R.string.last_routine,Toast.LENGTH_LONG).show();return;}
        Ui.dialog(a).setTitle(R.string.delete_routine).setMessage(a.getString(R.string.delete_routine_message,Store.name(a,id))).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.delete_routine,(d,w)->{
            if(Store.enabled(a,id)||AlarmQueue.contains(a,id)){a.pendingDelete=id;a.startActivityForResult(ChallengeActivity.intent(a,ChallengeActivity.PAUSE,id),82);}
            else{Store.delete(a,id);Scheduler.schedule(a);a.render();}
        }).show();
    }
}
