package com.familycare.data.model

data class HealthProfile(
    val bloodType: String = "",
    val heightCm: Double = 0.0,
    val allergies: List<String> = emptyList(),
    val chronicDiseases: List<String> = emptyList(),
    val emergencyPhone: String = ""
)

data class FamilyMember(
    val uid: String = "",
    val displayName: String = "",
    val relation: String = "",
    val role: String = User.ROLE_MEMBER,
    val avatarKey: String = "",
    val joinedWithCode: String = "",
    val healthProfile: HealthProfile = HealthProfile()
)
