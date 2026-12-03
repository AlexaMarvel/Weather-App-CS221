package com.example.weatherapp;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

public class WeatherStorage {

    public static final String PREF_NAME = "WeatherAppPrefs";

    //Weather & location keys
    public static final String KEY_CITIES_JSON = "saved_cities";
    public static final String KEY_CURRENT_CITY = "current_city";
    public static final String KEY_IS_CELSIUS = "is_celsius";

    //Severe alert preference keys
    public static final String KEY_ALERT_STORM = "alert_storm";
    public static final String KEY_ALERT_RAIN = "alert_rain";
    public static final String KEY_ALERT_SNOW = "alert_snow";
    public static final String KEY_ALERT_WIND = "alert_wind";

    private final SharedPreferences prefs;

    public WeatherStorage(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    //Active & Saved Cities

    public String getCurrentCity() {
        String city = prefs.getString(KEY_CURRENT_CITY, "");
        return city != null ? city : "";
    }

    public void setCurrentCity(String cityName) {
        String safeCity = cityName != null ? cityName.trim() : "";
        prefs.edit().putString(KEY_CURRENT_CITY, safeCity).apply();
    }

    public List<String> getSavedCities() {
        List<String> cities = new ArrayList<>();
        String rawJson = prefs.getString(KEY_CITIES_JSON, null);
        if (rawJson == null || rawJson.isEmpty()) {
            return cities;
        }
        try {
            JSONArray array = new JSONArray(rawJson);
            for (int i = 0; i < array.length(); i++) {
                String city = array.optString(i, "").trim();
                if (!city.isEmpty()) {
                    cities.add(city);
                }
            }
        } catch (Exception ignored) {
        }
        return cities;
    }

    public void saveCities(List<String> cities) {
        List<String> safeList = cities != null ? cities : new ArrayList<>();
        JSONArray array = new JSONArray(safeList);
        prefs.edit().putString(KEY_CITIES_JSON, array.toString()).apply();
    }

    public void addCity(String cityName, boolean makeActive) {
        if (cityName == null || cityName.trim().isEmpty()) {
            return;
        }
        String normalizedInput = cityName.trim();
        List<String> cities = getSavedCities();

        String matchedExisting = null;
        for (String existing : cities) {
            if (existing.equalsIgnoreCase(normalizedInput)) {
                matchedExisting = existing;
                break;
            }
        }

        if (matchedExisting == null) {
            cities.add(normalizedInput);
            saveCities(cities);
            matchedExisting = normalizedInput;
        }

        if (makeActive) {
            setCurrentCity(matchedExisting);
        }
    }

    public void removeCity(String cityName) {
        if (cityName == null || cityName.trim().isEmpty()) {
            return;
        }
        List<String> cities = getSavedCities();
        List<String> updated = new ArrayList<>();
        for (String existing : cities) {
            if (!existing.equalsIgnoreCase(cityName.trim())) {
                updated.add(existing);
            }
        }
        saveCities(updated);

        if (getCurrentCity().equalsIgnoreCase(cityName.trim())) {
            String nextCity = updated.isEmpty() ? "" : updated.get(0);
            setCurrentCity(nextCity);
        }
    }

    // Temperature

    public boolean isCelsius() {
        return prefs.getBoolean(KEY_IS_CELSIUS, false);
    }

    public void setCelsius(boolean isCelsius) {
        prefs.edit().putBoolean(KEY_IS_CELSIUS, isCelsius).apply();
    }

    public boolean toggleCelsius() {
        boolean nextValue = !isCelsius();
        setCelsius(nextValue);
        return nextValue;
    }

    //Severe Weather Alert Preferences

    public boolean isStormAlertEnabled() {
        return prefs.getBoolean(KEY_ALERT_STORM, true);
    }

    public boolean isRainAlertEnabled() {
        return prefs.getBoolean(KEY_ALERT_RAIN, true);
    }

    public boolean isSnowAlertEnabled() {
        return prefs.getBoolean(KEY_ALERT_SNOW, true);
    }

    public boolean isWindAlertEnabled() {
        return prefs.getBoolean(KEY_ALERT_WIND, false);
    }

    public boolean hasAnyAlertEnabled() {
        return isStormAlertEnabled()
                || isRainAlertEnabled()
                || isSnowAlertEnabled()
                || isWindAlertEnabled();
    }

    public void saveAlertPreferences(boolean storm, boolean rain, boolean snow, boolean wind) {
        prefs.edit()
                .putBoolean(KEY_ALERT_STORM, storm)
                .putBoolean(KEY_ALERT_RAIN, rain)
                .putBoolean(KEY_ALERT_SNOW, snow)
                .putBoolean(KEY_ALERT_WIND, wind)
                .apply();
    }
}
