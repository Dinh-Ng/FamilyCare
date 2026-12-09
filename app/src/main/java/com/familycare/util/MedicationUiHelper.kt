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
                val logId = MedicationRepository.buildLogId(med.id, date, time)
                items.add(
                    MedicationDoseItem(
                        medication = med,
                        date = date,
                        scheduledTime = time,
                        log = logMap[logId]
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

    @DrawableRes
    fun resolveMemberAvatar(member: FamilyMember): Int {
        val text = "${member.relation} ${member.displayName}".lowercase(Locale("vi", "VN"))
        return when {
            text.contains("ông") -> R.drawable.onghung
            text.contains("bà") || text.contains("mẹ") -> R.drawable.melan
            text.contains("bé") || text.contains("con") -> R.drawable.bebo
            member.role == User.ROLE_ADMIN || text.contains("bố") -> R.drawable.bonam
            else -> R.drawable.avataemail
        }
    }
}
