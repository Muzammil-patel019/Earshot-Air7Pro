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
        // A BLE battery read can end while classic audio and RFCOMM are still connected.
        // Before API 33 (or with no transport extra) let the socket and audio callbacks
        // establish disconnects instead of closing a working control socket.
        String action = intent.getAction();
        boolean acl = BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)
                || BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action);
        if (acl) {
            int transport = intent.getIntExtra(BluetoothDevice.EXTRA_TRANSPORT, BluetoothDevice.TRANSPORT_AUTO);
            if (transport == BluetoothDevice.TRANSPORT_LE) return;
            if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)
                    && transport != BluetoothDevice.TRANSPORT_BREDR) return;
        }
        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        EarshotApp.of(context).onBluetooth(intent.getAction(), device);
    }
}
