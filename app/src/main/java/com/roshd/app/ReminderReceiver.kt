package com.roshd.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent?
    ) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            schedule(context)
            return
        }

        val store = RoshdStore(context)

        if (!store.getBoolean("notifications_enabled", true)) return
        if (!store.getBoolean("health_enabled", true)) return

        val today = store.todayKey()

        val hasHealthEntry = listOf(
            "pulse",
            "pressure",
            "glucose",
            "stress",
            "weight"
        ).any {
            store.health(today, it).isNotBlank()
        }

        if (hasHealthEntry) return

        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "یادآوری رشد",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }

        val open = PendingIntent.getActivity(
            context,
            3101,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 23) {
                    PendingIntent.FLAG_IMMUTABLE
                } else {
                    0
                }
        )

        val builder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.app.Notification.Builder(context, CHANNEL_ID)
            } else {
                android.app.Notification.Builder(context)
            }

        val language = store.language()

        val title = when (language) {
            1 -> "تذكير ROSHD"
            2 -> "ROSHD reminder"
            else -> "یادآوری رشد"
        }

        val body = when (language) {
            1 ->
                "لم تسجل قياساً صحياً اليوم. افتح قسم الصحة إذا كنت ترغب في التسجيل."

            2 ->
                "You have not logged a health measurement today. Open the Health section if you plan to record one."

            else ->
                "امروز هنوز اطلاعات سلامتی ثبت نکردی؛ در صورت تمایل بخش سلامتی را به‌روزرسانی کن."
        }

        manager.notify(
            3101,
            builder
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
        )
    }

    companion object {
        private const val CHANNEL_ID = "roshd_daily_reminder"

        fun schedule(context: Context) {
            val intent = Intent(
                context,
                ReminderReceiver::class.java
            )

            val pending = PendingIntent.getBroadcast(
                context,
                3101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 23) {
                        PendingIntent.FLAG_IMMUTABLE
                    } else {
                        0
                    }
            )

            val calendar = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 20)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)

                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }

            val alarm = context.getSystemService(
                Context.ALARM_SERVICE
            ) as AlarmManager

            alarm.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                AlarmManager.INTERVAL_DAY,
                pending
            )
        }
    }
}
