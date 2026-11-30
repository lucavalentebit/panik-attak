package it.panikattak.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class NightRingerReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (NightRinger.WATCH.equals(action)) NightRinger.startObservation(c);
        else if (NightRinger.CHECK.equals(action)) NightRingerService.check(c);
        else if (NightRinger.RESTORE.equals(action)) NightRinger.restore(c);
    }
}
