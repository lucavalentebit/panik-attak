package it.panikattak.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class MainActivity extends androidx.appcompat.app.AppCompatActivity {
    static final int TODAY=1,ROUTINES=2,HABITS=3,DETAIL=4,SETTINGS=5;
    static final String OPEN_TODAY="openToday";
    int destination=TODAY,settingsReturn=TODAY;
    String detailRoutine;
    int routinePhase, revealFromPhase=-1;
    static final int ADD_INTERVAL=8, MANAGE_STATES=9, EDIT_PHASE_BASE=100;
    int exportDays=0;String exportRoutine="";long exportDate;
    AppShell shell;
    private static final java.util.concurrent.atomic.AtomicBoolean restoringBackup=new java.util.concurrent.atomic.AtomicBoolean();
    private static final int CONFIG_CAMERA=89;
    private Runnable afterCameraPermission;
    androidx.activity.OnBackPressedCallback navigationBack;
    final BroadcastReceiver pageUpdates=new BroadcastReceiver(){@Override public void onReceive(Context context,Intent intent){if(visible&&destination==TODAY)render();}};
    boolean watchingUpdates;
    TextView countdown;long countdownAt;boolean visible;
    final Handler countdownHandler=new Handler(Looper.getMainLooper());
    final Runnable countdownTick=()->updateCountdown();
    final Runnable todayRefresh=()->render();
    static String remaining(long at,long now){long seconds=Math.max(0,(at-now+999)/1000);return String.format(Locale.ITALIAN,"%02d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60);}
    void updateCountdown(){
        countdownHandler.removeCallbacks(countdownTick);if(countdown==null)return;
        long now=System.currentTimeMillis();
        if(countdownAt>0&&now>=countdownAt){render();return;}
        countdown.setText(countdownAt>0?remaining(countdownAt,now):"--:--:--");
        countdown.setContentDescription(countdownAt>0?"Tempo alla prossima sveglia: "+countdown.getText():"Routine in pausa");
        if(visible&&countdownAt>0)countdownHandler.postDelayed(countdownTick,1000-now%1000);
    }
    @Override protected void onPause(){visible=false;countdownHandler.removeCallbacks(countdownTick);countdownHandler.removeCallbacks(todayRefresh);if(watchingUpdates){unregisterReceiver(pageUpdates);watchingUpdates=false;}super.onPause();}
    Plan plan; int pendingEdit=-1;String pendingRoutine,pendingDelete;
    @Override public void onCreate(Bundle b){super.onCreate(b);
        PrivateLabels.migrate(this);
        HabitHistory.preparePreferences(this);
        if(b!=null){destination=b.getInt("page",TODAY);settingsReturn=b.getInt("settingsReturn",TODAY);detailRoutine=b.getString("detailRoutine");routinePhase=Math.max(0,b.getInt("routinePhase"));exportDays=b.getInt("exportDays",0);exportRoutine=b.getString("exportRoutine","");exportDate=b.getLong("exportDate",LocalDate.now().toEpochDay());}
        shell=new AppShell(this,b==null?null:b.getBundle("pageScroll"));
        navigationBack=new androidx.activity.OnBackPressedCallback(destination!=TODAY){@Override public void handleOnBackPressed(){goBack();}};
        getOnBackPressedDispatcher().addCallback(this,navigationBack);handleNavigationIntent(getIntent());
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks(){
            @Override public void onFragmentStarted(androidx.fragment.app.FragmentManager manager,androidx.fragment.app.Fragment fragment){
                if(fragment instanceof com.google.android.material.timepicker.MaterialTimePicker){var dialog=((com.google.android.material.timepicker.MaterialTimePicker)fragment).getDialog();if(dialog!=null){Ui.dialogButton(dialog.findViewById(com.google.android.material.R.id.material_timepicker_ok_button),true);Ui.dialogButton(dialog.findViewById(com.google.android.material.R.id.material_timepicker_cancel_button),false);}}
            }
        },false);
        if(b!=null){pendingEdit=b.getInt("pendingEdit",-1);pendingRoutine=b.getString("pendingRoutine");pendingDelete=b.getString("pendingDelete");}}
    void handleNavigationIntent(Intent intent){if(intent.getBooleanExtra(OPEN_TODAY,false)){destination=TODAY;intent.removeExtra(OPEN_TODAY);}SequenceStatus.openFromNotification(this,intent);}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleNavigationIntent(intent);if(!Store.prefs(this).getBoolean("ringing",false))render();}
    @Override protected void onSaveInstanceState(Bundle out){shell.remember();out.putInt("page",destination);out.putInt("settingsReturn",settingsReturn);out.putString("detailRoutine",detailRoutine);out.putInt("routinePhase",routinePhase);out.putBundle("pageScroll",shell.positions);out.putInt("pendingEdit",pendingEdit);out.putString("pendingRoutine",pendingRoutine);out.putString("pendingDelete",pendingDelete);out.putInt("exportDays",exportDays);out.putString("exportRoutine",exportRoutine);out.putLong("exportDate",exportDate);super.onSaveInstanceState(out);}
    void navigate(int page){if(page<TODAY||page>HABITS||getSystemService(KeyguardManager.class).isDeviceLocked())return;destination=page;render();}
    void openRoutine(String id){openRoutine(id,Objects.equals(id,detailRoutine)?routinePhase:0);}
    void openRoutine(String id,int phase){
        if(!Store.exists(this,id))return;
        routinePhase=phase;detailRoutine=id;Store.select(this,id);destination=DETAIL;
        if(shell!=null)render();
    }
    void openSettings(){if(destination!=SETTINGS)settingsReturn=destination;destination=SETTINGS;render();}
    void goBack(){if(destination==SETTINGS){destination=settingsReturn;render();}else if(destination==DETAIL)navigate(ROUTINES);else if(destination!=TODAY)navigate(TODAY);}
    void chooseRoutine(List<TodayPage.Upcoming> routines){String[] names=new String[routines.size()];for(int i=0;i<names.length;i++)names[i]=routines.get(i).routine.name;Ui.dialog(this).setTitle(R.string.choose_routine).setItems(names,(d,n)->openRoutine(routines.get(n).routine.id)).setNegativeButton(R.string.cancel,null).show();}
    void requestEdit(int edit){
        if(Store.enabled(this)){pendingEdit=edit;pendingRoutine=Store.selected(this);startActivityForResult(ChallengeActivity.intent(this,ChallengeActivity.EDIT),81);}
        else openEditor(edit);
    }
    void openEditor(int edit){
        String routine = Store.selected(this);
        plan = Store.plan(this,routine);
        if(edit==0)showTimeEditor();
        else if(edit==1)showDaysEditor();
        else if(edit>=2&&edit<=5&&edit-2<plan.phaseCount())showPhaseEditor(edit-2);
        else if(edit==6)showPuzzleEditor();
        else if(edit==7){plan.escalating=!plan.escalating;save();}
        else if(edit==ADD_INTERVAL&&plan.phaseCount()<Plan.MAX_PHASES)showPhaseEditor(plan.phaseCount());
        else if(edit==MANAGE_STATES)StateEditor.manage(this,plan,candidate->{
            if(!Store.exists(this,routine)||!routine.equals(Store.selected(this)))return;
            plan=candidate;save();
        });
        else if(edit>=EDIT_PHASE_BASE&&edit-EDIT_PHASE_BASE<plan.phaseCount())showPhaseEditor(edit-EDIT_PHASE_BASE);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if((request==AppBackup.CREATE||request==AppBackup.OPEN)&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            if(request==AppBackup.CREATE)exportBackup(data.getData());else readBackup(data.getData());
        }
        if(request==84&&unlockedScreen()&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri uri=data.getData();int days=exportDays;String id=exportRoutine;long day=exportDate;
            HabitHistory.IO.execute(()->{try{List<HabitStats.Session> sessions=HabitStats.sessions(HabitHistory.events(this));if(days>0)sessions=HabitStats.filter(sessions,LocalDate.ofEpochDay(day),days,id);
                try(java.io.OutputStream output=getContentResolver().openOutputStream(uri,"wt")){if(output==null)throw new java.io.IOException("No output stream");output.write(HabitStats.csv(sessions).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
                runOnUiThread(()->Toast.makeText(this,"Storico esportato",Toast.LENGTH_SHORT).show());
            }catch(Exception error){runOnUiThread(()->Toast.makeText(this,"Esportazione non riuscita. Riprova.",Toast.LENGTH_LONG).show());}});
        }
        if(request==81){int edit=pendingEdit;String id=pendingRoutine;pendingEdit=-1;pendingRoutine=null;
            if(result==RESULT_OK&&id!=null&&Store.exists(this,id)&&!Store.prefs(this).getBoolean("ringing",false)){openRoutine(id);openEditor(edit);}}
        if(request==82){String id=pendingDelete;pendingDelete=null;if(result==RESULT_OK&&id!=null){Store.delete(this,id);Scheduler.schedule(this);render();}}
    }
    private boolean unlockedScreen(){
        return !getSystemService(KeyguardManager.class).isDeviceLocked();
    }

    void chooseBackup(boolean create){
        if(!unlockedScreen())return;
        if(!create&&!AppBackup.canRestore(this)){backupMessage(R.string.backup_busy);return;}
        Intent intent=new Intent(create?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(create?"application/octet-stream":"*/*");
        if(create)intent.putExtra(Intent.EXTRA_TITLE,"Panik-Attak-"+LocalDate.now()+".panik");
        try{startActivityForResult(intent,create?AppBackup.CREATE:AppBackup.OPEN);}
        catch(ActivityNotFoundException|SecurityException missing){backupMessage(R.string.backup_file_error);}
    }

    private EditText phraseField(String hint){
        var field=new EditText(this);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(BackupCipher.MAX_PHRASE)});
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }

    private char[] characters(EditText field){
        var value=field.getText();
        char[] result=new char[value.length()];
        value.getChars(0,value.length(),result,0);
        return result;
    }

    private static boolean hasPhraseContent(char[] phrase){
        for(char letter:phrase)if(!Character.isWhitespace(letter))return true;
        return false;
    }

    private boolean canShowBackup(){
        return !isFinishing()&&!isDestroyed()&&unlockedScreen();
    }

    private void exportBackup(Uri uri){
        if(!canShowBackup())return;
        LinearLayout fields=backupFields();
        EditText phrase=phraseField("Frase segreta"), repeat=phraseField("Ripeti la frase");
        CheckBox history=new CheckBox(this);
        history.setText("Includi lo storico dei risvegli");
        fields.addView(Ui.text(this,"Usa almeno 16 caratteri. Ti servirà la stessa frase per recuperare la copia.",15,Ui.TEXT));
        fields.addView(phrase);fields.addView(repeat);fields.addView(history);
        AlertDialog dialog=Ui.dialog(this).setTitle("Proteggi il backup").setView(fields)
                .setNegativeButton(R.string.cancel,null).setPositiveButton("Salva copia cifrata",null).create();
        dialog.show();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->{phrase.getText().clear();repeat.getText().clear();});
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!unlockedScreen()){dialog.dismiss();return;}
            char[] secret=characters(phrase), confirmation=characters(repeat);
            boolean valid=secret.length>=16&&Arrays.equals(secret,confirmation)&&hasPhraseContent(secret);
            Arrays.fill(confirmation,'\0');
            if(!valid){Arrays.fill(secret,'\0');repeat.setError("Usa due frasi uguali di almeno 16 caratteri");return;}
            boolean include=history.isChecked();
            try{
                var config=AppBackup.configuration(this);
                dialog.dismiss();
                backupWorker.execute(()->{
                    try{AppBackup.write(this,uri,config,include,secret);backupMessage(R.string.backup_saved);}
                    catch(Exception error){backupMessage(R.string.backup_file_error);}
                    finally{Arrays.fill(secret,'\0');}
                });
            }catch(org.json.JSONException error){Arrays.fill(secret,'\0');backupMessage(R.string.backup_file_error);}
        });
    }

    private LinearLayout backupFields(){
        LinearLayout fields=Ui.column(this);
        fields.setPadding(Ui.dp(this,24),Ui.dp(this,12),Ui.dp(this,24),0);
        return fields;
    }

    private static final java.util.concurrent.ExecutorService backupWorker=java.util.concurrent.Executors.newSingleThreadExecutor();

    private void readBackup(Uri uri){
        if(!canShowBackup())return;
        backupWorker.execute(()->{
            try{
                byte[] bytes=AppBackup.readDocument(this,uri);
                runOnUiThread(()->{
                    if(!canShowBackup()){Arrays.fill(bytes,(byte)0);return;}
                    if(BackupCipher.encrypted(bytes))askBackupPhrase(bytes);
                    else{
                        AlertDialog dialog=Ui.dialog(this).setTitle("Copia in chiaro")
                                .setMessage("Questo file usa il vecchio formato. Aprilo solo se ne conosci la provenienza.")
                                .setNegativeButton(R.string.cancel,null)
                                .setPositiveButton("Apri copia precedente",(d,w)->decodeBackup(bytes,new char[0],true)).create();
                        dialog.setOnCancelListener(d->Arrays.fill(bytes,(byte)0));
                        dialog.show();
                    }
                });
            }catch(Exception failure){backupMessage(R.string.backup_invalid);}
        });
    }

    private void askBackupPhrase(byte[] bytes){
        EditText phrase=phraseField("Frase segreta del backup");
        LinearLayout fields=backupFields();
        fields.addView(phrase);
        var dialog=Ui.dialog(this).setTitle("Apri backup cifrato").setView(fields)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton("Apri",(d,w)->decodeBackup(bytes,characters(phrase),false)).create();
        dialog.setOnDismissListener(d->phrase.getText().clear());
        dialog.show();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    private void decodeBackup(byte[] bytes,char[] phrase,boolean legacy){
        if(!unlockedScreen()){Arrays.fill(phrase,'\0');Arrays.fill(bytes,(byte)0);return;}
        backupWorker.execute(()->{
            try{
                var archive=AppBackup.read(bytes,phrase,legacy);
                runOnUiThread(()->{if(canShowBackup())confirmRestore(archive);});
            }catch(Exception failure){
                backupMessage(legacy?R.string.backup_invalid:R.string.backup_auth_failed);
            }finally{
                Arrays.fill(bytes,(byte)0);Arrays.fill(phrase,'\0');
            }
        });
    }

    private void confirmRestore(AppBackup.Data archive){
        LinearLayout fields=backupFields();
        StringBuilder summary=new StringBuilder(getString(R.string.backup_confirm,archive.routines().size()));
        int enabled=0,cameraPaused=0;
        for(var routine:archive.routines()){
            if(!AppBackup.canArm(this,routine)){
                if(routine.enabled())cameraPaused++;
                continue;
            }
            if(enabled<6)summary.append("\n").append(routine.identity().name).append(" · ")
                    .append(formatMinutes(routine.plan().hour*60+routine.plan().minute));
            enabled++;
        }
        if(enabled==0)summary.append("\nNessuna sveglia sarà attivata.");
        if(enabled>6)summary.append("\nAltre sveglie attive: ").append(enabled-6);
        if(cameraPaused>0)summary.append("\nRoutine fotografiche in pausa: ").append(cameraPaused)
                .append(". Controlla il permesso fotocamera prima di riattivarle.");
        fields.addView(Ui.text(this,summary.toString(),15,Ui.TEXT));
        CheckBox include=new CheckBox(this);
        include.setText(getString(R.string.backup_include_history,archive.events().size()));
        if(!archive.events().isEmpty())fields.addView(include);
        Ui.dialog(this).setTitle(R.string.backup_restore).setView(fields)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.backup_restore,(dialog,which)->restoreBackup(archive,include.isChecked())).show();
    }

    private void restoreBackup(AppBackup.Data archive,boolean history){
        if(!AppBackup.canRestore(this)||!restoringBackup.compareAndSet(false,true)){
            backupMessage(R.string.backup_busy);
            return;
        }
        Context app=getApplicationContext();
        HabitHistory.IO.execute(()->{
            try{
                var prepared=AppBackup.prepare(app,archive,history,false);
                runOnUiThread(()->{
                    try{
                        if(!canShowBackup())throw new java.io.IOException("Restore activity unavailable");
                        AppBackup.apply(app,prepared);
                        HabitHistory.maintenance(app);
                        if(destination==DETAIL)destination=ROUTINES;
                        render();
                        backupMessage(R.string.backup_restored);
                        restoringBackup.set(false);
                    }catch(Exception failure){
                        HabitHistory.IO.execute(()->{
                            try{AppBackup.discard(app,prepared);}
                            finally{restoringBackup.set(false);}
                        });
                        backupMessage(R.string.backup_file_error);
                    }
                });
            }catch(Exception failure){
                restoringBackup.set(false);
                backupMessage(R.string.backup_file_error);
            }
        });
    }

    private void backupMessage(int message){
        runOnUiThread(()->Toast.makeText(this,message,Toast.LENGTH_LONG).show());
    }

    void exportHabits(boolean filtered){
        if(!unlockedScreen())return;
        Ui.dialog(this).setTitle("Esporta CSV")
                .setMessage("Chi ha il file può leggere lo storico. Il servizio della cartella scelta potrebbe sincronizzarlo.")
                .setNegativeButton(R.string.cancel,null).setPositiveButton("Scegli cartella",(d,w)->chooseCsv(filtered)).show();
    }

    private void chooseCsv(boolean filtered){
        exportDays=filtered?HabitsPage.days(this):0;exportRoutine=filtered?HabitsPage.routine(this):"";exportDate=LocalDate.now().toEpochDay();
        try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv").putExtra(Intent.EXTRA_TITLE,"Panik-Attak-abitudini-"+LocalDate.now()+".csv"),84);}catch(ActivityNotFoundException missing){Toast.makeText(this,"Nessuna app disponibile per salvare il file.",Toast.LENGTH_LONG).show();}
    }
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override public void onResume(){super.onResume();visible=true;
        AppBackup.recoverSchedule(this);
        HabitHistory.maintenance(this);
        if(!watchingUpdates){
            IntentFilter filter=new IntentFilter("it.panikattak.REFRESH");
            filter.addAction(Intent.ACTION_DATE_CHANGED);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(pageUpdates,filter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(pageUpdates,filter);
            watchingUpdates=true;
        }
        if(Store.prefs(this).getBoolean("ringing",false)){startActivity(new Intent(this,AlarmActivity.class));return;}Scheduler.schedule(this);render();}
    void activate(){activate(Store.selected(this));}
    void activate(String routine){
        if(!Store.exists(this,routine))return;
        if(CameraGate.usesCamera(Store.plan(this,routine))&&!readyCamera(()->activate(routine)))return;
        if(!ready())return;
        if(NightRinger.enabled(this)){
            enableRoutine(routine);
            Toast.makeText(this,R.string.night_ringer_scheduled,Toast.LENGTH_LONG).show();
            return;
        }
        CallRinger.Result result=CallRinger.enable(this);
        if(result==CallRinger.Result.NEED_ACCESS){
            Ui.dialog(this).setTitle("Consenti la gestione della suoneria")
                .setMessage("Android richiede l'accesso a Non disturbare per uscire dal muto. Panik Attak riattiva la suoneria senza cambiare il filtro delle chiamate o i tuoi preferiti. Consenti l'accesso, poi torna e premi Attiva.")
                .setPositiveButton("Apri autorizzazioni",(d,w)->startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)))
                .setNegativeButton("Annulla",null).show();return;
        }
        if(result!=CallRinger.Result.READY){
            Ui.dialog(this).setTitle("Controlla le chiamate in arrivo")
                .setMessage(result==CallRinger.Result.DND_BLOCKS_CALLS?"Non disturbare sta bloccando tutte le chiamate. Consenti quelle dei preferiti nelle impostazioni, poi attiva la sequenza.":"Non riesco a confermare la suoneria attiva con Non disturbare invariato. Controlla le impostazioni audio, poi riprova.")
                .setPositiveButton("Apri impostazioni",(d,w)->startActivity(new Intent(result==CallRinger.Result.DND_BLOCKS_CALLS?Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS:Settings.ACTION_SOUND_SETTINGS)))
                .setNegativeButton("Chiudi",null).show();return;
        }
        enableRoutine(routine);
        Toast.makeText(this,"Sequenza attiva · suoneria accesa · Non disturbare invariato",Toast.LENGTH_LONG).show();
    }
    private void enableRoutine(String routine){
        Store.prefs(this).edit().putBoolean(Store.key(routine,"enabled"),true).remove(Store.key(routine,"skip")).apply();
        Scheduler.schedule(this);render();
    }
    void render(){
        if(shell==null)return;
        countdownHandler.removeCallbacks(todayRefresh);
        countdownHandler.removeCallbacks(countdownTick);countdown=null;countdownAt=0;
        if(destination<TODAY||destination>SETTINGS)destination=TODAY;
        if(destination==DETAIL&&!Store.exists(this,detailRoutine))destination=ROUTINES;
        if(destination==DETAIL)Store.select(this,detailRoutine);
        plan=Store.plan(this);int tab=destination==SETTINGS?settingsReturn:destination;if(tab==DETAIL||tab==SETTINGS)tab=ROUTINES;
        String title=destination==DETAIL?Store.name(this,detailRoutine):destination==SETTINGS?getString(R.string.page_settings):"Panik Attak";
        LinearLayout page=shell.show(destination==DETAIL?"routine:"+detailRoutine:"page:"+destination,title,destination==DETAIL||destination==SETTINGS,tab);
        navigationBack.setEnabled(destination!=TODAY);
        switch(destination){
            case TODAY:TodayPage.add(this,page);break;
            case ROUTINES:RoutineUi.add(this,page);break;
            case HABITS:HabitsPage.add(this,page);break;
            case SETTINGS:SettingsPage.add(this,page);break;
            case DETAIL:renderRoutineDetail(page);break;
        }
        updateCountdown();
    }
    void renderRoutineDetail(LinearLayout page){
        page.addView(Ui.button(this,getString(R.string.manage_routine),Ui.CARD,Ui.TEXT,()->RoutineUi.manage(this)));Ui.space(page,20);
        LinearLayout heading=Ui.row(this);Ui.weighted(heading,Ui.bold(this,"Il tuo prossimo risveglio",14,Ui.MUTED));TextView status=Ui.bold(this,Store.enabled(this)?"●  ATTIVA":"○  IN PAUSA",10,Store.enabled(this)?Ui.LIME:Ui.MUTED);heading.addView(status);page.addView(heading);Ui.space(page,12);
        LinearLayout hero=Ui.card(this,Ui.CARD);
        String selected=Store.selected(this);
        Plan.Event upcoming=Store.enabled(this)?plan.next(System.currentTimeMillis(),Store.skipped(this,selected),ZoneId.systemDefault()):null;long next=upcoming==null?0:upcoming.at;
        String dateLabel="LA TUA PRIMA SVEGLIA";
        if(Store.enabled(this)&&next>0){LocalDate date=Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()).toLocalDate();dateLabel=(date.equals(LocalDate.now())?"OGGI":date.equals(LocalDate.now().plusDays(1))?"DOMANI":date.format(DateTimeFormatter.ofPattern("EEEE d MMM",Locale.ITALIAN))).toUpperCase(Locale.ITALIAN);}
        hero.addView(Ui.bold(this,Store.name(this,selected),18,Ui.TEXT));Ui.space(hero,10);
        TextView label=Ui.bold(this,dateLabel,13,Ui.MUTED);label.setLetterSpacing(.12f);LinearLayout timing=Ui.row(this);Ui.weighted(timing,label);
        countdown=Ui.bold(this,"",14,Ui.TEXT);countdown.setGravity(Gravity.END);countdown.setPadding(Ui.dp(this,8),0,0,0);countdownAt=next;timing.addView(countdown);hero.addView(timing);updateCountdown();Ui.space(hero,10);
        LinearLayout clock=Ui.column(this);TextView time=Ui.clock(this,Store.enabled(this)&&next>0?Store.time(next):String.format(Locale.ITALIAN,"%02d:%02d",plan.hour,plan.minute),60);clock.addView(time);TextView change=Ui.button(this,"Modifica orario",Ui.BG,Ui.TEXT,this::editTime);clock.addView(change);hero.addView(clock);Ui.space(hero,12);
        hero.addView(Ui.text(this,dayLabel()+"  ·  "+plan.count()+" richiami",13,Ui.MUTED));Ui.space(hero,21);
        hero.addView(Ui.button(this,Store.enabled(this)?"Metti in pausa · risolvi":"Attiva la sequenza",Ui.LIME,Ui.INK,()->{if(Store.enabled(this)){startActivity(ChallengeActivity.intent(this,ChallengeActivity.PAUSE));}else activate();}));page.addView(hero);Ui.space(page,26);
        LinearLayout sequenceHeader=Ui.row(this);Ui.weighted(sequenceHeader,Ui.bold(this,"Fasi della routine",21,Ui.TEXT));TextView preview=Ui.text(this,"Anteprima ↗",12,Ui.LIME);preview.setPadding(6,14,0,14);preview.setOnClickListener(v->preview());sequenceHeader.addView(preview);page.addView(sequenceHeader);Ui.space(page,7);page.addView(Ui.text(this,getString(R.string.phase_hint,plan.total()),13,Ui.MUTED));Ui.space(page,16);
        routinePhase=Math.min(routinePhase,plan.phaseCount()-1);
        PhaseCarousel.add(this,page);
        Ui.space(page,10);
        TextView addInterval=Ui.button(this,getString(R.string.phase_add),Ui.LIME,Ui.INK,()->requestEdit(ADD_INTERVAL));
        addInterval.setTag(PhaseCarousel.ADD_TAG);
        if(plan.phaseCount()>=Plan.MAX_PHASES){
            addInterval.setEnabled(false);
            addInterval.setAlpha(.45f);
            addInterval.setContentDescription(getString(R.string.phase_limit,Plan.MAX_PHASES));
        }
        page.addView(addInterval);
        Ui.space(page,7);page.addView(Ui.text(this,"Panic Mode: suono pieno e vibrazione insistente.\nDopo "+timeAt(plan.total())+" non partono altri richiami; quello in corso continua finché lo risolvi.",12,Ui.MUTED));Ui.space(page,24);
        LinearLayout options=Ui.card(this,Ui.CARD);options.addView(Ui.bold(this,"Opzioni della routine",18,Ui.TEXT));Ui.space(options,18);
        options.addView(Ui.button(this,"Ripeti  ·  "+dayLabel(),0x12FFFFFF,Ui.TEXT,this::editDays));Ui.space(options,10);
        Switch vibration=new Switch(this);vibration.setText("Vibrazione");vibration.setTextColor(Ui.TEXT);Ui.textSize(vibration,15);vibration.setMinHeight(Ui.dp(this,52));vibration.setChecked(Store.vibration(this,selected));vibration.setOnCheckedChangeListener((b,on)->Store.prefs(this).edit().putBoolean(Store.key(selected,"vibration"),on).apply());options.addView(vibration);
        options.addView(Ui.button(this,getString(R.string.puzzle_title)+" · "+getResources().getStringArray(R.array.puzzle_types)[plan.puzzleType],0x12FFFFFF,Ui.TEXT,()->requestEdit(6)));Ui.space(options,10);
        options.addView(Ui.button(this,getString(R.string.state_manage),0x12FFFFFF,Ui.TEXT,()->requestEdit(MANAGE_STATES)));Ui.space(options,10);
        options.addView(Ui.button(this,getString(R.string.preview_puzzle),0x12FFFFFF,Ui.LILAC,this::previewPuzzle));Ui.space(options,10);
        Switch escalating=new Switch(this);if(Ui.scale(this)>1)Ui.textSize(escalating,15);escalating.setText(R.string.escalating);escalating.setTextColor(Ui.TEXT);escalating.setMinHeight(Ui.dp(this,52));escalating.setChecked(plan.escalating);escalating.setOnClickListener(v->{escalating.setChecked(plan.escalating);requestEdit(7);});options.addView(escalating);
        options.addView(Ui.text(this,getString(R.string.escalating_hint),12,Ui.MUTED));Ui.space(options,12);
        options.addView(Ui.text(this,getString(R.string.puzzle_explanation),13,Ui.MUTED));page.addView(options);Ui.space(page,16);
        page.addView(Ui.button(this,"Suono e permessi ↗",Ui.CARD,Ui.TEXT,this::openSettings));Ui.space(page,16);
        page.addView(Ui.button(this,"ϟ   Prova tra 12 secondi",Ui.LILAC,Ui.INK,()->{if(ready()){Scheduler.test(this);Toast.makeText(this,"Prova avviata: blocca lo schermo. Suona tra 12 secondi.",Toast.LENGTH_LONG).show();}}));Ui.space(page,18);
        TextView footer=Ui.text(this,"FATTA PER CHI DICE “ANCORA UN MINUTO”.",9,Ui.MUTED);footer.setGravity(Gravity.CENTER);footer.setLetterSpacing(.07f);page.addView(footer);
    }
    String timeAt(int offset){return LocalTime.of(plan.hour,plan.minute).plusMinutes(offset).format(DateTimeFormatter.ofPattern("HH:mm"));}
    String dayLabel(){if(plan.days==127)return "Ogni giorno";if(plan.days==31)return "Lun–Ven";String[] d={"Lun","Mar","Mer","Gio","Ven","Sab","Dom"};ArrayList<String> names=new ArrayList<>();for(int i=0;i<7;i++)if((plan.days&(1<<i))!=0)names.add(d[i]);return String.join(" · ",names);}
    private boolean readyCamera(Runnable action){
        if(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)){
            Toast.makeText(this,"Questo dispositivo non ha una fotocamera disponibile.",Toast.LENGTH_LONG).show();
            return false;
        }
        if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)return true;
        Ui.dialog(this).setTitle("Fotocamera per la prova")
                .setMessage("La prova usa la fotocamera mentre è aperta. Le immagini vengono elaborate qui e scartate.")
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton("Consenti",(d,w)->{
                    afterCameraPermission=action;
                    requestPermissions(new String[]{Manifest.permission.CAMERA},CONFIG_CAMERA);
                }).setNeutralButton("Impostazioni",(d,w)->SettingsPage.open(this,new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())))).show();
        return false;
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request!=CONFIG_CAMERA)return;
        Runnable action=afterCameraPermission;
        afterCameraPermission=null;
        if(action!=null&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)action.run();
    }

    void save(){savePlan();render();}
    boolean savePlan(){
        String id=Store.selected(this);
        if(CameraGate.introducesCamera(Store.plan(this,id),plan)){
            final Plan candidate=plan;
            if(!readyCamera(()->{
                if(Store.selected(this).equals(id)){
                    plan=candidate;
                    save();
                }
            }))return false;
        }
        if(!Store.save(this,id,plan)){
            Toast.makeText(this,getString(R.string.camera_math_available,Store.time(CameraGate.deadline(this,id))),Toast.LENGTH_LONG).show();
            return false;
        }
        Store.prefs(this).edit().remove(Store.key(id,"skip")).apply();
        Scheduler.schedule(this);
        return true;
    }
    void editTime(){requestEdit(0);}
    void editDays(){requestEdit(1);}
    void editPhase(int phase){requestEdit(EDIT_PHASE_BASE+phase);}
    String cadence(int phase){return plan.fixed[phase]?getString(R.string.at_time,formatMinutes(plan.fixedMinutes[phase])):getString(R.string.every_minutes,plan.intervals[phase]);}
    static String formatMinutes(int minutes){return String.format(Locale.ITALIAN,"%02d:%02d",Math.floorMod(minutes,1440)/60,Math.floorMod(minutes,60));}
    interface TimeChosen {void accept(int minute);}
    void pickTime(int title,int minutes,TimeChosen chosen){
        if(getSupportFragmentManager().isStateSaved())return;
        com.google.android.material.timepicker.MaterialTimePicker picker=new com.google.android.material.timepicker.MaterialTimePicker.Builder()
            .setTimeFormat(com.google.android.material.timepicker.TimeFormat.CLOCK_24H)
            .setInputMode(com.google.android.material.timepicker.MaterialTimePicker.INPUT_MODE_CLOCK)
            .setHour(Math.floorMod(minutes,1440)/60).setMinute(Math.floorMod(minutes,60)).setTitleText(title)
            .setPositiveButtonText(R.string.done).setNegativeButtonText(R.string.cancel).build();
        picker.addOnPositiveButtonClickListener(v->chosen.accept(picker.getHour()*60+picker.getMinute()));
        picker.show(getSupportFragmentManager(),"timePicker");
    }
    void showTimeEditor(){pickTime(R.string.first_alarm,plan.hour*60+plan.minute,m->{
        Plan candidate=Store.plan(this);candidate.hour=m/60;candidate.minute=m%60;
        if(!candidate.valid()){Toast.makeText(this,R.string.invalid_fixed,Toast.LENGTH_LONG).show();return;}
        plan=candidate;save();
    });}
    void showPhaseEditor(int phase){PhaseEditor.show(this,phase);}
    void showPuzzleEditor(){Ui.dialog(this).setTitle(R.string.puzzle_title).setSingleChoiceItems(R.array.puzzle_types,plan.puzzleType,(d,n)->{plan.puzzleType=n;save();d.dismiss();}).setNegativeButton(R.string.cancel,null).show();}
    void previewPuzzle(){Ui.dialog(this).setTitle(R.string.preview_puzzle).setItems(new String[]{getString(R.string.simple),getString(R.string.hard)},(d,n)->startActivity(new Intent(this,ChallengeActivity.class).putExtra("purpose",ChallengeActivity.PREVIEW).putExtra("level",n==0?0:2))).setNegativeButton(R.string.cancel,null).show();}
    void showDaysEditor(){boolean[] chosen=new boolean[7];for(int i=0;i<7;i++)chosen[i]=(plan.days&(1<<i))!=0;AlertDialog d=Ui.dialog(this).setTitle("Quali mattine?").setMultiChoiceItems(new String[]{"Lunedì","Martedì","Mercoledì","Giovedì","Venerdì","Sabato","Domenica"},chosen,(v,n,on)->chosen[n]=on).setNegativeButton("Annulla",null).setPositiveButton("Salva",null).create();d.setOnShowListener(v->{Ui.styleDialog(d);d.getButton(-1).setOnClickListener(b->{int days=0;for(int j=0;j<7;j++)if(chosen[j])days|=1<<j;if(days==0){Toast.makeText(this,"Scegli almeno un giorno",Toast.LENGTH_SHORT).show();return;}plan.days=days;save();d.dismiss();});});d.show();}
    void preview(){StringBuilder s=new StringBuilder();for(int p=0;p<plan.phaseCount();p++){s.append(plan.phaseName(p)).append("\n");int count=0;for(Plan.Event e:plan.events(LocalDate.now(),ZoneId.systemDefault()))if(e.phase==p){if(count>0)s.append("  ·  ");s.append(Store.time(e.at));count++;}s.append("\n\n");}TextView txt=Ui.text(this,s.toString(),15,Ui.TEXT);txt.setPadding(30,20,30,10);ScrollView scroll=new ScrollView(this);scroll.addView(txt);Ui.dialog(this).setTitle("La tua sequenza").setView(scroll).setPositiveButton("Perfetto",null).show();}
    boolean notifications(){return SettingsPage.alarmNotifications(this);}
    boolean fullscreen(){return Build.VERSION.SDK_INT<34||getSystemService(NotificationManager.class).canUseFullScreenIntent();}
    boolean ready(){if(!notifications()){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);else SettingsPage.open(this,SettingsPage.Target.NOTIFICATIONS);Toast.makeText(this,"Consenti le notifiche e poi riprova.",Toast.LENGTH_LONG).show();return false;}if(!Scheduler.allowed(this)){startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));return false;}if(!fullscreen()){startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+getPackageName())));Toast.makeText(this,"Consenti le sveglie a schermo intero e poi riprova.",Toast.LENGTH_LONG).show();return false;}AudioManager audio=getSystemService(AudioManager.class);if(audio.getStreamVolume(AudioManager.STREAM_ALARM)==0){Ui.dialog(this).setTitle("Il volume sveglia è a zero").setMessage("Alzalo nelle impostazioni audio prima di attivare la sequenza.").setPositiveButton("Apri audio",(d,w)->startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS))).setNegativeButton("Chiudi",null).show();return false;}return true;}
    void settings(){openSettings();}
}

