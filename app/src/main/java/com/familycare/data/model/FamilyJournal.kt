package com.familycare.data.model

data class FamilyJournal(
    val id: String = "",
    val familyId: String = "",
    val date: String = "",
    val targetMemberId: String = TARGET_ALL,
    val targetMemberName: String = TARGET_ALL_NAME,
    val authorUid: String = "",
    val authorName: String = "",
    val authorAvatarKey: String = "",
    val content: String = "",
    val createdAtMillis: Long = 0L
) {
    companion object {
        const val TARGET_ALL = "ALL"
        const val TARGET_ALL_NAME = "Cả nhà"
        const val MAX_CONTENT_LENGTH = 400
    }
}
