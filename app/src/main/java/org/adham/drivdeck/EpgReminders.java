package org.adham.drivdeck;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/** Schedules and cancels programme reminders through AlarmManager. */
public final class EpgReminders {
    public static final String ACTION_REMIND = "org.adham.drivdeck.action.EPG_REMINDER";
    public static final String EXTRA_KEY = "key";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_CHANNEL = "channel";
    public static final String EXTRA_START = "start";

    private EpgReminders() {
    }

    public static boolean isSet(Context context, LibraryPrefs.EpgReminder reminder) {
        if (reminder == null) {
            return false;
        }
        String key = reminder.key();
        for (LibraryPrefs.EpgReminder item : LibraryPrefs.loadEpgReminders(context)) {
            if (item.key().equals(key)) {
                return true;
            }
        }
        return false;
    }

    /** Adds or removes a reminder; returns true when a reminder is now set. */
    public static boolean toggle(Context context, LibraryPrefs.EpgReminder reminder) {
        if (reminder == null) {
            return false;
        }
        List<LibraryPrefs.EpgReminder> reminders = LibraryPrefs.loadEpgReminders(context);
        String key = reminder.key();
        boolean removed = false;
        List<LibraryPrefs.EpgReminder> kept = new ArrayList<>();
        for (LibraryPrefs.EpgReminder item : reminders) {
            if (item.key().equals(key)) {
                removed = true;
            } else {
                kept.add(item);
            }
        }
        if (removed) {
            cancel(context, reminder);
            LibraryPrefs.saveEpgReminders(context, kept);
            return false;
        }
        long now = System.currentTimeMillis();
        if (reminder.startMillis <= now + 1000L) {
            return false;
        }
        kept.add(reminder);
        LibraryPrefs.saveEpgReminders(context, kept);
        schedule(context, reminder);
        return true;
    }

    public static void schedule(Context context, LibraryPrefs.EpgReminder reminder) {
        try {
            AlarmManager manager = context.getSystemService(AlarmManager.class);
            if (manager == null) {
                return;
            }
            PendingIntent pending = pendingIntent(context, reminder);
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.startMillis, pending);
        } catch (Exception ignored) {
        }
    }

    public static void cancel(Context context, LibraryPrefs.EpgReminder reminder) {
        try {
            AlarmManager manager = context.getSystemService(AlarmManager.class);
            if (manager != null) {
                manager.cancel(pendingIntent(context, reminder));
            }
        } catch (Exception ignored) {
        }
    }

    /** Re-arms reminders still in the future and drops long-expired ones. */
    public static void rescheduleAll(Context context) {
        long now = System.currentTimeMillis();
        List<LibraryPrefs.EpgReminder> kept = new ArrayList<>();
        for (LibraryPrefs.EpgReminder reminder : LibraryPrefs.loadEpgReminders(context)) {
            if (reminder.startMillis <= now + 1000L) {
                continue;
            }
            kept.add(reminder);
            schedule(context, reminder);
        }
        LibraryPrefs.saveEpgReminders(context, kept);
    }

    private static PendingIntent pendingIntent(Context context, LibraryPrefs.EpgReminder reminder) {
        String key = reminder.key();
        Intent intent = new Intent(context, EpgReminderReceiver.class)
                .setAction(ACTION_REMIND)
                .setData(Uri.parse("azauto://epg-reminder/" + Uri.encode(key)))
                .putExtra(EXTRA_KEY, key)
                .putExtra(EXTRA_TITLE, reminder.title)
                .putExtra(EXTRA_CHANNEL, reminder.channelName)
                .putExtra(EXTRA_START, reminder.startMillis);
        return PendingIntent.getBroadcast(context, key.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
