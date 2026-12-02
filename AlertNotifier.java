package com.example.weatherapp;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

// Setting up notification channels, checking permission, and posting alert notifications
public class AlertsNotifier {
    public static final String CHANNEL_ID = "severe_weather_alerts";
    private static final String CHANNEL_NAME ="Severe Weather Alerts";
    private static final String CHANNEL_DESC = "Notifications for active severe weather alerts";

    // High-Importance notification channel
    public static void createNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription(CHANNEL_DESC);
            channel.enableVibration(true);

            // Retrieve the system NotificationManager
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    // Checks POST_NOTIFICATIONS permission
    public static boolean hasNotificationPermission(Context context){
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU){
            return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    // Build and Display (opens SevereAlertsActivity on tap)
    public static void sendWeatherAlert(Context context, int notificationId, String cityName, String alertTitle, String alertDetails) {
        // Notification channel exists before posting
        createNotificationChannel(context);

        if (!hasNotificationPermission(context)) {
            return;
        }

        // Create an Intent to launch SevereAlertsActivity when the notification is tapped
        Intent tapIntent = new Intent(context, SevereAlertsActivity.class);
        tapIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(context, notificationId, tapIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Combine city and alert title for a clear notification header
        String title = cityName + ": " + alertTitle;

        // Build the notification with big-text expansion and high-priority alarm styling
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(alertDetails)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(alertDetails))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);
    }
}
