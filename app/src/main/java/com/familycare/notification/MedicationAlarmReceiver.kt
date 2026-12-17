package com.familycare.notification

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.familycare.R
import com.familycare.data.repository.MedicationRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays a local medication reminder notification when an [AlarmManager] trigger fires
 * and schedules the next day's occurrence if still within the medication's active window.
 */
class MedicationAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val medId = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_MED_ID).orEmpty().trim()
        val rawTime = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_TIME).orEmpty().trim()
        val cachedEntry = MedicationAlarmScheduler.findCachedEntry(appContext, medId, rawTime)

        val familyId = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_FAMILY_ID)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cachedEntry?.familyId?.trim()?.takeIf { it.isNotBlank() }
            ?: SessionManager(appContext).getFamilyId().orEmpty().trim()
        val memberId = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_MEMBER_ID)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cachedEntry?.memberId.orEmpty()
        val medName = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_MED_NAME)
            ?.takeIf { it.isNotBlank() } ?: cachedEntry?.medName.orEmpty()
        val dosage = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_DOSAGE)
            ?.takeIf { it.isNotBlank() } ?: cachedEntry?.dosage.orEmpty()
        val mealTiming = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_MEAL_TIMING)
            ?.takeIf { it.isNotBlank() } ?: cachedEntry?.mealTiming.orEmpty()
        val note = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_NOTE)
            ?.takeIf { it.isNotBlank() } ?: cachedEntry?.note.orEmpty()
        val time = rawTime.ifBlank { cachedEntry?.time.orEmpty() }
        val startDate = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_START_DATE)
            ?.takeIf { it.isNotBlank() } ?: cachedEntry?.startDate.orEmpty()
        val endDate = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_END_DATE)
            ?.takeIf { it.isNotBlank() } ?: cachedEntry?.endDate.orEmpty()

        if (medId.isBlank() || medName.isBlank()) return

        MedicationAlarmScheduler.ensureNotificationChannel(appContext)

        val activityType = MedicationUiHelper.resolveActivityType(mealTiming, note)
        val details = MedicationUiHelper.formatMedicationSubtitle(
            dosage = dosage,
            mealTiming = mealTiming,
            note = note
        )

        val contentText = details.ifBlank {
            when (activityType) {
                MedicationUiHelper.ACTIVITY_VITALS ->
                    if (time.isNotBlank()) "Đã đến giờ sinh hoạt lúc $time" else "Đã đến giờ sinh hoạt"
                MedicationUiHelper.ACTIVITY_FOLLOW_UP ->
                    if (time.isNotBlank()) "Đã đến lịch tái khám lúc $time" else "Đã đến lịch tái khám"
                else ->
                    if (time.isNotBlank()) "Đã đến giờ uống thuốc lúc $time" else "Đã đến giờ uống thuốc"
            }
        }

        val notificationTitle = when (activityType) {
            MedicationUiHelper.ACTIVITY_VITALS -> "Đến giờ sinh hoạt: $medName"
            MedicationUiHelper.ACTIVITY_FOLLOW_UP -> "Lịch tái khám: $medName"
            else -> "Đến giờ uống thuốc: $medName"
        }

        val normalizedTime = MedicationRepository.normalizeTime(time)
        val resolvedTime = normalizedTime.ifBlank { time }
        val notificationId = MedicationAlarmScheduler.buildRequestCode(medId, resolvedTime)
        val scheduledDate = intent.getStringExtra(MedicationAlarmScheduler.EXTRA_SCHEDULED_DATE)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val contentRequestCode = MedicationAlarmScheduler.buildRequestCode(
            medId = medId,
            time = resolvedTime,
            dateKey = scheduledDate,
            actionType = "CONTENT"
        )
        val detailIntent = ReminderAlertDetailActivity.createIntent(
            context = appContext,
            familyId = familyId,
            medId = medId,
            memberId = memberId,
            medName = medName,
            dosage = dosage,
            mealTiming = mealTiming,
            note = note,
            scheduledTime = resolvedTime,
            scheduledDate = scheduledDate,
            notificationId = notificationId
        ).apply {
            action = MedicationAlarmScheduler.ACTION_OPEN_REMINDER_DETAIL
            data = Uri.parse("familycare://reminder/open/$medId/$resolvedTime/$scheduledDate")
        }
        val contentPendingIntent = PendingIntent.getActivity(
            appContext,
            contentRequestCode,
            detailIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        Log.d(
            "ReminderActionDebug",
            "createNotification reminderId=$medId, familyId=$familyId, memberId=$memberId, timeSlot=$resolvedTime, dateKey=$scheduledDate, notificationId=$notificationId, requestCode=$contentRequestCode"
        )

        val notification = NotificationCompat.Builder(appContext, MedicationAlarmScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pill)
            .setContentTitle(notificationTitle)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        val canNotify = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        if (canNotify) {
            try {
                NotificationManagerCompat.from(appContext).notify(notificationId, notification)
            } catch (_: SecurityException) {
                // Permission was revoked; skip notification safely.
            }
        }

        // Re-arm for tomorrow after posting the notification.
        MedicationAlarmScheduler.scheduleNextOccurrence(
            context = appContext,
            familyId = familyId,
            medId = medId,
            memberId = memberId,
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
