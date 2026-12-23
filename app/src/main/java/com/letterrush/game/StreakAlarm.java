package com.letterrush.game;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Daily reminder at 18:00: if you have a Letter Rush win streak and have not won today, a notification says so. */
public class StreakAlarm extends BroadcastReceiver {
  static final int FLAG_IMMUTABLE = 0x04000000;

  static void schedule(Context c) {
    try {
      Calendar at = Calendar.getInstance();
      at.set(Calendar.HOUR_OF_DAY, 18); at.set(Calendar.MINUTE, 0); at.set(Calendar.SECOND, 0); at.set(Calendar.MILLISECOND, 0);
      if (at.getTimeInMillis() <= System.currentTimeMillis()) at.add(Calendar.DAY_OF_MONTH, 1);
      PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, StreakAlarm.class), PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
      AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
      am.set(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), pi);
    } catch (Exception e) { }
  }

  @Override public void onReceive(Context c, Intent i) {
    try {
      SharedPreferences p = c.getSharedPreferences("lr", Context.MODE_PRIVATE);
      int n = p.getInt("streak", 0);
      String last = p.getString("streakDay", ""), lang = p.getString("lang", "en");
      String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
      if (n > 0 && !today.equals(last)) notify(c, n, "he".equals(lang));
    } catch (Exception e) { }
    schedule(c);
  }

  static void notify(Context c, int n, boolean he) throws Exception {
    NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    Notification.Builder b;
    if (Build.VERSION.SDK_INT >= 26) {   // notification channel (Android 8+), via reflection: this app compiles against an older SDK
      Class<?> ch = Class.forName("android.app.NotificationChannel");
      Object channel = ch.getConstructor(String.class, CharSequence.class, int.class).newInstance("streak", he ? "תזכורות רצף" : "Streak reminders", 3);
      NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, channel);
      b = (Notification.Builder) Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, "streak");
    } else b = new Notification.Builder(c);
    PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE);
    b.setSmallIcon(c.getApplicationInfo().icon)
     .setContentTitle(he ? "🔥 רצף של " + n + " ימים בסכנה!" : "🔥 Your " + n + "-day streak ends at midnight!")
     .setContentText(he ? "נצחו במשחק מרוץ אותיות היום כדי לשמור עליו." : "Win a Letter Rush game today to keep it alive.")
     .setAutoCancel(true).setContentIntent(open);
    nm.notify(7, b.build());
  }
}
