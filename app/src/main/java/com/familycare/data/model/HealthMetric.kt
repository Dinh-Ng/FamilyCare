package com.familycare.data.model

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class HealthMetric(
    val id: String = "",
    val memberId: String = "",
    val type: String = TYPE_BLOOD_PRESSURE,
    val value1: Double = 0.0,
    val value2: Double? = null,
    val unit: String = "",
    @ServerTimestamp
    val recordedAt: Date? = null,
    val note: String = ""
) {
    companion object {
        const val TYPE_BLOOD_PRESSURE = "BLOOD_PRESSURE"
        const val TYPE_HEART_RATE = "HEART_RATE"
        const val TYPE_WEIGHT = "WEIGHT"
        const val TYPE_BLOOD_SUGAR = "BLOOD_SUGAR"
    }
}
