package io.github.samiifound.earshot;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Hears when the earbuds connect to or leave the phone, also while the app is closed. */
public class BluetoothReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings("deprecation") // the replacement needs Android 13
    public void onReceive(Context context, Intent intent) {
        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        EarshotApp.of(context).onBluetooth(intent.getAction(), device);
    }
}
