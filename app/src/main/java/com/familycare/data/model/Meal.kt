package com.familycare.data.model

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class Meal(
    val id: String = "",
    val date: String = "",
    val mealType: String = TYPE_BREAKFAST,
    val title: String = "",
    val calories: Int = 0,
    val dishes: List<String> = emptyList(),
    val note: String = "",
    val createdBy: String = "",
    @ServerTimestamp
    val createdAt: Date? = null
) {
    companion object {
        const val TYPE_BREAKFAST = "BREAKFAST"
        const val TYPE_LUNCH = "LUNCH"
        const val TYPE_DINNER = "DINNER"
    }
}
