package io.github.adkiller.service;

import android.content.Intent;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.ui.MainActivity;

/**
 * GKD-style quick-settings tile, named 净启 (Jingqi). One tap toggles the whole engine:
 *
 * <ul>
 *   <li>Accessibility not enabled &rarr; open the system accessibility screen so the user can enable
 *       it (the tile never silently grants a system service).</li>
 *   <li>Accessibility enabled but engine paused &rarr; start the engine and the keep-alive service.</li>
 *   <li>Engine running &rarr; pause the engine.</li>
 * </ul>
 *
 * The engine state is driven by {@code config.master}; the existing consent/lock/single-attempt
 * gates still apply, so a tap cannot bypass them. The tile mirrors both the accessibility grant and
 * the engine state, so it is a true one-tap on/off switch rather than a one-way pause-only control.
 */
public final class JingqiTileService extends TileService {
    @Override
    public void onTileAdded() {
        updateTile();
    }

    @Override
    public void onStartListening() {
        updateTile();
    }

    @Override
    public void onClick() {
        if (!AdAccessibilityService.isEnabled(this)) {
            openAccessibilitySettings();
            return;
        }
        Store store = new Store(this);
        Config config = store.load();
        if (config.master) {
            store.setMaster(false);
        } else {
            store.setMaster(true);
            EngineHostService.start(this);
            KeepAliveController.restart(this);
        }
        store.refreshStatus();
        // Ask the system to re-read our state so the tile flips immediately.
        requestListeningState(this);
        updateTile();
    }

    private void openAccessibilitySettings() {
        Intent settings = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(settings);
        } catch (Exception ignored) {
            // Fall back to the app's consent screen if the system settings intent is unavailable.
            Intent app = new Intent(this, MainActivity.class);
            app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(app);
            } catch (Exception ignored2) {
            }
        }
    }

    private boolean engineRunning() {
        Store store = new Store(this);
        Config config = store.load();
        // Mirror the home-screen active gate; consent/lock/single-attempt gates still apply.
        return config.master && AdAccessibilityService.isEnabled(this) && store.consented()
                && (!config.privileged || EngineHostService.running);
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean accessibility = AdAccessibilityService.isEnabled(this);
        boolean running = accessibility && engineRunning();
        tile.setState(accessibility ? (running ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE)
                : Tile.STATE_UNAVAILABLE);
        if (!accessibility) {
            tile.setLabel(getString(io.github.adkiller.R.string.tile_need_accessibility));
            tile.setContentText(getString(io.github.adkiller.R.string.tile_need_accessibility_hint));
        } else if (running) {
            tile.setLabel(getString(io.github.adkiller.R.string.tile_label));
            tile.setContentText(getString(io.github.adkiller.R.string.tile_running));
        } else {
            tile.setLabel(getString(io.github.adkiller.R.string.tile_label));
            tile.setContentText(getString(io.github.adkiller.R.string.tile_paused));
        }
        tile.updateTile();
    }
}
