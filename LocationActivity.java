package com.example.weatherapp;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

// Screen for managing saved cities
public class LocationActivity extends AppCompatActivity {

    // SharedPreferences keys matching MainActivity so both screens read/write
    private static final String PREF_NAME = "WeatherAppPrefs";
    private static final String KEY_CITIES_JSON = "saved_cities";
    private static final String KEY_CURRENT_CITY = "current_city";
    private static final int REQUEST_LOCATION_PERMISSION = 101;

    // UI elements
    private EditText etNewCity;
    private Button btnAddCity, btnUseCurrentLocation, btnBackToMain;
    private TextView tvActiveLocationLabel;
    private ListView lvSavedCities;

    // Storage, listAdapter, HTTP client
    private SharedPreferences prefs;
    private ArrayAdapter<String> listAdapter;
    private final List<String> savedCities = new ArrayList<>();
    private final OkHttpClient httpClient = new OkHttpClient();
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_location);

        prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);

        etNewCity = findViewById(R.id.etNewCity);
        btnAddCity = findViewById(R.id.btnAddCity);
        btnUseCurrentLocation = findViewById(R.id.btnUseCurrentLocation);
        btnBackToMain = findViewById(R.id.btnBackToMain);
        tvActiveLocationLabel = findViewById(R.id.tvActiveLocationLabel);
        lvSavedCities = findViewById(R.id.lvSavedCities);

        savedCities.addAll(getSavedCitiesFromPrefs());
        listAdapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_list_item_1,
                savedCities
        );
        lvSavedCities.setAdapter(listAdapter);

        updateActiveLocationBanner();

        btnAddCity.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String cityInput = etNewCity.getText().toString().trim();
                if (cityInput.isEmpty()) {
                    showToast("Enter a city name first");
                    return;
                }
                validateAndAddCity(cityInput);
            }
        });

        btnUseCurrentLocation.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestDeviceLocation();
            }
        });

        btnBackToMain.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        // Tap a city to set it as active and return to MainActivity
        lvSavedCities.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                String selectedCity = savedCities.get(position);
                setActiveCity(selectedCity);
                finish();
            }
        });

        // Long-press a city to delete it from saved locations
        lvSavedCities.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                String cityToRemove = savedCities.get(position);
                removeCity(cityToRemove);
                showToast("Removed " + cityToRemove);
                return true;
            }
        });
    }

    // Confirm city exists via Open-Meteo geocoding API
    private void validateAndAddCity(final String rawCity) {
        executorService.execute(new Runnable() {
            @Override
            public void run() {
                Response response = null;
                try {
                    String encoded = URLEncoder.encode(rawCity, "UTF-8");
                    String url = "https://geocoding-api.open-meteo.com/v1/search?name="
                            + encoded + "&count=1&language=en&format=json";

                    Request request = new Request.Builder().url(url).build();
                    response = httpClient.newCall(request).execute();

                    if (!response.isSuccessful() || response.body() == null) {
                        showToast("Could not verify city (HTTP " + response.code() + ")");
                        return;
                    }

                    JSONObject json = new JSONObject(response.body().string());
                    JSONArray results = json.optJSONArray("results");
                    if (results == null || results.length() == 0) {
                        showToast("City not found: " + rawCity);
                        return;
                    }

                    final String canonicalName = results.getJSONObject(0).optString("name", rawCity);

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            boolean wasAdded = addCityToList(canonicalName, true);
                            etNewCity.setText("");
                            showToast(wasAdded ? "Added " + canonicalName : "Selected " + canonicalName);
                        }
                    });
                } catch (IOException e) {
                    showToast("Network error: " + e.getMessage());
                } catch (Exception e) {
                    showToast("Error verifying city");
                } finally {
                    if (response != null) response.close();
                }
            }
        });
    }

    // Check location permissions and fetch last known location
    private void requestDeviceLocation() {
        boolean hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;

        if (!hasFine && !hasCoarse) {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION},
                    REQUEST_LOCATION_PERMISSION
            );
            return;
        }

        LocationManager locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (locationManager == null) {
            showToast("Location service unavailable");
            return;
        }

        Location lastKnown = getLastKnownLocationSafe(locationManager);
        if (lastKnown == null) {
            showToast("Current location unavailable. Search by city name instead.");
            return;
        }

        reverseGeocodeCoordinates(lastKnown.getLatitude(), lastKnown.getLongitude());
    }

    @android.annotation.SuppressLint("MissingPermission")
    private Location getLastKnownLocationSafe(LocationManager locationManager) {
        try {
            Location loc = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (loc == null) {
                loc = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            }
            if (loc == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                loc = locationManager.getLastKnownLocation(LocationManager.FUSED_PROVIDER);
            }
            return loc;
        } catch (SecurityException e) {
            return null;
        }
    }

    // Resolve coordinates to a city name in background
    private void reverseGeocodeCoordinates(final double lat, final double lon) {
        executorService.execute(new Runnable() {
            @Override
            public void run() {
                String resolvedCity = String.format(Locale.US, "%.2f, %.2f", lat, lon);
                try {
                    if (Geocoder.isPresent()) {
                        Geocoder geocoder = new Geocoder(LocationActivity.this, Locale.getDefault());
                        List<Address> addresses = geocoder.getFromLocation(lat, lon, 1);
                        if (addresses != null && !addresses.isEmpty()) {
                            Address address = addresses.get(0);
                            if (address.getLocality() != null && !address.getLocality().isEmpty()) {
                                resolvedCity = address.getLocality();
                            } else if (address.getSubAdminArea() != null && !address.getSubAdminArea().isEmpty()) {
                                resolvedCity = address.getSubAdminArea();
                            }
                        }
                    }
                } catch (Exception ignored) {
                    // Fall back to formatted coordinates
                }

                final String finalCity = resolvedCity;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        addCityToList(finalCity, true);
                        finish();
                    }
                });
            }
        });
    }

    private List<String> getSavedCitiesFromPrefs() {
        List<String> list = new ArrayList<>();
        String raw = prefs.getString(KEY_CITIES_JSON, null);
        if (raw == null) return list;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                list.add(array.getString(i));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private void persistCities() {
        JSONArray array = new JSONArray(savedCities);
        prefs.edit().putString(KEY_CITIES_JSON, array.toString()).apply();
    }

    // Add a city if not already present; returns true if newly added
    private boolean addCityToList(String cityName, boolean makeActive) {
        boolean alreadyExists = false;
        for (String existing : savedCities) {
            if (existing.equalsIgnoreCase(cityName)) {
                cityName = existing;
                alreadyExists = true;
                break;
            }
        }
        if (!alreadyExists) {
            savedCities.add(cityName);
            persistCities();
            listAdapter.notifyDataSetChanged();
        }
        if (makeActive) {
            setActiveCity(cityName);
        }
        return !alreadyExists;
    }

    private void removeCity(String cityName) {
        savedCities.remove(cityName);
        persistCities();
        listAdapter.notifyDataSetChanged();

        String active = prefs.getString(KEY_CURRENT_CITY, "");
        if (active.equalsIgnoreCase(cityName)) {
            String nextCity = savedCities.isEmpty() ? "" : savedCities.get(0);
            prefs.edit().putString(KEY_CURRENT_CITY, nextCity).apply();
            updateActiveLocationBanner();
        }
    }

    private void setActiveCity(String cityName) {
        prefs.edit().putString(KEY_CURRENT_CITY, cityName).apply();
        updateActiveLocationBanner();
    }

    private void updateActiveLocationBanner() {
        String active = prefs.getString(KEY_CURRENT_CITY, "");
        if (active.isEmpty()) {
            tvActiveLocationLabel.setText("Active Location: None selected");
        } else {
            tvActiveLocationLabel.setText("Active Location: " + active);
        }
    }

    private void showToast(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(LocationActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_LOCATION_PERMISSION) {
            boolean granted = false;
            for (int result : grantResults) {
                if (result == PackageManager.PERMISSION_GRANTED) {
                    granted = true;
                    break;
                }
            }
            if (granted) {
                requestDeviceLocation();
            } else {
                showToast("Location permission denied");
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executorService.shutdownNow();
    }
}
