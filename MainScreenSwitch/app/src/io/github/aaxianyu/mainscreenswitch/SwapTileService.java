package io.github.aaxianyu.mainscreenswitch;

import android.app.PendingIntent;
import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class SwapTileService extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // TileService 不接受 Intent 重载，只能通过 PendingIntent 启动应用
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private void updateTile() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean swapped = SwapScripts.isSwapped(this);
        t.setLabel("主屏切换");
        t.setSubtitle(swapped ? "外屏为主屏" : "正常内屏");
        t.setState(swapped ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }
}