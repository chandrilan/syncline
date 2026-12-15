package ca.pkay.rcloneexplorer.BroadcastReceivers;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import ca.pkay.rcloneexplorer.Services.TriggerService;
import ca.pkay.rcloneexplorer.util.FLog;

public class TriggerReciever extends BroadcastReceiver {

    private static final String TAG = "TriggerReciever";

    @Override
    public void onReceive(Context context, Intent intent) {
        FLog.e(TAG, "Recieved Intent");

        assert intent != null;
        if(intent.getAction().equals(TriggerService.TRIGGER_RECIEVE)){
            long i = intent.getLongExtra(TriggerService.TRIGGER_ID, -1);
            FLog.e(TAG, "Start Trigger: "+i);
            if(i==-1)
                return;

            // Only queues work, so no foreground service is needed (it is not allowed from inexact alarms).
            new TriggerService(context).runTrigger(i);
        }
    }

}
