package it.panikattak.app;

import android.app.backup.BackupAgent;
import android.app.backup.BackupDataInput;
import android.app.backup.BackupDataOutput;
import android.os.ParcelFileDescriptor;

public final class PanikBackupAgent extends BackupAgent {
    @Override public void onBackup(ParcelFileDescriptor oldState, BackupDataOutput data, ParcelFileDescriptor newState) {}

    @Override public void onRestore(BackupDataInput data, int appVersionCode, ParcelFileDescriptor newState) {}

    @Override public void onRestoreFinished() {
        AppBackup.clearRuntime(this, Store.prefs(this).edit()).commit();
    }
}
