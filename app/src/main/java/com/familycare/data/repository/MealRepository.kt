package com.familycare.data.repository

import com.familycare.data.model.Meal
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Repository managing daily family meal plans (`families/{familyId}/meals`).
 */
class MealRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    private val familiesCollection = db.collection(COLLECTION_FAMILIES)

    private fun mealsCollection(familyId: String) =
        familiesCollection.document(familyId).collection(COLLECTION_MEALS)

    /**
     * Adds a new meal entry under `families/{familyId}/meals/{mealId}`.
     */
    suspend fun addMeal(familyId: String, meal: Meal): Result<Meal> = runCatching {
        val currentUid = auth.currentUser?.uid
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(meal.date.isNotBlank()) { "Thiếu ngày thực đơn." }
        require(meal.mealType in VALID_MEAL_TYPES) { "Loại bữa ăn không hợp lệ." }
        require(meal.title.isNotBlank()) { "Vui lòng nhập tên món hoặc thực đơn." }

        val docRef = mealsCollection(trimmedFamilyId).document()
        val newMeal = meal.copy(
            id = docRef.id,
            createdBy = meal.createdBy.ifBlank { currentUid }
        )
        docRef.set(newMeal).await()
        newMeal
    }

    /**
     * Updates an existing meal entry (`families/{familyId}/meals/{mealId}`).
     */
    suspend fun updateMeal(familyId: String, meal: Meal): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(meal.id.isNotBlank()) { "Thiếu mã món ăn." }
        require(meal.mealType in VALID_MEAL_TYPES) { "Loại bữa ăn không hợp lệ." }
        require(meal.title.isNotBlank()) { "Vui lòng nhập tên món hoặc thực đơn." }

        mealsCollection(trimmedFamilyId)
            .document(meal.id)
            .set(meal, SetOptions.merge())
            .await()
    }

    /**
     * Deletes a meal entry. Firestore Security Rules allow ADMIN or creator (`createdBy == currentUid`).
     */
    suspend fun deleteMeal(familyId: String, mealId: String): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(mealId.isNotBlank()) { "Thiếu mã món ăn." }

        mealsCollection(trimmedFamilyId)
            .document(mealId)
            .delete()
            .await()
    }

    /**
     * Observes meals for a specific [date] (`whereEqualTo("date", date)`) to minimize Spark reads.
     * Optionally filters by [mealType] client-side to avoid requiring a Firestore composite index.
     */
    fun observeMealsByDate(
        familyId: String,
        date: String,
        mealType: String? = null
    ): Flow<List<Meal>> = callbackFlow {
        val trimmedFamilyId = familyId.trim()
        if (trimmedFamilyId.isEmpty() || date.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = mealsCollection(trimmedFamilyId)
            .whereEqualTo(FIELD_DATE, date)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val meals = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(Meal::class.java)?.let { meal ->
                        if (meal.id.isBlank()) meal.copy(id = doc.id) else meal
                    }
                }.let { list ->
                    if (mealType.isNullOrBlank()) list else list.filter { it.mealType == mealType }
                }.sortedBy { it.createdAt?.time ?: 0L }

                trySend(meals)
            }

        awaitClose { registration.remove() }
    }

    companion object {
        private const val COLLECTION_FAMILIES = "families"
        private const val COLLECTION_MEALS = "meals"
        private const val FIELD_DATE = "date"

        private val VALID_MEAL_TYPES = setOf(
            Meal.TYPE_BREAKFAST,
            Meal.TYPE_LUNCH,
            Meal.TYPE_DINNER
        )
    }
}
