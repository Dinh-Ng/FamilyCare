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
import java.util.Date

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
     * Adds a new medication schedule under `families/{familyId}/medications/{medId}`.
     */
    suspend fun addMedication(familyId: String, medication: Medication): Result<Medication> = runCatching {
        val currentUid = auth.currentUser?.uid
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(medication.name.isNotBlank()) { "Vui lòng nhập tên thuốc." }
        require(medication.memberId.isNotBlank()) { "Vui lòng chọn thành viên." }
        require(medication.times.isNotEmpty()) { "Vui lòng chọn ít nhất một khung giờ." }

        val docRef = medicationsCollection(trimmedFamilyId).document()
        val newMedication = medication.copy(
            id = docRef.id,
            createdBy = medication.createdBy.ifBlank { currentUid }
        )
        docRef.set(newMedication).await()
        newMedication
    }

    /**
     * Updates an existing medication schedule.
     */
    suspend fun updateMedication(familyId: String, medication: Medication): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(medication.id.isNotBlank()) { "Thiếu mã lịch thuốc." }

        medicationsCollection(trimmedFamilyId)
            .document(medication.id)
            .set(medication, SetOptions.merge())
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
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(medId.isNotBlank()) { "Thiếu mã lịch thuốc." }
        require(date.isNotBlank()) { "Thiếu ngày ghi nhận." }
        require(scheduledTime.isNotBlank()) { "Thiếu giờ uống thuốc." }
        require(status in VALID_STATUSES) { "Trạng thái cữ thuốc không hợp lệ." }

        val logId = buildLogId(medId, date, scheduledTime)
        val payload = hashMapOf<String, Any?>(
            "id" to logId,
            "medId" to medId,
            "medName" to medName,
            "dosage" to dosage,
            "memberId" to memberId,
            "date" to date,
            "scheduledTime" to scheduledTime,
            "status" to status,
            "takenAt" to if (status == MedicationLog.STATUS_TAKEN) FieldValue.serverTimestamp() else null
        )

        medicationLogsCollection(trimmedFamilyId)
            .document(logId)
            .set(payload, SetOptions.merge())
            .await()

        MedicationLog(
            id = logId,
            medId = medId,
            medName = medName,
            dosage = dosage,
            memberId = memberId,
            date = date,
            scheduledTime = scheduledTime,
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

    companion object {
        private const val COLLECTION_FAMILIES = "families"
        private const val COLLECTION_MEDICATIONS = "medications"
        private const val COLLECTION_MEDICATION_LOGS = "medicationLogs"

        private const val FIELD_IS_ACTIVE = "isActive"
        private const val FIELD_DATE = "date"

        private val VALID_STATUSES = setOf(
            MedicationLog.STATUS_PENDING,
            MedicationLog.STATUS_TAKEN,
            MedicationLog.STATUS_SKIPPED
        )

        /**
         * Builds deterministic log document ID: `{medId}_{yyyy-MM-dd}_{HHmm}`.
         */
        fun buildLogId(medId: String, date: String, scheduledTime: String): String {
            val normalizedTime = scheduledTime.replace(":", "").trim()
            return "${medId}_${date}_${normalizedTime}"
        }
    }
}
