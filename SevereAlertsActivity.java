package com.example.weatherapp;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class SevereAlertsActivity extends AppCompatActivity {

    // shared names for saved phone data so it matches main activity
    public static final String PREF_NAME = "WeatherAppPrefs";
    public static final String KEY_CURRENT_CITY = "current_city";
    public static final String KEY_IS_CELSIUS = "is_celsius";

    // keys for remembering which severe alert checkboxes are turned on
    public static final String KEY_ALERT_STORM = "alert_storm";
    public static final String KEY_ALERT_RAIN = "alert_rain";
    public static final String KEY_ALERT_SNOW = "alert_snow";
    public static final String KEY_ALERT_WIND = "alert_wind";

    // ids for notifications, repeating alarms, and how often we check the api
    public static final String CHANNEL_ID = "severe_weather_alerts_channel";
    public static final int NOTIFICATION_ID = 22101;
    private static final int ALARM_REQUEST_CODE = 22102;
    private static final long CHECK_INTERVAL_MS = AlarmManager.INTERVAL_HALF_HOUR;

    // shared media player for the siren so we can stop it from anywhere
    private static MediaPlayer sirenPlayer;

    // variables for all the checkboxes, buttons, and status text on screen
    private CheckBox cbThunderstorm, cbRainFlood, cbSnowWinter, cbHighWind;
    private Button btnSaveAlertPrefs, btnTestAlert, btnStopSiren, btnBackToMain;
    private TextView tvActiveAlertCity, tvAlertStatus;

    // saved phone storage
    private SharedPreferences prefs;

    // asks the user for notification permission on newer android versions
    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    Toast.makeText(this, "Notification permission granted", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "Notifications disabled in system settings", Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // load the severe alerts layout onto the screen
        setContentView(R.layout.activity_severe_alerts);

        // open up saved phone storage and make sure our notification channel exists
        prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        createNotificationChannel(this);

        // hook up our java variables to the views in the xml
        tvActiveAlertCity = findViewById(R.id.tvActiveAlertCity);
        tvAlertStatus = findViewById(R.id.tvAlertStatus);

        cbThunderstorm = findViewById(R.id.cbThunderstorm);
        cbRainFlood = findViewById(R.id.cbRainFlood);
        cbSnowWinter = findViewById(R.id.cbSnowWinter);
        cbHighWind = findViewById(R.id.cbHighWind);

        btnSaveAlertPrefs = findViewById(R.id.btnSaveAlertPrefs);
        btnTestAlert = findViewById(R.id.btnTestAlert);
        btnStopSiren = findViewById(R.id.btnStopSiren);
        btnBackToMain = findViewById(R.id.btnBackToMain);

        // show which city we are currently watching for bad weather
        String activeCity = prefs.getString(KEY_CURRENT_CITY, "");
        tvActiveAlertCity.setText(
                activeCity.isEmpty()
                        ? "Monitoring: No active city selected yet"
                        : "Monitoring: " + activeCity
        );

        // restore saved checkboxes, ask for alert permission if needed, and start the alarm
        loadSavedCheckboxes();
        requestNotificationPermissionIfNeeded();
        scheduleAlertAlarm(this);

        // save checkbox picks and make sure the background alarm is scheduled
        btnSaveAlertPrefs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveCheckboxes();
                scheduleAlertAlarm(SevereAlertsActivity.this);
                tvAlertStatus.setText("Status: Saved alert settings & scheduled periodic API check.");
                Toast.makeText(SevereAlertsActivity.this, "Alert preferences saved", Toast.LENGTH_SHORT).show();
            }
        });

        // fire a fake severe weather alert right away so we can test the notification and siren
        btnTestAlert.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveCheckboxes();
                String cityLabel = activeCity.isEmpty() ? "Carbondale" : activeCity;
                triggerSevereAlert(
                        SevereAlertsActivity.this,
                        "Test Severe Alert — " + cityLabel,
                        "Simulated severe weather alert triggered for testing notification and siren."
                );
                tvAlertStatus.setText("Status: Test alert fired for " + cityLabel + ". Tap Stop Siren if needed.");
            }
        });

        // shut off the siren if it's playing
        btnStopSiren.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopSiren();
                tvAlertStatus.setText("Status: Siren stopped.");
            }
        });

        // head back to the main weather screen
        btnBackToMain.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(SevereAlertsActivity.this, MainActivity.class);
                startActivity(intent);
                finish();
            }
        });
    }

    // loads saved alert checkbox states from storage (with sensible defaults)
    private void loadSavedCheckboxes() {
        cbThunderstorm.setChecked(prefs.getBoolean(KEY_ALERT_STORM, true));
        cbRainFlood.setChecked(prefs.getBoolean(KEY_ALERT_RAIN, true));
        cbSnowWinter.setChecked(prefs.getBoolean(KEY_ALERT_SNOW, true));
        cbHighWind.setChecked(prefs.getBoolean(KEY_ALERT_WIND, false));
    }

    // writes the current checkbox choices into shared preferences
    private void saveCheckboxes() {
        prefs.edit()
                .putBoolean(KEY_ALERT_STORM, cbThunderstorm.isChecked())
                .putBoolean(KEY_ALERT_RAIN, cbRainFlood.isChecked())
                .putBoolean(KEY_ALERT_SNOW, cbSnowWinter.isChecked())
                .putBoolean(KEY_ALERT_WIND, cbHighWind.isChecked())
                .apply();
    }

    // android 13+ requires runtime permission before showing notifications
    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    // sets up the high-priority notification channel on android 8+
    public static void createNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Severe Weather Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Notifications when severe weather thresholds are met");
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    // schedules a repeating alarm to check open-meteo every 30 minutes
    public static void scheduleAlertAlarm(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        Intent intent = new Intent(context, SevereAlertReceiver.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        long triggerAtMillis = SystemClock.elapsedRealtime() + CHECK_INTERVAL_MS;
        alarmManager.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtMillis,
                CHECK_INTERVAL_MS,
                pendingIntent
        );
    }

    // plays a custom raw siren if one exists, otherwise falls back to the default alarm/ringtone
    public static synchronized void playSiren(Context context) {
        stopSiren();
        try {
            Uri soundUri = null;
            int rawSirenId = context.getResources().getIdentifier("severe_siren", "raw", context.getPackageName());
            if (rawSirenId != 0) {
                soundUri = Uri.parse("android.resource://" + context.getPackageName() + "/" + rawSirenId);
            } else {
                soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                if (soundUri == null) {
                    soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
                }
            }

            if (soundUri == null) return;

            sirenPlayer = new MediaPlayer();
            sirenPlayer.setAudioAttributes(
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
            );
            sirenPlayer.setDataSource(context.getApplicationContext(), soundUri);
            sirenPlayer.setLooping(false);
            sirenPlayer.prepare();
            sirenPlayer.start();
            // clean up automatically once the sound finishes playing
            sirenPlayer.setOnCompletionListener(mp -> stopSiren());
        } catch (Exception ignored) {
            stopSiren();
        }
    }

    // safely stops and releases the media player so audio doesn't keep running
    public static synchronized void stopSiren() {
        if (sirenPlayer != null) {
            try {
                if (sirenPlayer.isPlaying()) {
                    sirenPlayer.stop();
                }
                sirenPlayer.release();
            } catch (Exception ignored) {
            }
            sirenPlayer = null;
        }
    }

    // posts the severe weather notification and starts the siren
    public static void triggerSevereAlert(Context context, String title, String message) {
        createNotificationChannel(context);

        // tapping the notification opens back into severe alerts
        Intent openIntent = new Intent(context, SevereAlertsActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, builder.build());
        }

        playSiren(context);
    }

    // receiver triggered by alarm manager to check current weather in the background
    public static class SevereAlertReceiver extends BroadcastReceiver {
        private static final ExecutorService alertExecutor = Executors.newSingleThreadExecutor();
        private static final OkHttpClient client = new OkHttpClient();

        @Override
        public void onReceive(Context context, Intent intent) {
            final Context appContext = context.getApplicationContext();
            // hop onto a background thread so we don't block the receiver
            alertExecutor.execute(() -> checkWeatherForAlerts(appContext));
        }

        // looks up the active city's weather and fires an alert if a checked condition matches
        private void checkWeatherForAlerts(Context context) {
            SharedPreferences sp = context.getSharedPreferences(PREF_NAME, MODE_PRIVATE);
            String city = sp.getString(KEY_CURRENT_CITY, "");
            if (city == null || city.trim().isEmpty()) return;

            boolean watchStorm = sp.getBoolean(KEY_ALERT_STORM, true);
            boolean watchRain = sp.getBoolean(KEY_ALERT_RAIN, true);
            boolean watchSnow = sp.getBoolean(KEY_ALERT_SNOW, true);
            boolean watchWind = sp.getBoolean(KEY_ALERT_WIND, false);

            // nothing to watch for, skip the network call
            if (!watchStorm && !watchRain && !watchSnow && !watchWind) return;

            Response geoResp = null;
            Response weatherResp = null;
            try {
                boolean isCelsius = sp.getBoolean(KEY_IS_CELSIUS, false);
                String encodedCity = URLEncoder.encode(city.trim(), "UTF-8");

                // first get latitude and longitude for the city
                String geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name="
                        + encodedCity + "&count=1&language=en&format=json";

                geoResp = client.newCall(new Request.Builder().url(geoUrl).build()).execute();
                if (!geoResp.isSuccessful() || geoResp.body() == null) return;

                JSONObject geoJson = new JSONObject(geoResp.body().string());
                JSONArray results = geoJson.optJSONArray("results");
                if (results == null || results.length() == 0) return;

                JSONObject loc = results.getJSONObject(0);
                double lat = loc.getDouble("latitude");
                double lon = loc.getDouble("longitude");
                String displayName = loc.optString("name", city);

                // next fetch current weather conditions using the saved unit preference
                String tempUnit = isCelsius ? "celsius" : "fahrenheit";
                String windUnit = isCelsius ? "ms" : "mph";
                String weatherUrl = String.format(
                        Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                                + "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
                                + "&temperature_unit=%s&wind_speed_unit=%s",
                        lat, lon, tempUnit, windUnit
                );

                weatherResp = client.newCall(new Request.Builder().url(weatherUrl).build()).execute();
                if (!weatherResp.isSuccessful() || weatherResp.body() == null) return;

                JSONObject current = new JSONObject(weatherResp.body().string()).getJSONObject("current");
                int weatherCode = current.optInt("weather_code", 0);
                double windSpeed = current.optDouble("wind_speed_10m", 0.0);
                double windThreshold = isCelsius ? 11.0 : 25.0;

                // see if the current weather matches any enabled alert checkbox
                String matchedReason = null;
                if (watchStorm && weatherCode >= 95) {
                    matchedReason = "Thunderstorm activity detected (code " + weatherCode + ")";
                } else if (watchRain && ((weatherCode >= 61 && weatherCode <= 67) || (weatherCode >= 80 && weatherCode <= 82))) {
                    matchedReason = "Heavy rain/showers detected (code " + weatherCode + ")";
                } else if (watchSnow && ((weatherCode >= 71 && weatherCode <= 77) || (weatherCode >= 85 && weatherCode <= 86))) {
                    matchedReason = "Snow/winter weather detected (code " + weatherCode + ")";
                } else if (watchWind && windSpeed >= windThreshold) {
                    matchedReason = String.format(Locale.getDefault(), "High wind speed: %.1f %s",
                            windSpeed, isCelsius ? "m/s" : "mph");
                }

                if (matchedReason != null) {
                    triggerSevereAlert(context, "Severe Alert — " + displayName, matchedReason);
                }
            } catch (Exception ignored) {
            } finally {
                // close network connections so they don't leak
                if (geoResp != null) geoResp.close();
                if (weatherResp != null) weatherResp.close();
            }
        }
    }
}
