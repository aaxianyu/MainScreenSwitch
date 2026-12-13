package io.github.aaxianyu.mainscreenswitch;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context de = context.createDeviceProtectedStorageContext();
        SharedPreferences prefs = de.getSharedPreferences("main_screen_switch", Context.MODE_PRIVATE);
        if (!prefs.getBoolean("boot_swap", false)) return;
        if (SwapScripts.isSwapped(context)) return;
        prefs.edit().putString("fold_lock", "5").apply();
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                SwapScripts.launch(context, SwapScripts.SCRIPT_ON, "swap_on.sh");
            } finally {
                pending.finish();
            }
        }).start();
    }
}
