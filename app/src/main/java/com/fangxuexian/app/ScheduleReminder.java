package com.fangxuexian.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

/**
 * 上课提醒：把课程表(星期+时间)转成 AlarmManager 闹钟，到点发通知栏提醒。
 * 数据由 WebView 通过 JS 桥 syncReminders(json) 传入并持久化，开机后自动恢复。
 */
public final class ScheduleReminder {
    private static final String TAG = "FXXReminder";
    public static final String PREFS = "fxx_reminder";
    public static final String KEY_SCHEDULE = "schedule_json";
    public static final String CHANNEL_ID = "fxx_class_reminder";
    private static final String ACTION_REMIND = "com.fangxuexian.app.REMIND";
    private static final String EXTRA_TITLE = "title";
    private static final String EXTRA_TEXT = "text";
    private static final int REQ_BASE = 2000;

    private ScheduleReminder() {}

    /** 保存课程表并重建所有闹钟 */
    public static void sync(Context c, String json) {
        try {
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_SCHEDULE, json).apply();
            rebuild(c, json);
            Log.d(TAG, "sync ok: " + json);
        } catch (Exception e) {
            Log.e(TAG, "sync fail", e);
        }
    }

    /** 从持久化数据重建闹钟（开机后调用） */
    public static void restore(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String json = sp.getString(KEY_SCHEDULE, "");
        if (json != null && !json.isEmpty()) rebuild(c, json);
    }

    private static void rebuild(Context c, String json) {
        cancelAll(c);
        try {
            JSONObject root = new JSONObject(json);
            boolean on = root.optBoolean("remind", false);
            if (!on) return;                       // 提醒关闭：只清闹钟，不设置
            int lead = root.optInt("lead", 30);    // 提前分钟
            JSONArray items = root.optJSONArray("items");
            if (items == null) return;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.getJSONObject(i);
                int day = it.optInt("d");          // 0=周一 ... 6=周日
                String time = it.optString("t");   // HH:MM
                String name = it.optString("n");
                if (day < 0 || day > 6 || time.length() < 5) continue;
                schedule(c, REQ_BASE + i, day, time, lead, name);
            }
        } catch (Exception e) {
            Log.e(TAG, "rebuild fail", e);
        }
    }

    private static void schedule(Context c, int reqCode, int day, String time, int lead, String name) {
        String[] parts = time.split(":");
        int hh, mm;
        try { hh = Integer.parseInt(parts[0]); mm = Integer.parseInt(parts[1]); }
        catch (Exception e) { return; }

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hh);
        cal.set(Calendar.MINUTE, mm);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        // 计算下一个该星期几
        int cur = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7; // 0=周一
        int delta = (day - cur + 7) % 7;
        cal.add(Calendar.DATE, delta);
        // 提前 lead 分钟
        cal.add(Calendar.MINUTE, -lead);
        long trigger = cal.getTimeInMillis();
        if (trigger <= System.currentTimeMillis()) {
            cal.add(Calendar.DATE, 7);             // 已过则顺延一周
            trigger = cal.getTimeInMillis();
        }

        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_REMIND);
        i.putExtra(EXTRA_TITLE, "上课提醒 · " + name);
        i.putExtra(EXTRA_TEXT, "还有 " + lead + " 分钟上课，记得准时到哦");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(c, reqCode, i, flags);

        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
        } else {
            am.setExact(AlarmManager.RTC_WAKEUP, trigger, pi);
        }
        Log.d(TAG, "sched " + name + " day=" + day + " t=" + time + " -> " + cal.getTime());
    }

    private static void cancelAll(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String json = sp.getString(KEY_SCHEDULE, "");
        int count = 0;
        try {
            if (json != null && !json.isEmpty()) {
                JSONObject root = new JSONObject(json);
                JSONArray items = root.optJSONArray("items");
                if (items != null) count = items.length();
            }
        } catch (Exception ignored) {}
        // 多留一些以覆盖历史条目
        for (int k = 0; k < Math.max(count, 40); k++) {
            Intent i = new Intent(c, ReminderReceiver.class);
            i.setAction(ACTION_REMIND);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, REQ_BASE + k, i, flags);
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pi);
        }
    }

    /** 闹钟响：发通知，并顺延下一次 */
    public static final class ReminderReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            String title = intent.getStringExtra(EXTRA_TITLE);
            String text = intent.getStringExtra(EXTRA_TEXT);
            if (title == null) title = "上课提醒";
            if (text == null) text = "马上要上课了";
            showNotification(c, title, text);
            // 顺延下一周同一课
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String json = sp.getString(KEY_SCHEDULE, "");
            if (json != null && !json.isEmpty()) restore(c);
        }
    }

    private static void showNotification(Context c, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "上课提醒", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("课程开始前的到课提醒");
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(c, 3001, open, flags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(c, CHANNEL_ID);
        } else {
            b = new Notification.Builder(c);
        }
        b.setSmallIcon(R.drawable.ic_notification)
         .setContentTitle(title)
         .setContentText(text)
         .setAutoCancel(true)
         .setContentIntent(pi)
         .setPriority(Notification.PRIORITY_HIGH)
         .setDefaults(Notification.DEFAULT_ALL);
        nm.notify((int) (System.currentTimeMillis() % 100000), b.build());
    }

    /** 开机/升级后恢复闹钟 */
    public static final class BootReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String a = intent.getAction();
            if (Intent.ACTION_BOOT_COMPLETED.equals(a)
                    || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)
                    || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(a)) {
                restore(c);
            }
        }
    }
}
