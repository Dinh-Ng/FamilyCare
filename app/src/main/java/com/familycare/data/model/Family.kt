package com.familycare.data.model

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class Family(
    val id: String = "",
    val name: String = "",
    val adminId: String = "",
    val inviteCode: String = "",
    @ServerTimestamp
    val createdAt: Date? = null
)
