package protect.card_locker;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper for retrieving the user's location using the platform LocationManager.
 * Avoids requiring Google Play Services so the app keeps working on degoogled devices.
 */
public final class LocationHelper {
    private static final String TAG = "Catima";
    private static final long CURRENT_LOCATION_TIMEOUT_MS = 10000;
    private static final long FRESH_LOCATION_MAX_AGE_MS = 2 * 60 * 1000;
    private static final long LOCATION_UPDATE_INTERVAL_MS = 5000;
    private static final float LOCATION_UPDATE_MIN_DISTANCE_METERS = 10f;

    private LocationHelper() {
    }

    public interface LocationCallback {
        void onLocation(@Nullable Location location);
    }

    public static boolean hasLocationPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @Nullable
    public static Location getLastKnownLocation(Context context) {
        if (!hasLocationPermission(context)) {
            return null;
        }

        LocationManager locationManager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null) {
            return null;
        }

        Location bestLocation = null;

        for (String provider : getEnabledProviders(locationManager)) {
            try {
                Location location = locationManager.getLastKnownLocation(provider);
                if (location != null && (bestLocation == null || location.getTime() > bestLocation.getTime())) {
                    bestLocation = location;
                }
            } catch (SecurityException | IllegalArgumentException e) {
                Log.w(TAG, "Unable to get last known location from " + provider, e);
            }
        }

        return bestLocation;
    }

    /**
     * Requests the current location asynchronously. The callback is always invoked once on the main thread.
     * Falls back to the most recent last-known location if a fresh fix isn't available in time.
     */
    public static void getCurrentLocation(@NonNull Context context, @NonNull LocationCallback callback) {
        Context appContext = context.getApplicationContext();
        Handler handler = new Handler(Looper.getMainLooper());

        if (!hasLocationPermission(appContext)) {
            deliverLocation(handler, callback, null);
            return;
        }

        LocationManager locationManager = (LocationManager) appContext.getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null) {
            deliverLocation(handler, callback, null);
            return;
        }

        Location lastKnown = getLastKnownLocation(appContext);
        if (lastKnown != null && System.currentTimeMillis() - lastKnown.getTime() < FRESH_LOCATION_MAX_AGE_MS) {
            deliverLocation(handler, callback, lastKnown);
            return;
        }

        List<String> providers = getUsableProviders(locationManager);
        if (providers.isEmpty()) {
            deliverLocation(handler, callback, lastKnown);
            return;
        }

        final boolean[] finished = {false};
        final List<LocationListener> listeners = new ArrayList<>();
        final List<CancellationSignal> cancellationSignals = new ArrayList<>();
        final Runnable[] timeoutRunnable = new Runnable[1];

        Runnable complete = () -> {
            if (finished[0]) {
                return;
            }
            finished[0] = true;

            if (timeoutRunnable[0] != null) {
                handler.removeCallbacks(timeoutRunnable[0]);
            }

            for (CancellationSignal signal : cancellationSignals) {
                signal.cancel();
            }
            cancellationSignals.clear();

            for (LocationListener listener : listeners) {
                try {
                    locationManager.removeUpdates(listener);
                } catch (SecurityException | IllegalArgumentException ignored) {
                }
            }
            listeners.clear();
        };

        timeoutRunnable[0] = () -> {
            complete.run();
            callback.onLocation(lastKnown);
        };
        handler.postDelayed(timeoutRunnable[0], CURRENT_LOCATION_TIMEOUT_MS);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            final int[] pendingRequests = {providers.size()};

            for (String provider : providers) {
                CancellationSignal cancellationSignal = new CancellationSignal();

                try {
                    cancellationSignals.add(cancellationSignal);
                    locationManager.getCurrentLocation(provider, cancellationSignal, appContext.getMainExecutor(), location -> {
                        if (finished[0]) {
                            return;
                        }
                        if (location != null) {
                            complete.run();
                            callback.onLocation(location);
                            return;
                        }

                        pendingRequests[0]--;
                        if (pendingRequests[0] <= 0) {
                            complete.run();
                            callback.onLocation(lastKnown);
                        }
                    });
                } catch (SecurityException | IllegalArgumentException e) {
                    Log.w(TAG, "Unable to request current location from " + provider, e);
                    pendingRequests[0]--;
                }
            }

            if (pendingRequests[0] <= 0) {
                complete.run();
                callback.onLocation(lastKnown);
            }
            return;
        }

        for (String provider : providers) {
            LocationListener listener = new LocationListener() {
                @Override
                public void onLocationChanged(@NonNull Location location) {
                    if (finished[0]) {
                        return;
                    }
                    complete.run();
                    callback.onLocation(location);
                }

                @Override
                public void onStatusChanged(String provider, int status, Bundle extras) {
                }

                @Override
                public void onProviderEnabled(@NonNull String provider) {
                }

                @Override
                public void onProviderDisabled(@NonNull String provider) {
                }
            };

            try {
                locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper());
                listeners.add(listener);
            } catch (SecurityException | IllegalArgumentException e) {
                Log.w(TAG, "Unable to request single location update from " + provider, e);
            }
        }

        if (listeners.isEmpty()) {
            complete.run();
            callback.onLocation(lastKnown);
        }
    }

    /**
     * Starts receiving location updates on the main thread while the caller is interested in
     * location-based sorting. Call {@link LocationUpdates#stop()} when the caller pauses or no
     * longer needs updates.
     */
    @Nullable
    public static LocationUpdates startLocationUpdates(@NonNull Context context, @NonNull LocationCallback callback) {
        Context appContext = context.getApplicationContext();

        if (!hasLocationPermission(appContext)) {
            return null;
        }

        LocationManager locationManager = (LocationManager) appContext.getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null) {
            return null;
        }

        List<String> providers = getUsableProviders(locationManager);
        if (providers.isEmpty()) {
            return null;
        }

        LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(@NonNull Location location) {
                callback.onLocation(location);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(@NonNull String provider) {
            }

            @Override
            public void onProviderDisabled(@NonNull String provider) {
            }
        };

        boolean registeredAny = false;
        for (String provider : providers) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    locationManager.requestLocationUpdates(
                            provider,
                            LOCATION_UPDATE_INTERVAL_MS,
                            LOCATION_UPDATE_MIN_DISTANCE_METERS,
                            appContext.getMainExecutor(),
                            listener
                    );
                } else {
                    requestLocationUpdatesLegacy(locationManager, provider, listener);
                }
                registeredAny = true;
            } catch (SecurityException | IllegalArgumentException e) {
                Log.w(TAG, "Unable to request location updates from " + provider, e);
            }
        }

        return registeredAny ? new LocationUpdates(locationManager, listener) : null;
    }

    @SuppressWarnings("deprecation")
    private static void requestLocationUpdatesLegacy(LocationManager locationManager, String provider, LocationListener listener) {
        locationManager.requestLocationUpdates(
                provider,
                LOCATION_UPDATE_INTERVAL_MS,
                LOCATION_UPDATE_MIN_DISTANCE_METERS,
                listener,
                Looper.getMainLooper()
        );
    }

    public static final class LocationUpdates {
        private final LocationManager locationManager;
        private final LocationListener listener;
        private boolean stopped = false;

        private LocationUpdates(LocationManager locationManager, LocationListener listener) {
            this.locationManager = locationManager;
            this.listener = listener;
        }

        public void stop() {
            if (stopped) {
                return;
            }
            stopped = true;
            try {
                locationManager.removeUpdates(listener);
            } catch (SecurityException | IllegalArgumentException ignored) {
            }
        }
    }

    private static void deliverLocation(Handler handler, LocationCallback callback, @Nullable Location location) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            callback.onLocation(location);
        } else {
            handler.post(() -> callback.onLocation(location));
        }
    }

    private static List<String> getEnabledProviders(LocationManager locationManager) {
        List<String> providers = new ArrayList<>();

        try {
            providers.addAll(locationManager.getProviders(true));
        } catch (SecurityException e) {
            Log.w(TAG, "Unable to list location providers", e);
        }

        return providers;
    }

    private static List<String> getUsableProviders(LocationManager locationManager) {
        List<String> enabledProviders = getEnabledProviders(locationManager);
        List<String> providers = new ArrayList<>();

        if (enabledProviders.contains(LocationManager.GPS_PROVIDER)) {
            providers.add(LocationManager.GPS_PROVIDER);
        }
        if (enabledProviders.contains(LocationManager.NETWORK_PROVIDER)) {
            providers.add(LocationManager.NETWORK_PROVIDER);
        }

        return providers;
    }
}
