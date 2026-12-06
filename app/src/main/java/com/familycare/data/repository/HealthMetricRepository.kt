package com.familycare.data.repository

import com.familycare.data.model.HealthMetric
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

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
        require(metric.type in VALID_METRIC_TYPES) { "Loại chỉ số sức khỏe không hợp lệ." }
        require(metric.value1 > 0.0) { "Giá trị chỉ số phải lớn hơn 0." }

        val targetMemberId = metric.memberId.ifBlank { currentUid }
        val docRef = healthMetricsCollection(trimmedFamilyId).document()
        val newMetric = metric.copy(
            id = docRef.id,
            memberId = targetMemberId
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
        require(metric.type in VALID_METRIC_TYPES) { "Loại chỉ số sức khỏe không hợp lệ." }
        require(metric.value1 > 0.0) { "Giá trị chỉ số phải lớn hơn 0." }

        healthMetricsCollection(trimmedFamilyId)
            .document(metric.id)
            .set(metric, SetOptions.merge())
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

        val registration = healthMetricsCollection(trimmedFamilyId)
            .orderBy(FIELD_RECORDED_AT, Query.Direction.DESCENDING)
            .limit(limitCount.coerceAtLeast(1L))
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val metrics = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(HealthMetric::class.java)?.let { metric ->
                        if (metric.id.isBlank()) metric.copy(id = doc.id) else metric
                    }
                }.let { list ->
                    val byMember = if (memberId.isNullOrBlank()) list else list.filter { it.memberId == memberId }
                    if (type.isNullOrBlank()) byMember else byMember.filter { it.type == type }
                }

                trySend(metrics)
            }

        awaitClose { registration.remove() }
    }

    companion object {
        private const val COLLECTION_FAMILIES = "families"
        private const val COLLECTION_HEALTH_METRICS = "healthMetrics"
        private const val FIELD_RECORDED_AT = "recordedAt"
        private const val DEFAULT_LIMIT = 50L

        private val VALID_METRIC_TYPES = setOf(
            HealthMetric.TYPE_BLOOD_PRESSURE,
            HealthMetric.TYPE_HEART_RATE,
            HealthMetric.TYPE_WEIGHT,
            HealthMetric.TYPE_BLOOD_SUGAR
        )
    }
}
