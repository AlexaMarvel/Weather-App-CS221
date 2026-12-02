package com.example.weatherapp;

// Make sure to switch package before using

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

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

public class MainActivity extends AppCompatActivity {

    // names for our saved data slots on the phone
    private static final String PREF_NAME = "WeatherAppPrefs";
    private static final String KEY_CITIES_JSON = "saved_cities";
    private static final String KEY_CURRENT_CITY = "current_city";
    private static final String KEY_IS_CELSIUS = "is_celsius";

    // variables for all the buttons, text boxes, and labels on screen
    private LinearLayout mainRootLayout;
    private EditText etSearchCity;
    private Spinner spinnerSavedCities;
    private Button btnSearchCity, btnUnitToggle, btnRefresh, btnToLocations, btnToAlerts;
    private TextView tvCityName, tvTemperature, tvDescription, tvDetails;

    // stuff for saving data, making internet calls, and running background tasks
    private SharedPreferences prefs;
    private final OkHttpClient httpClient = new OkHttpClient();
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // load the layout xml onto the screen
        setContentView(R.layout.activity_main);

        // open up our saved phone storage
        prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);

        // hook up our java variables to the actual views in the xml
        mainRootLayout = findViewById(R.id.mainRootLayout);
        etSearchCity = findViewById(R.id.etSearchCity);
        btnSearchCity = findViewById(R.id.btnSearchCity);
        spinnerSavedCities = findViewById(R.id.spinnerSavedCities);
        btnUnitToggle = findViewById(R.id.btnUnitToggle);
        btnRefresh = findViewById(R.id.btnRefresh);
        btnToLocations = findViewById(R.id.btnToLocations);
        btnToAlerts = findViewById(R.id.btnToAlerts);

        tvCityName = findViewById(R.id.tvCityName);
        tvTemperature = findViewById(R.id.tvTemperature);
        tvDescription = findViewById(R.id.tvDescription);
        tvDetails = findViewById(R.id.tvDetails);

        // load the dropdown list and fix the F/C button text
        setupCitySpinner();
        updateUnitButtonText();

        // what happens when you tap the search button
        btnSearchCity.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String query = etSearchCity.getText().toString().trim();
                // yell at the user if the box is blank
                if (query.isEmpty()) {
                    Toast.makeText(MainActivity.this, "Please enter a city name", Toast.LENGTH_SHORT).show();
                    return;
                }
                fetchWeather(query);
            }
        });

        // flip between fahrenheit and celsius when tapped
        btnUnitToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean currentlyCelsius = prefs.getBoolean(KEY_IS_CELSIUS, false);
                // save the opposite of whatever it currently is
                prefs.edit().putBoolean(KEY_IS_CELSIUS, !currentlyCelsius).apply();
                updateUnitButtonText();

                // reload the weather so the numbers update
                String activeCity = getCurrentCity();
                if (!activeCity.isEmpty()) {
                    fetchWeather(activeCity);
                }
            }
        });

        // re-fetch the weather for whatever city we are currently looking at
        btnRefresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String activeCity = getCurrentCity();
                if (activeCity.isEmpty()) {
                    Toast.makeText(MainActivity.this, "Search for a city first", Toast.LENGTH_SHORT).show();
                    return;
                }
                fetchWeather(activeCity);
            }
        });

        // placeholder buttons for the other two screens we'll build next
        btnToLocations.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(MainActivity.this, "Ready to connect LocationActivity next", Toast.LENGTH_SHORT).show();
            }
        });

        btnToAlerts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(MainActivity.this, "Ready to connect SevereAlertsActivity next", Toast.LENGTH_SHORT).show();
            }
        });

        // if we already have a city saved from last time, load its weather right away
        String savedActiveCity = getCurrentCity();
        if (!savedActiveCity.isEmpty()) {
            fetchWeather(savedActiveCity);
        }
    }

    // pulls our saved cities out of phone storage as a list
    private List<String> getSavedCities() {
        List<String> cities = new ArrayList<>();
        String rawJson = prefs.getString(KEY_CITIES_JSON, null);
        // nothing saved yet, just return an empty list
        if (rawJson == null) {
            return cities;
        }

        // unpack the saved text back into individual city names
        try {
            JSONArray jsonArray = new JSONArray(rawJson);
            for (int i = 0; i < jsonArray.length(); i++) {
                cities.add(jsonArray.getString(i));
            }
        } catch (Exception ignored) {
        }
        return cities;
    }

    // adds a city to our saved list if it's not already in there
    private void saveCityIfNew(String cityName) {
        List<String> cities = getSavedCities();
        for (String existing : cities) {
            // already have this one, just make it active and refresh the dropdown
            if (existing.equalsIgnoreCase(cityName)) {
                setCurrentCity(existing);
                setupCitySpinner();
                return;
            }
        }
        // brand new city, add it and save the whole list back to storage
        cities.add(cityName);
        JSONArray updatedArray = new JSONArray(cities);
        prefs.edit().putString(KEY_CITIES_JSON, updatedArray.toString()).apply();
        setCurrentCity(cityName);
        setupCitySpinner();
    }

    // grabs whichever city we're currently viewing
    private String getCurrentCity() {
        return prefs.getString(KEY_CURRENT_CITY, "");
    }

    // remembers which city we're currently viewing
    private void setCurrentCity(String city) {
        prefs.edit().putString(KEY_CURRENT_CITY, city).apply();
    }

    // fills up the dropdown menu with our saved cities
    private void setupCitySpinner() {
        final List<String> cities = getSavedCities();

        // if no cities are saved yet, show a placeholder message in the dropdown
        if (cities.isEmpty()) {
            List<String> emptyPlaceholder = new ArrayList<>();
            emptyPlaceholder.add("No saved cities yet");
            ArrayAdapter<String> emptyAdapter = new ArrayAdapter<>(
                    this,
                    android.R.layout.simple_spinner_item,
                    emptyPlaceholder
            );
            emptyAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinnerSavedCities.setAdapter(emptyAdapter);
            spinnerSavedCities.setOnItemSelectedListener(null);
            return;
        }

        // feed our city list into the dropdown
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                cities
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerSavedCities.setAdapter(adapter);

        // make sure the dropdown highlights the city we're currently looking at
        String activeCity = getCurrentCity();
        int savedIndex = -1;
        for (int i = 0; i < cities.size(); i++) {
            if (cities.get(i).equalsIgnoreCase(activeCity)) {
                savedIndex = i;
                break;
            }
        }
        if (savedIndex >= 0) {
            spinnerSavedCities.setSelection(savedIndex, false);
        }

        // fetch new weather whenever the user picks a different city from the dropdown
        spinnerSavedCities.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String chosenCity = cities.get(position);
                if (!chosenCity.equalsIgnoreCase(getCurrentCity())) {
                    setCurrentCity(chosenCity);
                    fetchWeather(chosenCity);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    // changes the button text to match F or C
    private void updateUnitButtonText() {
        boolean isCelsius = prefs.getBoolean(KEY_IS_CELSIUS, false);
        btnUnitToggle.setText(isCelsius ? "Unit: °C" : "Unit: °F");
    }

    // goes online to get the weather (runs in the background so the app doesn't freeze)
    private void fetchWeather(final String city) {
        executorService.execute(new Runnable() {
            @Override
            public void run() {
                Response geoResponse = null;
                Response weatherResponse = null;
                try {
                    boolean isCelsius = prefs.getBoolean(KEY_IS_CELSIUS, false);
                    // make the city name safe for a web link (like turning spaces into %20)
                    String encodedCity = URLEncoder.encode(city, "UTF-8");

                    // first, ask the api for the city's latitude and longitude
                    String geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name="
                            + encodedCity + "&count=1&language=en&format=json";

                    Request geoRequest = new Request.Builder().url(geoUrl).build();
                    geoResponse = httpClient.newCall(geoRequest).execute();

                    if (!geoResponse.isSuccessful() || geoResponse.body() == null) {
                        showToast("Could not look up city (HTTP " + geoResponse.code() + ")");
                        return;
                    }

                    // read the coordinates out of the reply
                    JSONObject geoJson = new JSONObject(geoResponse.body().string());
                    JSONArray results = geoJson.optJSONArray("results");
                    if (results == null || results.length() == 0) {
                        showToast("City not found: " + city);
                        return;
                    }

                    JSONObject location = results.getJSONObject(0);
                    double lat = location.getDouble("latitude");
                    double lon = location.getDouble("longitude");
                    String displayCityName = location.optString("name", city);

                    // second, use those coordinates to get the actual weather
                    String tempUnit = isCelsius ? "celsius" : "fahrenheit";
                    String windUnit = isCelsius ? "ms" : "mph";
                    String weatherUrl = String.format(
                            Locale.US,
                            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                                    + "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
                                    + "&temperature_unit=%s&wind_speed_unit=%s",
                            lat, lon, tempUnit, windUnit
                    );

                    Request weatherRequest = new Request.Builder().url(weatherUrl).build();
                    weatherResponse = httpClient.newCall(weatherRequest).execute();

                    if (!weatherResponse.isSuccessful() || weatherResponse.body() == null) {
                        showToast("Weather request failed (HTTP " + weatherResponse.code() + ")");
                        return;
                    }

                    // send the raw weather data to get put on screen
                    updateWeatherUI(weatherResponse.body().string(), displayCityName, isCelsius);

                } catch (IOException e) {
                    showToast("Network error: " + e.getMessage());
                } catch (Exception e) {
                    showToast("Error reading weather data");
                } finally {
                    // clean up our web connections so we don't leak memory
                    if (geoResponse != null) geoResponse.close();
                    if (weatherResponse != null) weatherResponse.close();
                }
            }
        });
    }

    // unpacks the weather data and updates everything on the screen
    private void updateWeatherUI(String jsonString, final String cityName, boolean isCelsius) throws Exception {
        JSONObject root = new JSONObject(jsonString);
        JSONObject current = root.getJSONObject("current");

        // pull out the numbers we care about
        double temp = current.getDouble("temperature_2m");
        int humidity = current.optInt("relative_humidity_2m", 0);
        double windSpeed = current.optDouble("wind_speed_10m", 0.0);
        final int weatherCode = current.optInt("weather_code", 0);

        // turn the weather number code into readable words and format the text
        final String conditionLabel = getConditionText(weatherCode);
        String unitSymbol = isCelsius ? "°C" : "°F";
        String windSymbol = isCelsius ? "m/s" : "mph";

        final String formattedTemp = String.format(Locale.getDefault(), "%.0f%s", temp, unitSymbol);
        final String formattedDetails = String.format(
                Locale.getDefault(),
                "Humidity: %d%% | Wind: %.1f %s",
                humidity, windSpeed, windSymbol
        );

        // jump back to the main screen thread because background threads aren't allowed to touch the UI
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                saveCityIfNew(cityName);
                applyDynamicBackground(weatherCode);
                tvCityName.setText(cityName);
                tvTemperature.setText(formattedTemp);
                tvDescription.setText(conditionLabel);
                tvDetails.setText(formattedDetails);
                etSearchCity.setText("");
            }
        });
    }

    // swaps the background image or color gradient depending on the weather
    private void applyDynamicBackground(int weatherCode) {
        String drawableName = "bg_default";
        int topColor = Color.parseColor("#37474F");
        int bottomColor = Color.parseColor("#102027");

        // pick the right theme for storms, rain, snow, clouds, or clear skies
        if (weatherCode >= 95) {
            drawableName = "bg_storm";
            topColor = Color.parseColor("#311B92");
            bottomColor = Color.parseColor("#0D0D1A");
        } else if ((weatherCode >= 51 && weatherCode <= 67) || (weatherCode >= 80 && weatherCode <= 82)) {
            drawableName = "bg_rain";
            topColor = Color.parseColor("#1565C0");
            bottomColor = Color.parseColor("#0D253F");
        } else if ((weatherCode >= 71 && weatherCode <= 77) || (weatherCode >= 85 && weatherCode <= 86)) {
            drawableName = "bg_snow";
            topColor = Color.parseColor("#90CAF9");
            bottomColor = Color.parseColor("#455A64");
        } else if (weatherCode == 2 || weatherCode == 3 || weatherCode == 45 || weatherCode == 48) {
            drawableName = "bg_cloudy";
            topColor = Color.parseColor("#607D8B");
            bottomColor = Color.parseColor("#263238");
        } else if (weatherCode == 0 || weatherCode == 1) {
            drawableName = "bg_clear";
            topColor = Color.parseColor("#0288D1");
            bottomColor = Color.parseColor("#00ACC1");
        }

        // use a matching picture if we added one, otherwise just draw a color fade
        int resId = getResources().getIdentifier(drawableName, "drawable", getPackageName());
        if (resId != 0) {
            mainRootLayout.setBackgroundResource(resId);
        } else {
            GradientDrawable gradient = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{topColor, bottomColor}
            );
            mainRootLayout.setBackground(gradient);
        }
    }

    // translates open-meteo's number codes into plain english
    private String getConditionText(int code) {
        if (code == 0) return "Clear Sky";
        if (code == 1 || code == 2) return "Partly Cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Foggy";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Rain Showers";
        if (code >= 85 && code <= 86) return "Snow Showers";
        if (code >= 95) return "Thunderstorm";
        return "Clear";
    }

    // quick helper to pop up a little message at the bottom of the screen
    private void showToast(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    // shut down our background worker when the app closes
    @Override
    protected void onDestroy() {
        super.onDestroy();
        executorService.shutdown();
    }
}
