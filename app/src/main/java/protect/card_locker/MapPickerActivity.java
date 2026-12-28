package protect.card_locker;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.text.HtmlCompat;
import androidx.preference.PreferenceManager;

import org.osmdroid.api.IGeoPoint;
import org.osmdroid.config.Configuration;
import org.osmdroid.config.IConfigurationProvider;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;

import java.io.File;

import protect.card_locker.databinding.ActivityMapPickerBinding;

/**
 * Full-screen OpenStreetMap picker. The user pans the map and taps the select button;
 * the pin fixed in the center of the screen determines the chosen coordinates.
 */
public class MapPickerActivity extends CatimaAppCompatActivity {
    public static final String EXTRA_LATITUDE = "latitude";
    public static final String EXTRA_LONGITUDE = "longitude";
    public static final String RESULT_LATITUDE = "resultLatitude";
    public static final String RESULT_LONGITUDE = "resultLongitude";

    private static final double DEFAULT_ZOOM = 16.0;

    private ActivityMapPickerBinding binding;
    private ActivityResultLauncher<String[]> mLocationPermissionLauncher;

    public static Intent createIntent(Context context, Double latitude, Double longitude) {
        Intent intent = new Intent(context, MapPickerActivity.class);
        if (latitude != null && longitude != null) {
            intent.putExtra(EXTRA_LATITUDE, latitude);
            intent.putExtra(EXTRA_LONGITUDE, longitude);
        }
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Keep osmdroid's tile cache inside the app cache directory so no storage permission is needed.
        IConfigurationProvider configuration = Configuration.getInstance();
        configuration.load(getApplicationContext(), PreferenceManager.getDefaultSharedPreferences(getApplicationContext()));
        configuration.setUserAgentValue(BuildConfig.APPLICATION_ID + "/" + BuildConfig.VERSION_NAME + " (Catima; https://catima.app)");
        File osmdroidBasePath = new File(getCacheDir(), "osmdroid");
        configuration.setOsmdroidBasePath(osmdroidBasePath);
        configuration.setOsmdroidTileCache(new File(osmdroidBasePath, "tiles"));

        binding = ActivityMapPickerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        Utils.applyWindowInsets(binding.getRoot());

        setSupportActionBar(binding.toolbar);
        enableToolbarBackButton();
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        binding.mapAttribution.setText(HtmlCompat.fromHtml(
                getString(R.string.mapAttribution),
                HtmlCompat.FROM_HTML_MODE_LEGACY
        ));
        binding.mapAttribution.setMovementMethod(LinkMovementMethod.getInstance());

        MapView mapView = binding.mapView;
        mapView.setTileSource(TileSourceFactory.MAPNIK);
        mapView.setMultiTouchControls(true);
        mapView.setTilesScaledToDpi(true);

        mLocationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    if (LocationHelper.hasLocationPermission(this)) {
                        centerOnCurrentLocation();
                    } else {
                        Toast.makeText(this, R.string.locationPermissionRequired, Toast.LENGTH_LONG).show();
                    }
                }
        );

        binding.myLocationButton.setOnClickListener(v -> {
            if (LocationHelper.hasLocationPermission(this)) {
                centerOnCurrentLocation();
            } else {
                mLocationPermissionLauncher.launch(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                });
            }
        });

        binding.selectLocationButton.setOnClickListener(v -> {
            IGeoPoint selected = mapView.getMapCenter();
            Intent result = new Intent();
            result.putExtra(RESULT_LATITUDE, selected.getLatitude());
            result.putExtra(RESULT_LONGITUDE, selected.getLongitude());
            setResult(RESULT_OK, result);
            finish();
        });

        setInitialMapCenter(mapView);
    }

    private void setInitialMapCenter(MapView mapView) {
        Intent intent = getIntent();
        if (intent.hasExtra(EXTRA_LATITUDE) && intent.hasExtra(EXTRA_LONGITUDE)) {
            double latitude = intent.getDoubleExtra(EXTRA_LATITUDE, Double.NaN);
            double longitude = intent.getDoubleExtra(EXTRA_LONGITUDE, Double.NaN);
            if (isValidCoordinate(latitude, longitude)) {
                mapView.getController().setZoom(DEFAULT_ZOOM);
                mapView.getController().setCenter(new GeoPoint(latitude, longitude));
                return;
            }
        }

        Location lastKnown = LocationHelper.getLastKnownLocation(this);
        if (lastKnown != null) {
            mapView.getController().setZoom(DEFAULT_ZOOM);
            mapView.getController().setCenter(new GeoPoint(lastKnown.getLatitude(), lastKnown.getLongitude()));
        } else {
            mapView.getController().setZoom(2.0);
            mapView.getController().setCenter(new GeoPoint(20.0, 0.0));
        }
    }

    private void centerOnCurrentLocation() {
        LocationHelper.getCurrentLocation(this, location -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (location == null) {
                Toast.makeText(this, R.string.locationUnavailable, Toast.LENGTH_LONG).show();
                return;
            }
            binding.mapView.getController().setZoom(DEFAULT_ZOOM);
            binding.mapView.getController().animateTo(new GeoPoint(location.getLatitude(), location.getLongitude()));
        });
    }

    private static boolean isValidCoordinate(double latitude, double longitude) {
        return !Double.isNaN(latitude) && !Double.isNaN(longitude)
                && latitude >= -90.0 && latitude <= 90.0
                && longitude >= -180.0 && longitude <= 180.0;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding != null) {
            binding.mapView.onResume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (binding != null) {
            binding.mapView.onPause();
        }
    }

    @Override
    protected void onDestroy() {
        if (binding != null) {
            binding.mapView.onDetach();
        }
        super.onDestroy();
    }
}
