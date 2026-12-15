package io.github.adkiller.ui;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import io.github.adkiller.R;
import io.github.adkiller.service.PauseReceiver;

/** Builds UI only: no posting, permission request, service start or PendingIntent execution. */
public final class NotificationUi {
    private NotificationUi(){}
    public static Notification ordinary(Context context,boolean manualExit){
        Context display=AppLanguage.wrap(context);
        return build(context,display,"service",1,2,display.getString(R.string.notification_accessibility),
                display.getString(R.string.notification_scope),manualExit);
    }
    public static Notification privileged(Context context,String status,boolean manualExit){
        Context display=AppLanguage.wrap(context);
        // Localize display only; the stored/IPC diagnostic and all control gates stay unchanged.
        return build(context,display,"privileged",3,4,display.getString(R.string.notification_privileged),EngineStatusUi.text(display,status),manualExit);
    }
    private static Notification build(Context owner,Context display,String channel,int pauseCode,int openCode,
                                      String title,String detail,boolean manualExit){
        PendingIntent pause=PendingIntent.getBroadcast(owner,pauseCode,new Intent(owner,PauseReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open=PendingIntent.getActivity(owner,openCode,new Intent(owner,MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder=new Notification.Builder(display,channel).setSmallIcon(R.drawable.ic_shield)
                .setContentTitle(title).setContentText(detail).setContentIntent(open)
                .addAction(new Notification.Action.Builder(null,display.getString(R.string.notification_pause),pause).build())
                .setOngoing(true).setShowWhen(false);
        if(manualExit)builder.addAction(new Notification.Action.Builder(null,display.getString(R.string.notification_exit),
                ExitAdActivity.pending(owner)).build());
        return builder.build();
    }
}
