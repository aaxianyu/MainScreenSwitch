package io.github.aaxianyu.mainscreenswitch;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

public class SwapTileService extends TileService {
    // A swap script restarts zygote or the device, so a second click within this
    // window would run a second swap against a machine that is already changing.
    private static final long CLICK_DEBOUNCE_MS = 5000;

    private long lastClickAt;

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        long now = System.currentTimeMillis();
        if (now - lastClickAt < CLICK_DEBOUNCE_MS) return;
        lastClickAt = now;
        Tile t = getQsTile();
        if (t != null) {
            t.setState(Tile.STATE_UNAVAILABLE);
            t.updateTile();
        }
        boolean swapped = SwapScripts.isSwapped(this);
        new Thread(() -> {
            boolean ok = swapped
                    ? SwapScripts.launch(this, SwapScripts.SCRIPT_OFF, "swap_off.sh")
                    : SwapScripts.launch(this, SwapScripts.SCRIPT_ON, "swap_on.sh");
            if (ok) {
                applySwapPrefs(swapped);
            } else {
                onLaunchFailed();
            }
        }).start();
    }

    // BootReceiver decides whether to swap at boot from boot_swap and fold_lock;
    // a tile swap must record the same intent as the in-app toggle.
    private void applySwapPrefs(boolean restoring) {
        SharedPreferences prefs = createDeviceProtectedStorageContext()
                .getSharedPreferences("main_screen_switch", Context.MODE_PRIVATE);
        SharedPreferences.Editor e = prefs.edit().putString("fold_lock", restoring ? "reset" : "5");
        if (restoring) e.putBoolean("boot_swap", false);
        e.apply();
    }

    private void onLaunchFailed() {
        new Handler(Looper.getMainLooper()).post(() -> {
            Toast.makeText(this, "切换失败：请确认 root 或 Shizuku 已授权", Toast.LENGTH_SHORT).show();
            updateTile();
        });
    }

    private void updateTile() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean swapped = SwapScripts.isSwapped(this);
        t.setLabel("主屏切换");
        t.setSubtitle(swapped ? "外屏主显示" : "正常内屏");
        t.setState(swapped ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }
}
