package com.familycare.data.model

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class InviteCode(
    val code: String = "",
    val familyId: String = "",
    val familyName: String = "",
    val adminId: String = "",
    @ServerTimestamp
    val createdAt: Date? = null
)
