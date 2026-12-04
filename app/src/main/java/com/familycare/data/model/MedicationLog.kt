package com.familycare.data.model

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class MedicationLog(
    val id: String = "",
    val medId: String = "",
    val medName: String = "",
    val dosage: String = "",
    val memberId: String = "",
    val date: String = "",
    val scheduledTime: String = "",
    val status: String = STATUS_PENDING,
    @ServerTimestamp
    val takenAt: Date? = null
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_TAKEN = "TAKEN"
        const val STATUS_SKIPPED = "SKIPPED"
    }
}
