package io.github.adkiller.service;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import io.github.adkiller.data.Store;

/** A deliberately one-way emergency control: cannot silently enable accessibility. */
public final class PauseTileService extends TileService {
    @Override public void onStartListening() { update(); }
    @Override public void onClick() { new Store(this).setMaster(false); update(); }
    private void update() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean running = new Store(this).load().master;
        tile.setState(running ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(io.github.adkiller.ui.AppLanguage.wrap(this).getString(running
                ?io.github.adkiller.R.string.tile_running:io.github.adkiller.R.string.tile_paused));
        tile.updateTile();
    }
}
