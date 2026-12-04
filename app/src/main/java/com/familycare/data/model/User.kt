package com.familycare.data.model

import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

data class User(
    val uid: String = "",
    val fullName: String = "",
    val email: String = "",
    val avatarKey: String = "",
    val familyId: String? = null,
    val role: String = ROLE_MEMBER,
    @ServerTimestamp
    val createdAt: Date? = null
) {
    companion object {
        const val ROLE_ADMIN = "ADMIN"
        const val ROLE_MEMBER = "MEMBER"
    }
}
