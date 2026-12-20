package org.adham.drivdeck;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Shows the programme reminder notification when its alarm fires. */
public final class EpgReminderReceiver extends BroadcastReceiver {
    private static final String CHANNEL_ID = "azauto_epg";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            // Alarms do not survive a reboot; re-arm the reminders that are still upcoming.
            EpgReminders.rescheduleAll(context);
            return;
        }
        if (!EpgReminders.ACTION_REMIND.equals(action)) {
            return;
        }
        String key = intent.getStringExtra(EpgReminders.EXTRA_KEY);
        String title = intent.getStringExtra(EpgReminders.EXTRA_TITLE);
        String channelName = intent.getStringExtra(EpgReminders.EXTRA_CHANNEL);
        long start = intent.getLongExtra(EpgReminders.EXTRA_START, 0L);
        if (key != null) {
            LibraryPrefs.removeEpgReminder(context, key);
        }
        if (title == null || title.trim().isEmpty()) {
            return;
        }
        try {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null || !manager.areNotificationsEnabled()) {
                return;
            }
            manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.epg_reminder_channel),
                    NotificationManager.IMPORTANCE_DEFAULT));
            String time = new SimpleDateFormat("HH:mm", Locale.getDefault())
                    .format(new Date(start));
            String text = context.getString(R.string.epg_reminder_notify_text, title,
                    channelName == null ? "" : channelName, time);
            Notification.Builder builder = new Notification.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_brand)
                    .setContentTitle(context.getString(R.string.epg_reminder_notify_title))
                    .setContentText(text)
                    .setAutoCancel(true);
            Intent launch = context.getPackageManager()
                    .getLaunchIntentForPackage(context.getPackageName());
            if (launch != null) {
                builder.setContentIntent(PendingIntent.getActivity(context, key == null ? 0 : key.hashCode(),
                        launch, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
            manager.notify("epg_reminder", key == null ? (int) (start / 1000L) : key.hashCode(),
                    builder.build());
        } catch (Exception ignored) {
        }
    }
}
