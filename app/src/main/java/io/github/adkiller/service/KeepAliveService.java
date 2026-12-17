package io.github.adkiller.service;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import io.github.adkiller.ui.NotificationUi;

/**
 * Foreground service that keeps the accessibility process alive, owned and started only by
 * {@link AdAccessibilityService} (or the boot auto-start receiver). It does no policy work and takes
 * no wake locks; it exists so the system exempts the accessibility process from being frozen, and so
 * auto-start can re-arm the engine after a boot without the user opening the app.
 *
 * The service is restarted from the accessibility service's lifecycle and from {@link BootReceiver}
 * on boot, and is stopped when the accessibility service disconnects.
 */
public final class KeepAliveService extends Service {
    private static final int NOTIFICATION_ID = 5;
    private final IBinder binder = new LocalBinder();

    public class LocalBinder extends Binder {
        /** Keep the service bound for the lifetime of the accessibility service. */
        public KeepAliveService get() {
            return KeepAliveService.this;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startForeground(NOTIFICATION_ID, keepAliveNotification());
        } catch (RuntimeException denied) {
            // A denied foreground promotion must not crash the accessibility process.
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private Notification keepAliveNotification() {
        // Accessibility-mode keep-alive: same ordinary ongoing notification surface as the service,
        // so the foreground service keeps the accessibility process alive without a privileged claim.
        return NotificationUi.ordinary(this, false);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
    }
}
