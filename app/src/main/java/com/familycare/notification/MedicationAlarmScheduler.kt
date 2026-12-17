package com.familycare.notification

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.familycare.data.model.Medication
import com.familycare.data.repository.MedicationRepository
import com.familycare.util.SessionManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Local medication reminder scheduler backed by [AlarmManager] and [NotificationChannel].
 * Caches active schedules in SharedPreferences so alarms can be restored after device reboot
 * and cleanly cancelled on user sign-out.
 */
object MedicationAlarmScheduler {

    const val CHANNEL_ID = "medication_reminder_channel"
    private const val CHANNEL_NAME = "Nhắc uống thuốc"
    private const val CHANNEL_DESCRIPTION = "Thông báo nhắc nhở đến giờ uống thuốc hằng ngày"

    private const val PREFS_NAME = "medication_alarm_prefs"
    private const val KEY_CACHED_ALARMS = "cached_alarms_json"

    const val ACTION_MEDICATION_ALARM = "com.familycare.ACTION_MEDICATION_ALARM"
    const val ACTION_OPEN_REMINDER_DETAIL = "com.familycare.ACTION_OPEN_REMINDER_DETAIL"
    const val ACTION_SHOW_ALARM_DETAIL = "com.familycare.ACTION_SHOW_ALARM_DETAIL"
    const val EXTRA_FAMILY_ID = "extra_family_id"
    const val EXTRA_MED_ID = "extra_med_id"
    const val EXTRA_MEMBER_ID = "extra_member_id"
    const val EXTRA_MED_NAME = "extra_med_name"
    const val EXTRA_DOSAGE = "extra_dosage"
    const val EXTRA_MEAL_TIMING = "extra_meal_timing"
    const val EXTRA_NOTE = "extra_note"
    const val EXTRA_TIME = "extra_time"
    const val EXTRA_START_DATE = "extra_start_date"
    const val EXTRA_END_DATE = "extra_end_date"
    const val EXTRA_SCHEDULED_DATE = "extra_scheduled_date"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

    internal data class CachedAlarmEntry(
        val familyId: String = "",
        val medId: String,
        val memberId: String = "",
        val medName: String,
        val dosage: String,
        val mealTiming: String,
        val note: String,
        val time: String,
        val startDate: String,
        val endDate: String,
        val daysOfWeek: List<Int> = emptyList()
    )

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.applicationContext
            .getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = CHANNEL_DESCRIPTION
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Synchronizes local alarms with the latest active [medications] from Firestore.
     * Cancels previously scheduled alarms that are no longer active, caches the active list
     * in SharedPreferences, and schedules the next occurrence for each `(medId, time)` pair.
     */
    fun syncMedications(context: Context, medications: List<Medication>, familyId: String = "") {
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)
        val resolvedFamilyId = familyId.trim().ifBlank {
            SessionManager(appContext).getFamilyId().orEmpty().trim()
        }

        val previousEntries = loadCachedEntries(appContext)
        cancelEntries(appContext, previousEntries)

        val newEntries = mutableListOf<CachedAlarmEntry>()
        val today = todayString()

        for (med in medications) {
            if (!med.isActive || med.memberId.isBlank() || med.id.isBlank() || med.name.isBlank()) continue
            if (med.endDate.isNotBlank() && today > med.endDate) continue

            val times = med.times
                .map { MedicationRepository.normalizeTime(it) }
                .filter { it.isNotEmpty() }
                .distinct()

            val validDays = med.daysOfWeek
                .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
                .distinct()
                .sorted()

            for (time in times) {
                val entry = CachedAlarmEntry(
                    familyId = resolvedFamilyId,
                    medId = med.id,
                    memberId = med.memberId.trim(),
                    medName = med.name,
                    dosage = med.dosage,
                    mealTiming = med.mealTiming,
                    note = med.note,
                    time = time,
                    startDate = med.startDate.trim(),
                    endDate = med.endDate.trim(),
                    daysOfWeek = validDays
                )
                val scheduled = scheduleEntry(appContext, entry, forceNextDay = false)
                if (scheduled) {
                    newEntries.add(entry)
                }
            }
        }

        saveCachedEntries(appContext, newEntries)
    }

    /**
     * Schedules the next day's alarm for a specific `(medId, time)` after the current alarm fires.
     */
    fun scheduleNextOccurrence(
        context: Context,
        familyId: String = "",
        medId: String,
        memberId: String = "",
        medName: String,
        dosage: String,
        mealTiming: String,
        note: String,
        time: String,
        startDate: String,
        endDate: String,
        daysOfWeek: List<Int>? = null
    ) {
        val appContext = context.applicationContext
        val normalizedTime = MedicationRepository.normalizeTime(time)
        val cached = loadCachedEntries(appContext)
        val cachedEntry = cached.firstOrNull {
            it.medId == medId && MedicationRepository.normalizeTime(it.time) == normalizedTime
        } ?: return

        val resolvedFamilyId = familyId.trim().ifBlank {
            cachedEntry.familyId.ifBlank { SessionManager(appContext).getFamilyId().orEmpty().trim() }
        }
        val resolvedMemberId = memberId.trim().ifBlank { cachedEntry.memberId }
        val resolvedDays = (daysOfWeek ?: cachedEntry.daysOfWeek)
            .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
            .distinct()
            .sorted()

        val entry = CachedAlarmEntry(
            familyId = resolvedFamilyId,
            medId = medId,
            memberId = resolvedMemberId,
            medName = medName,
            dosage = dosage,
            mealTiming = mealTiming,
            note = note,
            time = normalizedTime.ifBlank { cachedEntry.time },
            startDate = startDate,
            endDate = endDate,
            daysOfWeek = resolvedDays
        )
        scheduleEntry(appContext, entry, forceNextDay = true)
    }

    /**
     * Restores all cached medication alarms after device reboot or app update.
     */
    fun rescheduleFromCache(context: Context) {
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)

        val cached = loadCachedEntries(appContext)
        if (cached.isEmpty()) return

        val stillValid = mutableListOf<CachedAlarmEntry>()
        for (entry in cached) {
            if (scheduleEntry(appContext, entry, forceNextDay = false)) {
                stillValid.add(entry)
            }
        }
        if (stillValid.size != cached.size) {
            saveCachedEntries(appContext, stillValid)
        }
    }

    /**
     * Cancels all scheduled medication alarms and clears the local alarm cache.
     * Must be called when the user signs out.
     */
    fun cancelAllAlarms(context: Context) {
        val appContext = context.applicationContext
        val cached = loadCachedEntries(appContext)
        cancelEntries(appContext, cached)
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun buildRequestCode(medId: String, time: String): Int {
        val normalizedTime = MedicationRepository.normalizeTime(time)
        return "${medId.trim()}_$normalizedTime".hashCode()
    }

    fun buildRequestCode(
        medId: String,
        time: String,
        dateKey: String,
        actionType: String
    ): Int {
        val normalizedTime = MedicationRepository.normalizeTime(time)
        return "${medId.trim()}_${normalizedTime}_${dateKey.trim()}_${actionType.trim()}".hashCode()
    }

    /**
     * Cancels any active status bar notification for the given `(medId, time)` reminder.
     */
    fun cancelNotification(context: Context, medId: String, time: String) {
        val trimmedMedId = medId.trim()
        val normalizedTime = MedicationRepository.normalizeTime(time)
        if (trimmedMedId.isBlank() || normalizedTime.isBlank()) return
        val requestCode = buildRequestCode(trimmedMedId, normalizedTime)
        try {
            NotificationManagerCompat.from(context.applicationContext).cancel(requestCode)
        } catch (_: Exception) {
        }
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.applicationContext
            .getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return alarmManager.canScheduleExactAlarms()
    }

    internal fun findCachedEntry(context: Context, medId: String, time: String): CachedAlarmEntry? {
        if (medId.isBlank()) return null
        val normalizedTargetTime = MedicationRepository.normalizeTime(time)
        val cached = loadCachedEntries(context.applicationContext)
        return cached.firstOrNull { entry ->
            entry.medId == medId &&
                (normalizedTargetTime.isBlank() ||
                    MedicationRepository.normalizeTime(entry.time) == normalizedTargetTime)
        }
    }

    private fun scheduleEntry(
        appContext: Context,
        entry: CachedAlarmEntry,
        forceNextDay: Boolean
    ): Boolean {
        val triggerAtMillis = computeNextTriggerMillis(
            time = entry.time,
            startDate = entry.startDate,
            endDate = entry.endDate,
            daysOfWeek = entry.daysOfWeek,
            forceNextDay = forceNextDay
        ) ?: return false

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return false

        val normalizedTime = MedicationRepository.normalizeTime(entry.time)
        val scheduledDate = formatDate(Date(triggerAtMillis))
        val alarmRequestCode = buildRequestCode(entry.medId, normalizedTime)
        val pendingIntent = buildAlarmPendingIntent(appContext, entry, scheduledDate)
        val canExact = canScheduleExactAlarms(appContext)

        Log.d(
            "ReminderActionDebug",
            "scheduleEntry reminderId=${entry.medId}, timeSlot=$normalizedTime, dateKey=$scheduledDate, requestCode=$alarmRequestCode, canExact=$canExact"
        )

        try {
            if (canExact) {
                val showIntent = buildShowAlarmPendingIntent(appContext, entry, triggerAtMillis)
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent),
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
        return true
    }

    private fun cancelEntries(appContext: Context, entries: List<CachedAlarmEntry>) {
        if (entries.isEmpty()) return
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return

        for (entry in entries) {
            val intent = buildAlarmIntent(appContext, entry)
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                buildRequestCode(entry.medId, entry.time),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        }
    }

    private fun buildAlarmIntent(
        appContext: Context,
        entry: CachedAlarmEntry,
        scheduledDate: String = ""
    ): Intent {
        val normalizedTime = MedicationRepository.normalizeTime(entry.time)
        return Intent(appContext, MedicationAlarmReceiver::class.java).apply {
            action = ACTION_MEDICATION_ALARM
            data = Uri.parse("familycare://alarm/${entry.medId.trim()}/$normalizedTime")
            putExtra(EXTRA_FAMILY_ID, entry.familyId)
            putExtra(EXTRA_MED_ID, entry.medId)
            putExtra(EXTRA_MEMBER_ID, entry.memberId)
            putExtra(EXTRA_MED_NAME, entry.medName)
            putExtra(EXTRA_DOSAGE, entry.dosage)
            putExtra(EXTRA_MEAL_TIMING, entry.mealTiming)
            putExtra(EXTRA_NOTE, entry.note)
            putExtra(EXTRA_TIME, normalizedTime.ifBlank { entry.time })
            putExtra(EXTRA_START_DATE, entry.startDate)
            putExtra(EXTRA_END_DATE, entry.endDate)
            if (scheduledDate.isNotBlank()) {
                putExtra(EXTRA_SCHEDULED_DATE, scheduledDate)
            }
        }
    }

    private fun buildAlarmPendingIntent(
        appContext: Context,
        entry: CachedAlarmEntry,
        scheduledDate: String
    ): PendingIntent {
        return PendingIntent.getBroadcast(
            appContext,
            buildRequestCode(entry.medId, entry.time),
            buildAlarmIntent(appContext, entry, scheduledDate),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildShowAlarmPendingIntent(
        appContext: Context,
        entry: CachedAlarmEntry,
        triggerAtMillis: Long
    ): PendingIntent {
        val normalizedTime = MedicationRepository.normalizeTime(entry.time)
        val scheduledDate = formatDate(Date(triggerAtMillis))
        val notificationId = buildRequestCode(entry.medId, normalizedTime)
        val showRequestCode = buildRequestCode(entry.medId, normalizedTime, scheduledDate, "SHOW_ALARM")
        val detailIntent = ReminderAlertDetailActivity.createIntent(
            context = appContext,
            familyId = entry.familyId,
            medId = entry.medId,
            memberId = entry.memberId,
            medName = entry.medName,
            dosage = entry.dosage,
            mealTiming = entry.mealTiming,
            note = entry.note,
            scheduledTime = normalizedTime,
            scheduledDate = scheduledDate,
            notificationId = notificationId
        ).apply {
            action = ACTION_SHOW_ALARM_DETAIL
            data = Uri.parse("familycare://reminder/show/${entry.medId.trim()}/$normalizedTime/$scheduledDate")
        }
        return PendingIntent.getActivity(
            appContext,
            showRequestCode,
            detailIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun computeNextTriggerMillis(
        time: String,
        startDate: String,
        endDate: String,
        daysOfWeek: List<Int>,
        forceNextDay: Boolean
    ): Long? {
        val parts = time.split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null

        val nowMillis = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (forceNextDay || cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }

        if (startDate.isNotBlank()) {
            val scheduledDate = formatDate(cal.time)
            if (scheduledDate < startDate) {
                val parsedStart = parseDate(startDate) ?: return null
                cal.time = parsedStart
                cal.set(Calendar.HOUR_OF_DAY, hour)
                cal.set(Calendar.MINUTE, minute)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                if (cal.timeInMillis <= nowMillis) {
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                }
            }
        }

        val validDays = daysOfWeek.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
        if (validDays.isNotEmpty()) {
            var matched = false
            for (i in 0 until 7) {
                if (cal.get(Calendar.DAY_OF_WEEK) in validDays) {
                    matched = true
                    break
                }
                cal.add(Calendar.DAY_OF_MONTH, 1)
            }
            if (!matched) return null
        }

        if (endDate.isNotBlank()) {
            val scheduledDate = formatDate(cal.time)
            if (scheduledDate > endDate) {
                return null
            }
        }

        return cal.timeInMillis
    }

    private fun todayString(): String = formatDate(Date())

    private fun formatDate(date: Date): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)

    private fun parseDate(dateStr: String): Date? = try {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr)
    } catch (_: Exception) {
        null
    }

    private fun loadCachedEntries(appContext: Context): List<CachedAlarmEntry> {
        val raw = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CACHED_ALARMS, null) ?: return emptyList()

        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val medId = obj.optString("medId")
                    val medName = obj.optString("medName")
                    val time = obj.optString("time")
                    if (medId.isBlank() || medName.isBlank() || time.isBlank()) continue
                    val daysArray = obj.optJSONArray("daysOfWeek")
                    val daysList = if (daysArray != null) {
                        buildList(daysArray.length()) {
                            for (j in 0 until daysArray.length()) {
                                val day = daysArray.optInt(j, -1)
                                if (day in Calendar.SUNDAY..Calendar.SATURDAY) add(day)
                            }
                        }.distinct().sorted()
                    } else {
                        emptyList()
                    }
                    add(
                        CachedAlarmEntry(
                            familyId = obj.optString("familyId"),
                            medId = medId,
                            memberId = obj.optString("memberId"),
                            medName = medName,
                            dosage = obj.optString("dosage"),
                            mealTiming = obj.optString("mealTiming"),
                            note = obj.optString("note"),
                            time = time,
                            startDate = obj.optString("startDate"),
                            endDate = obj.optString("endDate"),
                            daysOfWeek = daysList
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveCachedEntries(appContext: Context, entries: List<CachedAlarmEntry>) {
        val array = JSONArray()
        for (entry in entries) {
            val obj = JSONObject().apply {
                put("familyId", entry.familyId)
                put("medId", entry.medId)
                put("memberId", entry.memberId)
                put("medName", entry.medName)
                put("dosage", entry.dosage)
                put("mealTiming", entry.mealTiming)
                put("note", entry.note)
                put("time", entry.time)
                put("startDate", entry.startDate)
                put("endDate", entry.endDate)
                put("daysOfWeek", JSONArray(entry.daysOfWeek))
            }
            array.put(obj)
        }
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CACHED_ALARMS, array.toString())
            .apply()
    }
}
