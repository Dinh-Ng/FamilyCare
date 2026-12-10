package com.familycare.data.repository

import com.familycare.data.model.Medication
import com.familycare.data.model.MedicationLog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Repository managing medication schedules (`families/{familyId}/medications`)
 * and daily medication logs (`families/{familyId}/medicationLogs`).
 */
class MedicationRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    private val familiesCollection = db.collection(COLLECTION_FAMILIES)

    private fun medicationsCollection(familyId: String) =
        familiesCollection.document(familyId).collection(COLLECTION_MEDICATIONS)

    private fun medicationLogsCollection(familyId: String) =
        familiesCollection.document(familyId).collection(COLLECTION_MEDICATION_LOGS)

    /**
     * Checks whether any other active medication for the same member conflicts with [medication]
     * (same normalized name, at least one overlapping `"HH:mm"` time, and overlapping date range).
     * Queries only `isActive == true` and filters client-side to avoid requiring a Composite Index.
     */
    suspend fun findDuplicateActiveMedication(
        familyId: String,
        medication: Medication
    ): Result<Medication?> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }

        val targetName = normalizeMedicationName(medication.name)
        val targetMemberId = medication.memberId.trim()
        val targetTimes = medication.times
            .map { normalizeTime(it) }
            .filter { it.isNotBlank() }
            .toSet()

        if (targetName.isEmpty() || targetMemberId.isEmpty() || targetTimes.isEmpty()) {
            return@runCatching null
        }

        val snapshot = medicationsCollection(trimmedFamilyId)
            .whereEqualTo(FIELD_IS_ACTIVE, true)
            .get()
            .await()

        snapshot.documents.asSequence()
            .mapNotNull { doc ->
                doc.toObject(Medication::class.java)?.let { med ->
                    if (med.id.isBlank()) med.copy(id = doc.id) else med
                }
            }
            .firstOrNull { existing ->
                if (medication.id.isNotBlank() && existing.id == medication.id) {
                    return@firstOrNull false
                }
                if (existing.memberId.trim() != targetMemberId) {
                    return@firstOrNull false
                }
                if (normalizeMedicationName(existing.name) != targetName) {
                    return@firstOrNull false
                }
                val existingTimes = existing.times
                    .map { normalizeTime(it) }
                    .filter { it.isNotBlank() }
                    .toSet()
                if (existingTimes.intersect(targetTimes).isEmpty()) {
                    return@firstOrNull false
                }
                val existingDays = existing.daysOfWeek
                    .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
                    .toSet()
                val targetDays = medication.daysOfWeek
                    .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
                    .toSet()
                val daysOverlap = existingDays.isEmpty() ||
                    targetDays.isEmpty() ||
                    existingDays.intersect(targetDays).isNotEmpty()
                daysOverlap && dateRangesOverlap(
                    existing.startDate,
                    existing.endDate,
                    medication.startDate,
                    medication.endDate
                )
            }
    }

    private suspend fun validateAndNormalizeForWrite(
        trimmedFamilyId: String,
        medication: Medication,
        fallbackCreatedBy: String? = null
    ): Medication {
        val cleanName = cleanDisplayName(medication.name)
        val cleanMemberId = medication.memberId.trim()
        val normalizedTimes = medication.times
            .map { normalizeTime(it) }
            .filter { it.isNotBlank() }
            .distinct()

        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(cleanName.isNotBlank()) { "Vui lòng nhập tên thuốc hoặc hoạt động." }
        require(cleanMemberId.isNotBlank()) { "Vui lòng chọn thành viên." }
        require(normalizedTimes.isNotEmpty()) { "Vui lòng chọn ít nhất một khung giờ." }

        val normalizedDays = medication.daysOfWeek
            .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }
            .distinct()
            .sorted()

        val prepared = medication.copy(
            memberId = cleanMemberId,
            name = cleanName,
            dosage = medication.dosage.trim(),
            mealTiming = medication.mealTiming.trim(),
            note = medication.note.trim(),
            times = normalizedTimes,
            daysOfWeek = normalizedDays,
            startDate = medication.startDate.trim(),
            endDate = medication.endDate.trim(),
            createdBy = if (fallbackCreatedBy != null) {
                medication.createdBy.ifBlank { fallbackCreatedBy }
            } else {
                medication.createdBy
            }
        )

        if (prepared.isActive) {
            val duplicate = findDuplicateActiveMedication(trimmedFamilyId, prepared).getOrThrow()
            if (duplicate != null) {
                throw buildDuplicateException(duplicate, prepared)
            }
        }
        return prepared
    }

    /**
     * Adds a new medication schedule under `families/{familyId}/medications/{medId}`.
     * Rejects duplicate active schedules for the same member, medication name, time, and overlapping date range.
     */
    suspend fun addMedication(familyId: String, medication: Medication): Result<Medication> = runCatching {
        val currentUid = auth.currentUser?.uid
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val trimmedFamilyId = familyId.trim()
        val candidate = validateAndNormalizeForWrite(trimmedFamilyId, medication, currentUid)

        val docRef = medicationsCollection(trimmedFamilyId).document()
        val newMedication = candidate.copy(id = docRef.id)
        docRef.set(newMedication).await()
        newMedication
    }

    /**
     * Updates an existing medication schedule.
     * Rejects updates that create a duplicate active schedule for the same member, name, time, and overlapping date range.
     */
    suspend fun updateMedication(familyId: String, medication: Medication): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(medication.id.isNotBlank()) { "Thiếu mã lịch thuốc." }
        val updatedMedication = validateAndNormalizeForWrite(trimmedFamilyId, medication)

        medicationsCollection(trimmedFamilyId)
            .document(updatedMedication.id)
            .set(updatedMedication, SetOptions.merge())
            .await()
    }

    /**
     * Enables or disables a medication schedule (`isActive`).
     */
    suspend fun setMedicationActive(
        familyId: String,
        medId: String,
        isActive: Boolean
    ): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(medId.isNotBlank()) { "Thiếu mã lịch thuốc." }

        medicationsCollection(trimmedFamilyId)
            .document(medId)
            .update(FIELD_IS_ACTIVE, isActive)
            .await()
    }

    /**
     * Permanently deletes a medication schedule from Firestore.
     */
    suspend fun deleteMedication(familyId: String, medId: String): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(medId.isNotBlank()) { "Thiếu mã lịch thuốc." }

        medicationsCollection(trimmedFamilyId)
            .document(medId)
            .delete()
            .await()
    }

    /**
     * Observes active medications (`isActive == true`).
     * Optionally filters by [memberId] client-side to avoid requiring a Firestore composite index.
     */
    fun observeActiveMedications(
        familyId: String,
        memberId: String? = null
    ): Flow<List<Medication>> = callbackFlow {
        val trimmedFamilyId = familyId.trim()
        if (trimmedFamilyId.isEmpty()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = medicationsCollection(trimmedFamilyId)
            .whereEqualTo(FIELD_IS_ACTIVE, true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val list = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(Medication::class.java)?.let { med ->
                        if (med.id.isBlank()) med.copy(id = doc.id) else med
                    }
                }.let { meds ->
                    if (memberId.isNullOrBlank()) meds else meds.filter { it.memberId == memberId }
                }
                trySend(list)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Creates or updates a medication log using deterministic ID `{medId}_{yyyy-MM-dd}_{HHmm}`
     * and `SetOptions.merge()` to prevent duplicate entries.
     */
    suspend fun updateMedicationLogStatus(
        familyId: String,
        medId: String,
        medName: String,
        dosage: String,
        memberId: String,
        date: String,
        scheduledTime: String,
        status: String
    ): Result<MedicationLog> = runCatching {
        val trimmedFamilyId = familyId.trim()
        val trimmedMedId = medId.trim()
        val trimmedDate = date.trim()
        val normalizedTime = normalizeTime(scheduledTime)
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(trimmedMedId.isNotBlank()) { "Thiếu mã lịch thuốc." }
        require(trimmedDate.isNotBlank()) { "Thiếu ngày ghi nhận." }
        require(normalizedTime.isNotBlank()) { "Thiếu giờ uống thuốc." }
        require(status in VALID_STATUSES) { "Trạng thái cữ thuốc không hợp lệ." }

        val logId = buildLogId(trimmedMedId, trimmedDate, normalizedTime)
        val payload = hashMapOf<String, Any?>(
            "id" to logId,
            "medId" to trimmedMedId,
            "medName" to medName,
            "dosage" to dosage,
            "memberId" to memberId,
            "date" to trimmedDate,
            "scheduledTime" to normalizedTime,
            "status" to status,
            "takenAt" to if (status == MedicationLog.STATUS_TAKEN) FieldValue.serverTimestamp() else null
        )

        medicationLogsCollection(trimmedFamilyId)
            .document(logId)
            .set(payload, SetOptions.merge())
            .await()

        MedicationLog(
            id = logId,
            medId = trimmedMedId,
            medName = medName,
            dosage = dosage,
            memberId = memberId,
            date = trimmedDate,
            scheduledTime = normalizedTime,
            status = status,
            takenAt = if (status == MedicationLog.STATUS_TAKEN) Date() else null
        )
    }

    /**
     * Observes medication logs for a specific date (`whereEqualTo("date", date)`)
     * to minimize Spark plan reads. Filters by [memberId] when provided.
     */
    fun observeMedicationLogsByDate(
        familyId: String,
        date: String,
        memberId: String? = null
    ): Flow<List<MedicationLog>> = callbackFlow {
        val trimmedFamilyId = familyId.trim()
        if (trimmedFamilyId.isEmpty() || date.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = medicationLogsCollection(trimmedFamilyId)
            .whereEqualTo(FIELD_DATE, date)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val logs = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(MedicationLog::class.java)?.let { log ->
                        if (log.id.isBlank()) log.copy(id = doc.id) else log
                    }
                }.let { list ->
                    if (memberId.isNullOrBlank()) list else list.filter { it.memberId == memberId }
                }
                trySend(logs)
            }

        awaitClose { registration.remove() }
    }

    class DuplicateMedicationException(
        message: String,
        val duplicateMedication: Medication,
        val overlappingTimes: List<String>
    ) : IllegalStateException(message)

    companion object {
        private const val COLLECTION_FAMILIES = "families"
        private const val COLLECTION_MEDICATIONS = "medications"
        private const val COLLECTION_MEDICATION_LOGS = "medicationLogs"

        private const val FIELD_IS_ACTIVE = "isActive"
        private const val FIELD_DATE = "date"

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val VI_LOCALE = Locale.forLanguageTag("vi-VN")

        private val VALID_STATUSES = setOf(
            MedicationLog.STATUS_PENDING,
            MedicationLog.STATUS_TAKEN,
            MedicationLog.STATUS_SKIPPED
        )

        private fun cleanDisplayName(name: String): String =
            name.trim().replace(WHITESPACE_REGEX, " ")

        fun normalizeMedicationName(name: String): String =
            cleanDisplayName(name).lowercase(VI_LOCALE)

        fun normalizeTime(rawTime: String): String {
            val trimmed = rawTime.trim()
            val parts = trimmed.split(":")
            if (parts.size == 2) {
                val hour = parts[0].trim().toIntOrNull()
                val minute = parts[1].trim().toIntOrNull()
                if (hour != null && minute != null && hour in 0..23 && minute in 0..59) {
                    return String.format(Locale.US, "%02d:%02d", hour, minute)
                }
            }
            return trimmed
        }

        private fun dateRangesOverlap(
            start1: String,
            end1: String,
            start2: String,
            end2: String
        ): Boolean {
            val s1 = start1.trim()
            val e1 = end1.trim()
            val s2 = start2.trim()
            val e2 = end2.trim()
            if (s1.isNotEmpty() && e2.isNotEmpty() && s1 > e2) return false
            if (s2.isNotEmpty() && e1.isNotEmpty() && s2 > e1) return false
            return true
        }

        private fun buildDuplicateException(
            duplicate: Medication,
            candidate: Medication
        ): DuplicateMedicationException {
            val existingTimes = duplicate.times
                .map { normalizeTime(it) }
                .filter { it.isNotBlank() }
                .toSet()
            val overlappingTimes = candidate.times
                .map { normalizeTime(it) }
                .filter { it.isNotBlank() && it in existingTimes }
                .distinct()
            val displayName = duplicate.name.trim().ifBlank { candidate.name }
            val timeText = overlappingTimes.joinToString(", ")
            val message = "Thành viên đã có lịch uống thuốc $displayName vào lúc $timeText."
            return DuplicateMedicationException(
                message = message,
                duplicateMedication = duplicate,
                overlappingTimes = overlappingTimes
            )
        }

        /**
         * Builds deterministic log document ID: `{medId}_{yyyy-MM-dd}_{HHmm}`.
         */
        fun buildLogId(medId: String, date: String, scheduledTime: String): String {
            val normalizedTime = normalizeTime(scheduledTime).replace(":", "").trim()
            return "${medId.trim()}_${date.trim()}_${normalizedTime}"
        }
    }
}
