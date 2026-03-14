    package com.example.googlemapsreplica;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import android.location.Location;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps3d.Map3DView;
import com.google.android.gms.maps3d.OnMap3DViewReadyCallback;
import com.google.android.gms.maps3d.GoogleMap3D;
import com.google.android.gms.maps3d.model.Camera;
import com.google.android.gms.maps3d.model.FlyToOptions;
import com.google.android.gms.maps3d.model.LatLngAltitude;
import com.google.android.gms.maps3d.model.MarkerOptions;

public class MainActivity extends AppCompatActivity implements OnMap3DViewReadyCallback {

    private Map3DView map3DView;
    private GoogleMap3D googleMap3D;
    private FusedLocationProviderClient fusedLocationClient;
    private android.location.Location lastKnownLocation;
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<String[]> locationPermissionRequest =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                Boolean fineLocationGranted = result.getOrDefault(
                        Manifest.permission.ACCESS_FINE_LOCATION, false);
                Boolean coarseLocationGranted = result.getOrDefault(
                        Manifest.permission.ACCESS_COARSE_LOCATION, false);
                if ((fineLocationGranted != null && fineLocationGranted) || 
                    (coarseLocationGranted != null && coarseLocationGranted)) {
                    enableMyLocation();
                } else {
                    Toast.makeText(this, "Location permission denied", Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        map3DView = findViewById(R.id.map3DView);
        map3DView.onCreate(savedInstanceState);
        map3DView.getMap3DViewAsync(this);

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        requestLocationPermissions();
        setupSearch();
        setupExtraFeatures();
    }

    private void requestLocationPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
             locationPermissionRequest.launch(new String[] {
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            });
        }
    }

    private void enableMyLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
                if (location != null) {
                    lastKnownLocation = location;
                    if (googleMap3D != null) {
                        flyToLocation(new LatLngAltitude(location.getLatitude(), location.getLongitude(), 100.0), "My Location");
                    }
                }
            });
        }
    }

    private void setupExtraFeatures() {
        findViewById(R.id.myLocationButton).setOnClickListener(v -> enableMyLocation());
        
        findViewById(R.id.layersButton).setOnClickListener(v -> {
            androidx.appcompat.widget.PopupMenu popup = new androidx.appcompat.widget.PopupMenu(this, v);
            popup.getMenu().add("Standard 3D");
            popup.getMenu().add("Satellite");
            popup.getMenu().add("Terrain");
            popup.setOnMenuItemClickListener(item -> {
                // Note: Standard Maps SDK handles map types. 
                // Maps3D is primarily photorealistic 3D.
                Toast.makeText(this, item.getTitle() + " selected", Toast.LENGTH_SHORT).show();
                return true;
            });
            popup.show();
        });
    }

    private void updateDistance(LatLngAltitude target) {
        if (lastKnownLocation != null) {
            float[] results = new float[1];
            Location.distanceBetween(lastKnownLocation.getLatitude(), lastKnownLocation.getLongitude(),
                    target.getLatitude(), target.getLongitude(), results);
            
            float distanceInMeters = results[0];
            String distanceStr;
            if (distanceInMeters > 1000) {
                distanceStr = String.format("%.2f km", distanceInMeters / 1000);
            } else {
                distanceStr = String.format("%.0f m", distanceInMeters);
            }

            TextView distanceText = findViewById(R.id.distanceText);
            distanceText.setText("Distance to result: " + distanceStr);
            findViewById(R.id.distanceCard).setVisibility(View.VISIBLE);
        }
    }

    private void setupSearch() {
        EditText searchEditText = findViewById(R.id.searchEditText);
        ImageButton searchButton = findViewById(R.id.searchButton);

        searchButton.setOnClickListener(v -> {
            String query = searchEditText.getText().toString().trim();
            if (!query.isEmpty()) {
                performNominatimSearch(query);
            }
        });

        searchEditText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                String query = searchEditText.getText().toString().trim();
                if (!query.isEmpty()) {
                    performNominatimSearch(query);
                }
                return true;
            }
            return false;
        });
    }

    private void performNominatimSearch(String query) {
        executorService.execute(() -> {
            try {
                String encodedQuery = URLEncoder.encode(query, "UTF-8");
                String urlString = "https://nominatim.openstreetmap.org/search?q=" + encodedQuery + "&format=json&limit=1";
                URL url = new URL(urlString);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setRequestProperty("User-Agent", "GoogleMapsReplica-Android-App");

                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                }
                reader.close();

                JSONArray jsonArray = new JSONArray(response.toString());
                if (jsonArray.length() > 0) {
                    JSONObject firstResult = jsonArray.getJSONObject(0);
                    double lat = firstResult.getDouble("lat");
                    double lon = firstResult.getDouble("lon");
                    String displayName = firstResult.getString("display_name");
                    String shortName = displayName.split(",")[0];

                    mainHandler.post(() -> {
                        if (googleMap3D != null) {
                            flyToLocation(new LatLngAltitude(lat, lon, 100.0), shortName);
                        }
                    });
                } else {
                    mainHandler.post(() -> Toast.makeText(MainActivity.this, "No places found", Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                e.printStackTrace();
                mainHandler.post(() -> Toast.makeText(MainActivity.this, "Search error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void flyToLocation(LatLngAltitude target, String name) {
        Camera targetCamera = new Camera(target, 0.0, 45.0, 0.0, 500.0);
        googleMap3D.flyCameraTo(new FlyToOptions(targetCamera, 2000L));

        MarkerOptions markerOptions = new MarkerOptions();
        markerOptions.setPosition(target);
        markerOptions.setLabel(name != null ? name : "Search Result");
        googleMap3D.addMarker(markerOptions);

        updateDistance(target);
    }

    @Override
    public void onMap3DViewReady(GoogleMap3D map3D) {
        this.googleMap3D = map3D;
        
        // Target: Eiffel Tower Coordinates
        LatLngAltitude eiffelTower = new LatLngAltitude(48.8584, 2.2945, 100.0);
        flyToLocation(eiffelTower, "Eiffel Tower");
    }

    @Override
    public void onError(Exception e) {
        Toast.makeText(this, "Map3D Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (map3DView != null) { map3DView.onStart(); }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (map3DView != null) { map3DView.onResume(); }
    }

    @Override
    protected void onPause() {
        if (map3DView != null) { map3DView.onPause(); }
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (map3DView != null) { map3DView.onStop(); }
        super.onStop();
        if (isFinishing()) {
            executorService.shutdown();
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (map3DView != null) { map3DView.onLowMemory(); }
    }

    @Override
    protected void onDestroy() {
        if (map3DView != null) { map3DView.onDestroy(); }
        super.onDestroy();
        executorService.shutdownNow();
    }
}

