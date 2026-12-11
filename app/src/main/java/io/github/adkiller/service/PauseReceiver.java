package io.github.adkiller.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import io.github.adkiller.data.Store;

/** Non-exported, explicit notification receiver. A PendingIntent only grants the ability to pause. */
public final class PauseReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) { new Store(context).setMaster(false); }
}
