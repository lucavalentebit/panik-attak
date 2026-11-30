package it.panikattak.app;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
public class AlarmActivity extends Activity {
    Puzzle puzzle;PuzzleView puzzleView;TextView waitingLabel, routineLabel, phaseLabel;long activeAt=-1;String solvedAnswer,routine;
    final BroadcastReceiver updates=new BroadcastReceiver(){public void onReceive(Context c,Intent i){refresh();}};
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        if(Build.VERSION.SDK_INT>=27){setShowWhenLocked(true);setTurnScreenOn(true);}
        if(Build.VERSION.SDK_INT>=33)registerReceiver(updates,new IntentFilter("it.panikattak.REFRESH"),Context.RECEIVER_NOT_EXPORTED);else registerReceiver(updates,new IntentFilter("it.panikattak.REFRESH"));
        refresh();
    }
    void refresh(){
        var s=Store.prefs(this);if(!s.getBoolean("ringing",false)){finish();return;}
        updateWaiting();updatePrivacy();long at=s.getLong("activeAt",0);Puzzle current=Store.activePuzzle(this);
        if(Store.activeRoutine(this).equals(routine)&&at==activeAt&&puzzle!=null&&puzzle.encode().equals(current.encode()))return;
        routine=Store.activeRoutine(this);activeAt=at;puzzle=current;solvedAnswer=null;render();
    }
    @Override public void onResume(){super.onResume();refresh();if(puzzleView!=null){puzzleView.resume();HabitHistory.current(this,"displayed");}}
    @Override protected void onPause(){if(puzzleView!=null)puzzleView.suspend();super.onPause();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);refresh();}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==PuzzleView.CAMERA_REQUEST&&result==RESULT_OK){refresh();if(!isFinishing()&&puzzleView!=null)puzzleView.cameraResult(data);}}
    @Override protected void onDestroy(){unregisterReceiver(updates);super.onDestroy();}
    @Override public void onBackPressed(){Toast.makeText(this,R.string.alarm_hint,Toast.LENGTH_SHORT).show();}
    void updateWaiting(){if(waitingLabel!=null){int waiting=AlarmQueue.read(this).size()-1;waitingLabel.setText(getString(R.string.routines_waiting,Math.max(0,waiting)));waitingLabel.setVisibility(waiting>0?View.VISIBLE:View.GONE);}}
    void updatePrivacy(){
        if(routineLabel==null)return;
        routineLabel.setText(Store.time(activeAt)+"  ·  "+PrivateLabels.viewName(this,routine));
        int phase=Store.prefs(this).getInt("activePhase",0);
        phaseLabel.setText(PrivateLabels.visible(this)?AlarmQueue.activePhaseName(this,phase):AlarmQueue.legacyName(phase));
    }
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);updatePrivacy();}
    void render(){
        LinearLayout page=Ui.shell(this,true);
        routineLabel=Ui.text(this,"",16,Ui.MUTED);
        phaseLabel=Ui.bold(this,"",18,Ui.TEXT);
        page.addView(routineLabel);
        page.addView(phaseLabel);
        updatePrivacy();
        waitingLabel=Ui.text(this,"",14,Ui.MUTED);
        page.addView(waitingLabel);
        updateWaiting();
        Ui.space(page,24);
        TextView dismiss=Ui.button(this,getString(R.string.dismiss_current),Ui.LIME,Ui.INK,()->{Scheduler.dismissCurrent(this,routine,activeAt,puzzle,solvedAnswer);refresh();});dismiss.setVisibility(View.GONE);
        puzzleView=new PuzzleView(this,puzzle,CameraGate.recallDeadline(this,routine,activeAt),answer->{solvedAnswer=answer;HabitHistory.current(this,"solved");dismiss.setVisibility(View.VISIBLE);});puzzleView.onWrong=()->HabitHistory.current(this,"wrong");page.addView(puzzleView);HabitHistory.current(this,"displayed");Ui.space(page,16);page.addView(dismiss);Ui.space(page,10);
        page.addView(Ui.button(this,getString(R.string.stop_morning),Ui.CARD,Ui.LILAC,()->startActivity(ChallengeActivity.intent(this,ChallengeActivity.MORNING))));
    }
}
