package com.familycare.notification

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.familycare.HomeActivity
import com.familycare.R

/**
 * Displays a local medication reminder notification when an [AlarmManager] trigger fires
 * and schedules the next day's occurrence if still within the medication's active window.
 */
class MedicationAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val medId = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_MED_ID).orEmpty()
        val medName = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_MED_NAME).orEmpty()
        val dosage = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_DOSAGE).orEmpty()
        val mealTiming = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_MEAL_TIMING).orEmpty()
        val note = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_NOTE).orEmpty()
        val time = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_TIME).orEmpty()
        val startDate = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_START_DATE).orEmpty()
        val endDate = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_END_DATE).orEmpty()

        if (medId.isBlank() || medName.isBlank()) return

        MedicationAlarmScheduler.ensureNotificationChannel(context)

        val details = listOf(dosage, mealTiming, note)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" • ")

        val contentText = details.ifBlank {
            if (time.isNotBlank()) "Đã đến giờ uống thuốc lúc $time" else "Đã đến giờ uống thuốc"
        }

        val openAppIntent = Intent(context, HomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val requestCode = MedicationAlarmScheduler.buildRequestCode(medId, time)
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, MedicationAlarmScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pill)
            .setContentTitle("Đến giờ uống thuốc: $medName")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        val canNotify = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        if (canNotify) {
            try {
                NotificationManagerCompat.from(context).notify(requestCode, notification)
            } catch (_: SecurityException) {
                // Permission was revoked; skip notification safely.
            }
        }

        // Re-arm for tomorrow since setExactAndAllowWhileIdle fires once.
        MedicationAlarmScheduler.scheduleNextOccurrence(
            context = context,
            medId = medId,
            medName = medName,
            dosage = dosage,
            mealTiming = mealTiming,
            note = note,
            time = time,
            startDate = startDate,
            endDate = endDate
        )
    }
}
