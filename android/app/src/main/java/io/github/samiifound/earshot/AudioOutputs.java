package io.github.samiifound.earshot;

import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

/** Public Android audio APIs for any Bluetooth headset. No vendor packets or scan. */
@SuppressLint("MissingPermission")
final class AudioOutputs {
    private final AudioManager audio;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private volatile AudioDeviceInfo selected;
    private int preferred = -1;
    private static final UUID BAS = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private BluetoothGatt pending;
    private String battery = "";

    AudioOutputs(Context context, Runnable changed) {
        this.context=context;
        this.changed=changed;
        audio=context.getSystemService(AudioManager.class);
        audio.registerAudioDeviceCallback(new AudioDeviceCallback() {
            @Override public void onAudioDevicesAdded(AudioDeviceInfo[] devices) { refresh(); }
            @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) { refresh(); }
        },main);
    }
    static boolean wireless(AudioDeviceInfo device) {
        int type=device.getType();
        return type==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type==AudioDeviceInfo.TYPE_BLE_HEADSET
                || type==AudioDeviceInfo.TYPE_HEARING_AID || type==AudioDeviceInfo.TYPE_BLE_SPEAKER;
    }
    private AudioDeviceInfo[] all() { return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS); }
    void choose(int id) { preferred=id; refresh(); }
    void refresh() {
        AudioDeviceInfo next=null;
        for (AudioDeviceInfo d : all()) if (wireless(d)) {
            if (next==null || Protocol.proName(d.getProductName().toString())) next=d;
            if (d.getId()==preferred) { next=d; break; }
        }
        if ((next==null && selected==null) || (selected!=null && next!=null && next.getId()==selected.getId())) return;
        closeRead();
        battery="";
        selected=next;
        changed.run();
    }
    AudioDeviceInfo current() { return selected; }
    String name() { return selected==null ? "" : selected.getProductName().toString(); }
    void describe(JSONObject state) throws JSONException {
        JSONArray rows=new JSONArray();
        for (AudioDeviceInfo d : all()) if (wireless(d)) {
            rows.put(new JSONObject().put("id",d.getId()).put("name",d.getProductName().toString()));
        }
        state.put("outputs",rows).put("outputId",selected==null ? -1 : selected.getId())
             .put("outputName",name()).put("mediaVolume",audio.getStreamVolume(AudioManager.STREAM_MUSIC))
             .put("mediaMax",audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
             .put("outputKind",selected==null ? "" : selected.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ? "Bluetooth · A2DP" : "Bluetooth · LE")
             .put("standardBattery",battery).put("readingBattery",pending!=null);
    }
    boolean key(String op) {
        if (selected==null) return false;
        int code;
        switch(op) {
            case "previous": code=KeyEvent.KEYCODE_MEDIA_PREVIOUS; break;
            case "play": code=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; break;
            case "next": code=KeyEvent.KEYCODE_MEDIA_NEXT; break;
            case "up": case "down":
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,op.equals("up") ?
                        AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI);
                return true;
            default: return false;
        }
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));
        return true;
    }

    // One explicit standard Battery Service request, always closed on completion or timeout.
    private final Runnable timeout=()->finish(pending,-1);
    private void closeRead() {
        main.removeCallbacks(timeout);
        if (pending!=null) {
            try { pending.close(); } catch (RuntimeException ignored) {}
            pending=null;
        }
    }
    private void finish(BluetoothGatt g,int pct) {
        if (g==null || g!=pending) return;
        closeRead();
        battery=pct>=0 && pct<=100 ? pct+"%" : "Unavailable";
        changed.run();
    }
    boolean readBattery(BluetoothAdapter adapter) {
        if (selected==null || adapter==null || pending!=null) return false;
        try {
            String addr=selected.getAddress();
            if (!BluetoothAdapter.checkBluetoothAddress(addr)) return false;
            BluetoothDevice remote=adapter.getRemoteDevice(addr);
            if (remote.getBondState()!=BluetoothDevice.BOND_BONDED) return false;
            pending=remote.connectGatt(context,false,new BluetoothGattCallback() {
                @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state) {
                    main.post(()->{
                        if (g!=pending) return;
                        try {
                            if (status==0 && state==BluetoothProfile.STATE_CONNECTED && g.discoverServices()) return;
                        } catch (RuntimeException ignored) {}
                        finish(g,-1);
                    });
                }
                @Override public void onServicesDiscovered(BluetoothGatt g,int status) {
                    main.post(()->{
                        if (g!=pending) return;
                        try {
                            BluetoothGattService s=g.getService(BAS);
                            BluetoothGattCharacteristic c=s==null ? null : s.getCharacteristic(LEVEL);
                            if (status==0 && c!=null && g.readCharacteristic(c)) return;
                        } catch (RuntimeException ignored) {}
                        finish(g,-1);
                    });
                }
                @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value,int status) {
                    int pct=status==0 && value!=null && value.length>0 ? value[0]&255 : -1;
                    main.post(()->finish(g,pct));
                }
                @SuppressWarnings("deprecation")
                @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic c,int status) {
                    onCharacteristicRead(g,c,c.getValue(),status);
                }
            },BluetoothDevice.TRANSPORT_LE);
            if (pending==null) return false;
            main.postDelayed(timeout,8000);
            return true;
        } catch (RuntimeException e) { closeRead(); return false; }
    }
}
