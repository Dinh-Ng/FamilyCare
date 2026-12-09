package com.familycare.data.repository

import android.util.Log
import com.familycare.data.model.HealthMetric
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.Locale

/**
 * Repository managing member health metrics (`families/{familyId}/healthMetrics`).
 */
class HealthMetricRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    private val familiesCollection = db.collection(COLLECTION_FAMILIES)

    private fun healthMetricsCollection(familyId: String) =
        familiesCollection.document(familyId).collection(COLLECTION_HEALTH_METRICS)

    /**
     * Adds a new health metric record under `families/{familyId}/healthMetrics/{metricId}`.
     */
    suspend fun addHealthMetric(
        familyId: String,
        metric: HealthMetric
    ): Result<HealthMetric> = runCatching {
        val currentUid = auth.currentUser?.uid
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        val normalizedType = metric.type.trim().uppercase(Locale.US)
        require(normalizedType in VALID_METRIC_TYPES) { "Loại chỉ số sức khỏe không hợp lệ." }
        require(metric.value1 > 0.0) { "Giá trị chỉ số phải lớn hơn 0." }

        val targetMemberId = metric.memberId.trim().ifBlank { currentUid }
        Log.d(
            "HealthDebug",
            "addHealthMetric: familyId=$trimmedFamilyId, memberId=$targetMemberId, type=$normalizedType, value1=${metric.value1}, value2=${metric.value2}"
        )
        val docRef = healthMetricsCollection(trimmedFamilyId).document()
        val newMetric = metric.copy(
            id = docRef.id,
            memberId = targetMemberId,
            type = normalizedType
        )
        docRef.set(newMetric).await()
        newMetric
    }

    /**
     * Updates an existing health metric record.
     */
    suspend fun updateHealthMetric(
        familyId: String,
        metric: HealthMetric
    ): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(metric.id.isNotBlank()) { "Thiếu mã chỉ số sức khỏe." }
        val normalizedType = metric.type.trim().uppercase(Locale.US)
        require(normalizedType in VALID_METRIC_TYPES) { "Loại chỉ số sức khỏe không hợp lệ." }
        require(metric.value1 > 0.0) { "Giá trị chỉ số phải lớn hơn 0." }

        healthMetricsCollection(trimmedFamilyId)
            .document(metric.id)
            .set(metric.copy(type = normalizedType), SetOptions.merge())
            .await()
    }

    /**
     * Deletes a health metric record.
     */
    suspend fun deleteHealthMetric(
        familyId: String,
        metricId: String
    ): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(metricId.isNotBlank()) { "Thiếu mã chỉ số sức khỏe." }

        healthMetricsCollection(trimmedFamilyId)
            .document(metricId)
            .delete()
            .await()
    }

    /**
     * Observes the latest [limitCount] health metrics ordered by `recordedAt` descending.
     * Filters by [memberId] and [type] client-side to avoid requiring Firestore composite indexes.
     */
    fun observeHealthMetrics(
        familyId: String,
        memberId: String? = null,
        type: String? = null,
        limitCount: Long = DEFAULT_LIMIT
    ): Flow<List<HealthMetric>> = callbackFlow {
        val trimmedFamilyId = familyId.trim()
        if (trimmedFamilyId.isEmpty()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val effectiveLimit = limitCount.coerceAtLeast(1L)
        var latestMainEntries: List<Pair<Long, HealthMetric>> = emptyList()
        var latestWeightEntries: List<Pair<Long, HealthMetric>> = emptyList()

        fun emitCombined() {
            val merged = (latestWeightEntries + latestMainEntries)
                .distinctBy { it.second.id }
                .filter { (_, metric) ->
                    val memberMatch = memberId.isNullOrBlank() || metric.memberId == memberId
                    val typeMatch = type.isNullOrBlank() || metric.type == type
                    memberMatch && typeMatch
                }
                .sortedByDescending { it.first }
                .map { it.second }

            trySend(merged)
        }

        val mainRegistration = healthMetricsCollection(trimmedFamilyId)
            .orderBy(FIELD_RECORDED_AT, Query.Direction.DESCENDING)
            .limit(effectiveLimit)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                latestMainEntries = snapshot?.documents.orEmpty().mapNotNull(::parseMetricEntry)
                emitCombined()
            }

        // Keep WEIGHT metrics observable separately (single-field filter, no composite index)
        // so frequent BP/blood-sugar logs never push WEIGHT out of limitCount and break BMI.
        val weightRegistration = if (type.isNullOrBlank() || type == HealthMetric.TYPE_WEIGHT) {
            healthMetricsCollection(trimmedFamilyId)
                .whereEqualTo(FIELD_TYPE, HealthMetric.TYPE_WEIGHT)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w("HealthDebug", "Weight listener error: ${error.localizedMessage}")
                        return@addSnapshotListener
                    }
                    latestWeightEntries = snapshot?.documents.orEmpty().mapNotNull(::parseMetricEntry)
                    emitCombined()
                }
        } else {
            null
        }

        awaitClose {
            mainRegistration.remove()
            weightRegistration?.remove()
        }
    }

    private fun parseMetricEntry(doc: DocumentSnapshot): Pair<Long, HealthMetric>? {
        val raw = doc.toObject(HealthMetric::class.java) ?: return null
        val estimatedDate = doc.getDate(
            FIELD_RECORDED_AT,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )
        val hasPendingTimestamp = raw.recordedAt == null || doc.metadata.hasPendingWrites()
        val displayDate = raw.recordedAt ?: estimatedDate ?: Date()
        val sortKey = if (raw.recordedAt == null && doc.metadata.hasPendingWrites()) {
            Long.MAX_VALUE
        } else if (hasPendingTimestamp && raw.recordedAt == null) {
            System.currentTimeMillis()
        } else {
            displayDate.time
        }
        val normalized = raw.copy(
            id = raw.id.ifBlank { doc.id },
            type = raw.type.trim().uppercase(Locale.US),
            recordedAt = displayDate
        )
        return sortKey to normalized
    }

    companion object {
        private const val COLLECTION_FAMILIES = "families"
        private const val COLLECTION_HEALTH_METRICS = "healthMetrics"
        private const val FIELD_RECORDED_AT = "recordedAt"
        private const val FIELD_TYPE = "type"
        const val DEFAULT_LIMIT = 200L

        private val VALID_METRIC_TYPES = setOf(
            HealthMetric.TYPE_BLOOD_PRESSURE,
            HealthMetric.TYPE_HEART_RATE,
            HealthMetric.TYPE_WEIGHT,
            HealthMetric.TYPE_BLOOD_SUGAR
        )
    }
}
