package io.github.samiifound.earshot;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Remembers where the phone was when the earbuds last disconnected. Off until someone turns it on,
 * and the place never leaves the phone.
 */
final class LastSeen {
    private static final long SEARCH = 30000;
    private static final long FRESH = 60000;
    private static final String KEY = "last_seen";

    private final Context context;
    private final SharedPreferences saved;
    private final Runnable onChange;
    private final Handler main = new Handler(Looper.getMainLooper());
    private LocationListener search;

    LastSeen(Context context, SharedPreferences saved, Runnable onChange) {
        this.context = context;
        this.saved = saved;
        this.onChange = onChange;
    }

    private boolean has(String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    boolean mayLocate() {
        return has(Manifest.permission.ACCESS_FINE_LOCATION)
                || has(Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    /** Whether it also works while the app is closed. */
    boolean mayLocateAlways() {
        return mayLocate() && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION));
    }

    /** Call when the earbuds disconnect. A better position may follow within half a minute. */
    @SuppressLint("MissingPermission") // mayLocate() is checked first
    void remember() {
        stop();
        final long lost = System.currentTimeMillis();
        store(lost, null);
        LocationManager manager = context.getSystemService(LocationManager.class);
        if (manager == null || !mayLocate()) return;
        final Location[] best = new Location[1];
        search = new LocationListener() {
            @Override
            public void onLocationChanged(Location found) {
                if (best[0] != null && best[0].getAccuracy() <= found.getAccuracy()) return;
                best[0] = found;
                store(lost, found);
            }

            // Android 9 and 10 call these even though nobody needs them.
            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {}

            @Override
            public void onProviderEnabled(String provider) {}

            @Override
            public void onProviderDisabled(String provider) {}
        };
        for (String provider : providers(manager)) {
            try {
                Location known = manager.getLastKnownLocation(provider);
                if (known != null && lost - known.getTime() < FRESH) search.onLocationChanged(known);
                manager.requestLocationUpdates(provider, 1000, 0, search, Looper.getMainLooper());
            } catch (SecurityException | IllegalArgumentException e) {
                Log.i("Earshot", "No position from " + provider + ": " + e.getMessage());
            }
        }
        main.postDelayed(stop, SEARCH);
    }

    private static List<String> providers(LocationManager manager) {
        List<String> providers = new ArrayList<>(manager.getAllProviders());
        providers.remove(LocationManager.PASSIVE_PROVIDER);
        return providers;
    }

    private final Runnable stop = new Runnable() {
        @Override
        public void run() {
            stop();
        }
    };

    /** The earbuds are back, or the search took long enough. */
    void stop() {
        main.removeCallbacks(stop);
        if (search != null) context.getSystemService(LocationManager.class).removeUpdates(search);
        search = null;
    }

    void forget() {
        stop();
        saved.edit().remove(KEY).apply();
    }

    private void store(long time, Location place) {
        try {
            JSONObject seen = new JSONObject().put("time", time);
            if (place != null) {
                seen.put("latitude", place.getLatitude());
                seen.put("longitude", place.getLongitude());
                seen.put("accuracy", Math.round(place.getAccuracy()));
            }
            saved.edit().putString(KEY, seen.toString()).apply();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        onChange.run();
    }

    /** time, and if it is known latitude, longitude and accuracy in metres. Null if never seen. */
    JSONObject get() {
        String text = saved.getString(KEY, null);
        if (text == null) return null;
        try {
            return new JSONObject(text);
        } catch (JSONException e) {
            return null;
        }
    }
}
