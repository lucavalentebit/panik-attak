package it.panikattak.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.provider.Settings;

public final class NightRingerService extends Service {
    private static final String CHANNEL = "night_ringer";
    private static NightRingerService observing;
    private long started;
    private boolean stayedQuiet, registered, watchingSetting;
    private final ContentObserver ringerSetting = new ContentObserver(new Handler(android.os.Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            stayedQuiet &= NightRinger.isQuiet(NightRingerService.this);
        }
    };
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            int mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL);
            stayedQuiet &= NightRinger.quiet(mode);
        }
    };

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (observing == this) return START_NOT_STICKY;
        try {
            var notifications = getSystemService(NotificationManager.class);
            var channel = new NotificationChannel(CHANNEL, getString(R.string.night_ringer_title), NotificationManager.IMPORTANCE_LOW);
            channel.setSound(null, null);
            channel.enableVibration(false);
            notifications.createNotificationChannel(channel);
            startForeground(101, new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_alarm)
                    .setContentTitle(getString(R.string.night_ringer_monitoring)).setOngoing(true).build());
            started = SystemClock.elapsedRealtime();
            stayedQuiet = NightRinger.isQuiet(this);
            if (!stayedQuiet) {
                NightRinger.status(this, "not_quiet");
                stopSelf();
                return START_NOT_STICKY;
            }
            var filter = new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(changes, filter);
            registered = true;
            getContentResolver().registerContentObserver(Settings.Global.getUriFor(Settings.Global.MODE_RINGER), false, ringerSetting);
            watchingSetting = true;
            observing = this;
            NightRinger.scheduleCheck(this, started);
        } catch (RuntimeException error) {
            NightRinger.status(this, "unavailable");
            Log.w("PanikAttak", "Cannot monitor overnight ringer mode", error);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    static void check(Context c) {
        NightRingerService service = observing;
        if (service == null) {
            NightRinger.status(c, "unavailable");
            return;
        }
        try {
            NightRinger.startPulse(c, service.started, service.stayedQuiet);
        } finally {
            service.stopSelf();
        }
    }

    @Override public void onDestroy() {
        if (registered) unregisterReceiver(changes);
        if (watchingSetting) getContentResolver().unregisterContentObserver(ringerSetting);
        if (observing == this) observing = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
