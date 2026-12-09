package com.familycare.data.model

import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class Medication(
    val id: String = "",
    val memberId: String = "",
    val memberName: String = "",
    val name: String = "",
    val dosage: String = "",
    val mealTiming: String = "",
    val times: List<String> = emptyList(),
    /**
     * Days of week using [java.util.Calendar.DAY_OF_WEEK] (1 = Sunday .. 7 = Saturday).
     * Empty list means every day (including legacy documents).
     */
    val daysOfWeek: List<Int> = emptyList(),
    val startDate: String = "",
    val endDate: String = "",
    @get:PropertyName("isActive")
    val isActive: Boolean = true,
    val note: String = "",
    val createdBy: String = "",
    @ServerTimestamp
    val createdAt: Date? = null
)
