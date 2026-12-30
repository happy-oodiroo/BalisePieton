package com.balisepieton.flash;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class BaliseTileService extends TileService {

    public static void requestTileUpdate(Context context) {
        try {
            TileService.requestListeningState(
                    context.getApplicationContext(),
                    new ComponentName(context.getApplicationContext(), BaliseTileService.class)
            );
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTileUi();
    }

    @Override
    public void onClick() {
        super.onClick();
        StrobeService.sendCommand(this, StrobeService.ACTION_TOGGLE);
        updateTileUi();
    }

    private void updateTileUi() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        Context loc = LocaleHelper.wrap(this);
        boolean running = StrobeService.isRunning();
        SharedPreferences prefs = getSharedPreferences(StrobeService.PREFS_NAME, MODE_PRIVATE);
        String modeLabel = StrobeService.getCurrentModeLabel(loc, prefs);

        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_bolt));
        tile.setLabel(loc.getString(R.string.app_name));
        tile.setState(running ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            String subtitle = (running ? loc.getString(R.string.status_on) : loc.getString(R.string.status_off))
                    + " • " + modeLabel;
            tile.setSubtitle(subtitle);
        }
        tile.updateTile();
    }
}
