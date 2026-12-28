package io.github.samiifound.earshot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Woken once in the evening to check whether something needs charging. */
public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        EarshotApp.of(context).remind();
    }
}
