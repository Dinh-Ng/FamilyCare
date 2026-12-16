package com.familycare.util

import androidx.annotation.DrawableRes
import com.familycare.R
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.Medication
import com.familycare.data.model.MedicationLog
import com.familycare.data.model.User
import com.familycare.data.repository.MedicationRepository
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * UI representation of a single scheduled medication dose on a given date,
 * combining the [Medication] definition with its [MedicationLog] status.
 */
data class MedicationDoseItem(
    val medication: Medication,
    val date: String,
    val scheduledTime: String,
    val log: MedicationLog?
) {
    val status: String
        get() = log?.status ?: MedicationLog.STATUS_PENDING

    val isTaken: Boolean
        get() = status == MedicationLog.STATUS_TAKEN

    val isSkipped: Boolean
        get() = status == MedicationLog.STATUS_SKIPPED
}

object MedicationUiHelper {

    const val ACTIVITY_MEDICINE = "Uống thuốc"
    const val ACTIVITY_VITALS = "Sinh hoạt"
    const val ACTIVITY_FOLLOW_UP = "Tái khám"

    const val AVATAR_KEY_BO = "bonam"
    const val AVATAR_KEY_ME = "melan"
    const val AVATAR_KEY_ONG = "onghung"
    const val AVATAR_KEY_BE = "bebo"
    const val AVATAR_KEY_DEFAULT = "avataemail"

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.US)
    private val monthYearFormat = SimpleDateFormat("'THÁNG' M, yyyy", Locale("vi", "VN"))
    private val dayHeaderFormat = SimpleDateFormat("EEEE, dd/MM", Locale("vi", "VN"))

    fun todayDateString(): String = dateFormat.format(Date())

    fun formatDate(date: Date): String = dateFormat.format(date)

    fun parseDate(dateStr: String): Date? = try {
        dateFormat.parse(dateStr.trim())
    } catch (_: Exception) {
        null
    }

    fun dayOfWeekForDate(dateStr: String): Int? {
        val parsed = parseDate(dateStr) ?: return null
        return Calendar.getInstance().apply { time = parsed }.get(Calendar.DAY_OF_WEEK)
    }

    /**
     * Returns true if [medication] is active and scheduled on [date] (`yyyy-MM-dd`),
     * checking `startDate..endDate` and `daysOfWeek` (empty = every day).
     */
    fun isMedicationScheduledForDate(medication: Medication, date: String): Boolean {
        if (!medication.isActive) return false
        val start = medication.startDate.trim()
        val end = medication.endDate.trim()
        if (start.isNotBlank() && date < start) return false
        if (end.isNotBlank() && date > end) return false

        val validDays = medication.daysOfWeek.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
        if (validDays.isEmpty()) return true

        val dayOfWeek = dayOfWeekForDate(date) ?: return true
        return dayOfWeek in validDays
    }

    fun formatTime(date: Date?): String = if (date == null) "" else timeFormat.format(date)

    fun formatMonthYear(date: Date): String = monthYearFormat.format(date).uppercase(Locale("vi", "VN"))

    fun formatDayHeader(date: Date, isToday: Boolean): String {
        val formatted = dayHeaderFormat.format(date)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("vi", "VN")) else it.toString() }
        return if (isToday) "Hôm nay, $formatted" else formatted
    }

    /**
     * Returns the 7 days (Mon..Sun) of the week containing [referenceDate].
     */
    fun currentWeekDates(referenceDate: Date = Date()): List<Date> {
        val cal = Calendar.getInstance().apply {
            time = referenceDate
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        return List(7) { index ->
            val day = cal.clone() as Calendar
            day.add(Calendar.DAY_OF_MONTH, index)
            day.time
        }
    }

    /**
     * Expands active [medications] into sorted [MedicationDoseItem]s for [date],
     * matching each scheduled time with its [MedicationLog] by deterministic logId.
     */
    fun buildDoseItems(
        medications: List<Medication>,
        logs: List<MedicationLog>,
        date: String
    ): List<MedicationDoseItem> {
        val logMap = logs.associateBy { it.id }
        val items = mutableListOf<MedicationDoseItem>()

        for (med in medications) {
            if (!isMedicationScheduledForDate(med, date)) continue

            val times = med.times.ifEmpty { listOf("08:00") }
            for (time in times) {
                val normalizedTime = MedicationRepository.normalizeTime(time)
                val logId = MedicationRepository.buildLogId(med.id, date, normalizedTime)
                val matchedLog = logs.firstOrNull { log ->
                    log.medId == med.id &&
                        log.date == date &&
                        MedicationRepository.normalizeTime(log.scheduledTime) == normalizedTime
                } ?: logMap[logId]
                items.add(
                    MedicationDoseItem(
                        medication = med,
                        date = date,
                        scheduledTime = normalizedTime.ifBlank { time },
                        log = matchedLog
                    )
                )
            }
        }

        return items.sortedBy { it.scheduledTime }
    }

    fun timePeriodLabel(scheduledTime: String): String {
        val hour = scheduledTime.substringBefore(":").toIntOrNull() ?: 8
        return when {
            hour < 11 -> "Sáng"
            hour < 18 -> "Trưa"
            else -> "Tối"
        }
    }

    fun timeGroupIndex(scheduledTime: String): Int {
        val hour = scheduledTime.substringBefore(":").toIntOrNull() ?: 8
        return when {
            hour < 11 -> 0 // Morning
            hour < 18 -> 1 // Afternoon
            else -> 2      // Evening
        }
    }

    fun resolveActivityType(mealTiming: String, note: String = ""): String {
        val cleanMeal = mealTiming.trim()
        val cleanNote = note.trim()
        return when {
            cleanMeal.equals(ACTIVITY_VITALS, ignoreCase = true) ||
                cleanNote.startsWith(ACTIVITY_VITALS, ignoreCase = true) -> ACTIVITY_VITALS
            cleanMeal.equals(ACTIVITY_FOLLOW_UP, ignoreCase = true) ||
                cleanNote.startsWith(ACTIVITY_FOLLOW_UP, ignoreCase = true) -> ACTIVITY_FOLLOW_UP
            else -> ACTIVITY_MEDICINE
        }
    }

    fun cleanNoteForDisplay(note: String, mealTiming: String = ""): String {
        val trimmedNote = note.trim()
        val trimmedMeal = mealTiming.trim()
        if (trimmedNote.isEmpty()) return ""
        val prefix = "$trimmedMeal • "
        return if (trimmedMeal.isNotEmpty() && trimmedNote.startsWith(prefix, ignoreCase = true)) {
            trimmedNote.removePrefix(prefix).trim()
        } else {
            trimmedNote
        }
    }

    fun formatMedicationSubtitle(dosage: String, mealTiming: String, note: String = ""): String {
        val cleanDosage = dosage.trim()
        val cleanMeal = mealTiming.trim()
        val cleanNote = cleanNoteForDisplay(note, cleanMeal)
        val activityType = resolveActivityType(cleanMeal, note)
        val parts = if (activityType == ACTIVITY_MEDICINE) {
            listOf(cleanDosage, cleanMeal, cleanNote)
        } else {
            listOf(cleanMeal.ifBlank { activityType }, cleanDosage, cleanNote)
        }
        return parts
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" • ")
    }

    @DrawableRes
    fun resolveAvatarByKey(avatarKey: String?): Int? {
        return when (avatarKey?.trim()?.lowercase(Locale.US)) {
            AVATAR_KEY_BO -> R.drawable.bonam
            AVATAR_KEY_ME -> R.drawable.melan
            AVATAR_KEY_ONG -> R.drawable.onghung
            AVATAR_KEY_BE -> R.drawable.bebo
            AVATAR_KEY_DEFAULT -> R.drawable.avataemail
            else -> null
        }
    }

    @DrawableRes
    fun resolveAvatarDrawable(
        avatarKey: String?,
        fallbackRelation: String? = null,
        fallbackRole: String? = null
    ): Int {
        resolveAvatarByKey(avatarKey)?.let { return it }
        val text = fallbackRelation.orEmpty().lowercase(Locale("vi", "VN"))
        return when {
            text.contains("ông") -> R.drawable.onghung
            text.contains("bà") || text.contains("mẹ") -> R.drawable.melan
            text.contains("bé") || text.contains("con") -> R.drawable.bebo
            text.contains("bố") -> R.drawable.bonam
            fallbackRole.equals(User.ROLE_ADMIN, ignoreCase = true) -> R.drawable.bonam
            else -> R.drawable.avataemail
        }
    }

    @DrawableRes
    fun resolveMemberAvatar(
        member: FamilyMember,
        currentUid: String? = null,
        currentAvatarKey: String? = null
    ): Int {
        if (!currentUid.isNullOrBlank() && member.uid == currentUid) {
            resolveAvatarByKey(currentAvatarKey)?.let { return it }
        }
        resolveAvatarByKey(member.avatarKey)?.let { return it }
        return resolveAvatarDrawable(
            avatarKey = null,
            fallbackRelation = "${member.relation} ${member.displayName}",
            fallbackRole = member.role
        )
    }
}
