package com.ayad608.attendance;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarms do not survive a reboot, so they are re-armed from the stored times. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        Reminders.reschedule(c);
        Reminders.scheduleTasks(c);
        ChatWatcher.schedule(c);
    }
}
