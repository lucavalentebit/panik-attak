package it.panikattak.app;

import android.app.backup.BackupAgent;
import android.app.backup.BackupDataInput;
import android.app.backup.BackupDataOutput;
import android.app.backup.FullBackupDataOutput;
import android.os.ParcelFileDescriptor;
import android.util.AtomicFile;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;

public final class PanikBackupAgent extends BackupAgent {
    private static final String SNAPSHOT = "android-backup.json";

    private File snapshot() {
        return new File(getFilesDir(),SNAPSHOT);
    }

    @Override public void onBackup(ParcelFileDescriptor oldState, BackupDataOutput data, ParcelFileDescriptor newState) {}

    @Override public void onRestore(BackupDataInput data, int appVersionCode, ParcelFileDescriptor newState) {}

    // The same transport check applies to API 28–30 cloud and device-to-device paths.
    @Override public void onFullBackup(FullBackupDataOutput data) throws IOException {
        var file=new AtomicFile(snapshot());
        file.delete();
        if(android.os.Build.VERSION.SDK_INT<28||!HabitHistory.unlocked(this))return;
        int allowed=FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED|FLAG_DEVICE_TO_DEVICE_TRANSFER;
        if((data.getTransportFlags()&allowed)==0)return;
        byte[] payload=null;
        try{
            synchronized(HabitHistory.class){
                var config=AppBackup.configuration(this);
                boolean history=Store.prefs(this).getBoolean(AppBackup.CLOUD_HISTORY,false);
                config.put("androidHistory",history);
                payload=AppBackup.payload(this,config,history);
            }
            FileOutputStream stream=file.startWrite();
            try{
                stream.write(payload);
                file.finishWrite(stream);
            }catch(IOException failure){
                file.failWrite(stream);
                throw failure;
            }
            super.onFullBackup(data);
        }catch(org.json.JSONException failure){
            throw new IOException("Cannot prepare backup",failure);
        }finally{
            if(payload!=null)Arrays.fill(payload,(byte)0);
            file.delete();
        }
    }

    @Override public void onRestoreFinished() {
        var file=snapshot();
        if(file.isFile()){
            AppBackup.Prepared prepared=null;
            try(FileInputStream input=new FileInputStream(file)){
                byte[] bytes=AppBackup.readBytes(input);
                try{
                    var data=AppBackup.decodeBytes(bytes);
                    // An opted-in Android snapshot always declares its choice, even with no rows.
                    boolean history=new org.json.JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8))
                            .optBoolean("androidHistory",false);
                    prepared=AppBackup.prepare(this,data,history,true);
                    AppBackup.apply(this,prepared);
                    HabitHistory.drain(this);
                }finally{Arrays.fill(bytes,(byte)0);}
            }catch(Exception failure){
                if(prepared!=null)AppBackup.discard(this,prepared);
                Log.w("PanikAttak","Android snapshot could not be restored");
            }finally{
                new AtomicFile(file).delete();
            }
        }else{
            // Clean operational state left by a legacy restore before using its preferences.
            AppBackup.clearRuntime(this,Store.prefs(this).edit()).commit();
            PrivateLabels.migrate(this);
        }
    }
}
