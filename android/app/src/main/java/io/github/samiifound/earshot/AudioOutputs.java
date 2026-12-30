package io.github.samiifound.earshot;

import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.ParcelUuid;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
    private final BluetoothAdapter adapter;
    private final ExecutorService inventory = Executors.newSingleThreadExecutor();
    private final Map<String, Integer> keys = new HashMap<>(); // inventory thread only
    private List<AudioCatalog.Pair> paired = new ArrayList<>();
    private final List<AudioCatalog.Route> routes = new ArrayList<>();
    private final Map<Integer, AudioDeviceInfo> available = new HashMap<>();
    private int generation;
    private String preferredAddress;
    private int preferredId = -1;
    private static final UUID BAS = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private BluetoothGatt pending;
    private String battery = "";
    private final ArrayDeque<BluetoothGattCharacteristic> unread = new ArrayDeque<>();
    private final ArrayList<String> readings = new ArrayList<>();
    private BluetoothGattCharacteristic active;

    AudioOutputs(Context context, Runnable changed) {
        this.context=context;
        preferredAddress = context.getSharedPreferences("monitor", Context.MODE_PRIVATE)
                .getString("preferred", null);
        this.changed=changed;
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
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
    static String alias(BluetoothDevice device) {
        return Build.VERSION.SDK_INT >= 30 ? device.getAlias() : null;
    }

    private static boolean audioClass(BluetoothDevice device, BluetoothClass type) {
        if (type != null && type.getMajorDeviceClass() == BluetoothClass.Device.Major.AUDIO_VIDEO) return true;
        ParcelUuid[] services = device.getUuids();
        if (services != null) for (ParcelUuid service : services) {
            // A2DP sink, headset, hands-free and LE Audio capabilities.
            if (service == null) continue;
            String uuid = service.toString();
            if (uuid.startsWith("0000110b-") || uuid.startsWith("00001108-")
                    || uuid.startsWith("0000111e-") || uuid.startsWith("00001850-")) return true;
        }
        return false;
    }

    /** No scan or pairing here. Bonded metadata can require several Binder calls per device. */
    void refreshPaired() {
        int request = ++generation;
        if (adapter == null || (Build.VERSION.SDK_INT >= 31 &&
                context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                != android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            paired.clear();
            refresh();
            return;
        }
        inventory.execute(() -> {
            List<AudioCatalog.Pair> list = new ArrayList<>();
            try {
                for (BluetoothDevice device : adapter.getBondedDevices()) try {
                    String name = device.getName(), alias = alias(device);
                    BluetoothClass type = device.getBluetoothClass();
                    if ((type != null && type.getDeviceClass() == BluetoothClass.Device.WEARABLE_WRIST_WATCH)
                            || AudioCatalog.watch(name) || AudioCatalog.watch(alias)) continue;
                    if (!AudioCatalog.looksLikeAudio(name) && !AudioCatalog.looksLikeAudio(alias)
                            && !audioClass(device, type)) continue;
                    String address = device.getAddress();
                    int key = keys.computeIfAbsent(address, unused -> keys.size() + 1);
                    list.add(new AudioCatalog.Pair(key, address,
                            name == null || name.trim().isEmpty() ? "Bluetooth audio" : name.trim(), alias));
                } catch (SecurityException revoked) {
                    throw revoked;
                } catch (RuntimeException unavailable) {
                    // Stale device metadata must not end the inventory thread or hide other pairs.
                }
            } catch (RuntimeException revoked) {
                list.clear();
            }
            list.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
            main.post(() -> {
                if (request != generation) return;
                paired = list;
                refresh();
            });
        });
    }

    private void remember(String address) {
        preferredAddress = address;
        context.getSharedPreferences("monitor", Context.MODE_PRIVATE).edit()
                .putString("preferred", address).apply();
    }

    boolean choose(int id) {
        for (AudioCatalog.Route route : routes) if (route.id == id) {
            AudioCatalog.Pair pair = AudioCatalog.match(route, paired);
            remember(pair == null ? route.address : pair.address);
            preferredId = id;
            refresh();
            return selected != null && selected.getId() == id;
        }
        return false;
    }

    boolean preferPaired(int key) {
        for (AudioCatalog.Pair pair : paired) if (pair.key == key) {
            remember(pair.address);
            preferredId = selected == null ? -1 : selected.getId();
            refresh();
            return true;
        }
        return false;
    }

    void refresh() {
        available.clear();
        routes.clear();
        Set<String> seen = new HashSet<>();
        for (AudioDeviceInfo device : all()) if (wireless(device)) {
            String name = label(device);
            if (AudioCatalog.watch(name)) continue;
            String address = usableAddress(device);
            AudioCatalog.Route route = new AudioCatalog.Route(device.getId(), address, name);
            // A single headset can expose both LE Audio and classic media routes.
            if (address != null && !seen.add(address)) continue;
            routes.add(route);
            available.put(route.id, device);
        }
        int id = AudioCatalog.select(routes, paired, preferredAddress, preferredId);
        AudioDeviceInfo next = available.get(id);
        if (preferredAddress != null || !available.containsKey(preferredId)) {
            preferredId = preferredAddress == null ? -1 : id;
        }
        if (!sameRoute(selected, next)) {
            closeRead();
            battery = "";
            selected = next;
        }
        // Another output may have joined or left while the monitored one stayed put.
        changed.run();
    }

    private static String label(AudioDeviceInfo device) {
        CharSequence name = device.getProductName();
        return name == null ? "" : name.toString().trim();
    }

    private static boolean sameRoute(AudioDeviceInfo a, AudioDeviceInfo b) {
        return a == b || (a != null && b != null && a.getId() == b.getId()
                && java.util.Objects.equals(usableAddress(a), usableAddress(b))
                && label(a).equals(label(b)));
    }

    private static String transport(AudioDeviceInfo d) {
        if (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return "A2DP";
        return d.getType() == AudioDeviceInfo.TYPE_HEARING_AID ? "Hearing aid" : "LE Audio";
    }

    AudioDeviceInfo current() { return selected; }
    String name() { AudioDeviceInfo device = selected; return device == null ? "" : label(device); }
    String finishKey() {
        AudioDeviceInfo device = selected;
        if (device != null) for (AudioCatalog.Route route : routes) {
            if (route.id == device.getId()) return AudioCatalog.finishKey(route, paired);
        }
        return null;
    }
    void describe(JSONObject state) throws JSONException {
        JSONArray rows = new JSONArray(), saved = new JSONArray();
        Set<Integer> seen = new HashSet<>();
        for (AudioCatalog.Route route : routes) {
            AudioCatalog.Pair pair = AudioCatalog.match(route, paired);
            if (pair != null) seen.add(pair.key);
            String label = pair == null ? route.name : pair.label();
            rows.put(new JSONObject().put("id", route.id).put("name", label.isEmpty() ? "Bluetooth audio" : label)
                    .put("kind", AudioCatalog.kind(pair == null ? route.name : pair.name))
                    .put("transport", transport(available.get(route.id))));
        }
        for (AudioCatalog.Pair pair : paired) if (!seen.contains(pair.key)) {
            saved.put(new JSONObject().put("key", pair.key).put("name", pair.label())
                    .put("kind", AudioCatalog.kind(pair.name)));
        }
        state.put("outputs",rows).put("pairedOutputs",saved).put("outputId",selected==null ? -1 : selected.getId())
             .put("outputName",name()).put("mediaVolume",audio.getStreamVolume(AudioManager.STREAM_MUSIC))
             .put("mediaMax",audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
             .put("outputKind",selected==null ? "" : "Bluetooth · " + transport(selected))
             .put("standardBattery",battery).put("readingBattery",pending!=null);
    }
    boolean key(String op) {
        if (selected==null) return false;
        int code;
        switch(op) {
            case "previous": code=KeyEvent.KEYCODE_MEDIA_PREVIOUS; break;
            case "play": code=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; break;
            case "pause": code=KeyEvent.KEYCODE_MEDIA_PAUSE; break;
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

    // BAS permits several instances. Android allows only one outstanding GATT
    // read, so read them in service order without guessing left/right labels.
    private final Runnable timeout=()->finish(pending);
    private void closeRead() {
        main.removeCallbacks(timeout);
        active=null;
        unread.clear();
        readings.clear();
        if (pending!=null) {
            try { pending.close(); } catch (RuntimeException ignored) {}
            pending=null;
        }
    }
    private void finish(BluetoothGatt g) {
        if (g==null || g!=pending) return;
        battery=readings.isEmpty() ? "Unavailable" : String.join(" · ", readings);
        closeRead();
        changed.run();
    }

    private void readNext(BluetoothGatt g) {
        while ((active=unread.poll())!=null) {
            try {
                if (g.readCharacteristic(active)) return;
            } catch (RuntimeException ignored) {}
        }
        finish(g);
    }

    static String usableAddress(AudioDeviceInfo d) {
        String address=d.getAddress();
        if (address==null) return null;
        address=address.toUpperCase(java.util.Locale.ROOT);
        return BluetoothAdapter.checkBluetoothAddress(address) && !address.equals("02:00:00:00:00:00")
                && !address.equals("00:00:00:00:00:00") ? address : null;
    }

    private BluetoothDevice batteryDevice(BluetoothAdapter adapter) {
        String address=usableAddress(selected);
        if (address!=null) return adapter.getRemoteDevice(address);
        // Some Android builds redact the address. Only accept a unique bonded name.
        String name=name().trim();
        if (name.isEmpty()) return null;
        BluetoothDevice match=null;
        for (BluetoothDevice d : adapter.getBondedDevices()) {
            if (!name.equalsIgnoreCase(d.getName()) && !name.equalsIgnoreCase(alias(d))) continue;
            if (match!=null) return null;
            match=d;
        }
        return match;
    }

    boolean readBattery(BluetoothAdapter adapter) {
        if (selected==null || adapter==null || pending!=null) return false;
        try {
            BluetoothDevice remote=batteryDevice(adapter);
            if (remote==null || remote.getBondState()!=BluetoothDevice.BOND_BONDED) return false;
            pending=remote.connectGatt(context,false,new BluetoothGattCallback() {
                @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state) {
                    main.post(()->{
                        if (g!=pending) return;
                        try {
                            if (status==0 && state==BluetoothProfile.STATE_CONNECTED && g.discoverServices()) return;
                        } catch (RuntimeException ignored) {}
                        finish(g);
                    });
                }
                @Override public void onServicesDiscovered(BluetoothGatt g,int status) {
                    main.post(()->{
                        if (g!=pending) return;
                        try {
                            if (status==BluetoothGatt.GATT_SUCCESS) {
                                for (BluetoothGattService service : g.getServices()) {
                                    if (!BAS.equals(service.getUuid())) continue;
                                    BluetoothGattCharacteristic c=service.getCharacteristic(LEVEL);
                                    if (c!=null && (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ)!=0)
                                        unread.add(c);
                                }
                                readNext(g);
                                return;
                            }
                        } catch (RuntimeException ignored) {}
                        finish(g);
                    });
                }
                @Override public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value,int status) {
                    int pct=status==0 && value!=null && value.length>0 ? value[0]&255 : -1;
                    main.post(()->{
                        if (g!=pending || active!=c) return;
                        if (pct>=0 && pct<=100) readings.add(pct+"%");
                        readNext(g);
                    });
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
