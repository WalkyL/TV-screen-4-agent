package com.agent.screensaver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机自启推送端口，保证局域网随时可推 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            context.startService(new Intent(context, PushServerService.class));
        }
    }
}
