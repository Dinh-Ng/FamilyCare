package com.familycare.data.repository

import com.familycare.data.model.FamilyJournal
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Repository managing family journal entries (`families/{familyId}/journals`).
 * Queries only by `date` on Firestore and sorts client-side to avoid Composite Indexes on Spark Plan.
 */
class JournalRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    private val familiesCollection = db.collection(COLLECTION_FAMILIES)

    private fun journalsCollection(familyId: String) =
        familiesCollection.document(familyId).collection(COLLECTION_JOURNALS)

    fun observeJournalsByDate(
        familyId: String,
        date: String
    ): Flow<List<FamilyJournal>> = callbackFlow {
        val trimmedFamilyId = familyId.trim()
        val trimmedDate = date.trim()
        if (trimmedFamilyId.isEmpty() || trimmedDate.isEmpty()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = journalsCollection(trimmedFamilyId)
            .whereEqualTo(FIELD_DATE, trimmedDate)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val items = snapshot?.documents.orEmpty()
                    .mapNotNull { doc ->
                        doc.toObject(FamilyJournal::class.java)?.let { journal ->
                            if (journal.id.isBlank()) journal.copy(id = doc.id) else journal
                        }
                    }
                    .sortedByDescending { it.createdAtMillis }
                trySend(items)
            }

        awaitClose { registration.remove() }
    }

    suspend fun addJournal(
        familyId: String,
        journal: FamilyJournal
    ): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        val trimmedDate = journal.date.trim()
        val trimmedContent = journal.content.trim()
        val resolvedAuthorUid = journal.authorUid.trim().ifBlank { auth.currentUser?.uid.orEmpty() }

        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(trimmedDate.isNotEmpty()) { "Thiếu ngày ghi nhật ký." }
        require(trimmedContent.isNotEmpty()) { "Vui lòng nhập nội dung nhật ký." }
        require(trimmedContent.length <= FamilyJournal.MAX_CONTENT_LENGTH) {
            "Nội dung nhật ký tối đa ${FamilyJournal.MAX_CONTENT_LENGTH} ký tự."
        }
        require(resolvedAuthorUid.isNotEmpty()) { "Không xác định được người viết." }

        val docRef = if (journal.id.isBlank()) {
            journalsCollection(trimmedFamilyId).document()
        } else {
            journalsCollection(trimmedFamilyId).document(journal.id.trim())
        }

        val targetId = journal.targetMemberId.trim().ifBlank { FamilyJournal.TARGET_ALL }
        val targetName = journal.targetMemberName.trim().ifBlank {
            if (targetId == FamilyJournal.TARGET_ALL) FamilyJournal.TARGET_ALL_NAME else "Thành viên"
        }

        val prepared = journal.copy(
            id = docRef.id,
            familyId = trimmedFamilyId,
            date = trimmedDate,
            targetMemberId = targetId,
            targetMemberName = targetName,
            authorUid = resolvedAuthorUid,
            authorName = journal.authorName.trim().ifBlank { "Thành viên" },
            authorAvatarKey = journal.authorAvatarKey.trim(),
            content = trimmedContent,
            createdAtMillis = if (journal.createdAtMillis > 0L) {
                journal.createdAtMillis
            } else {
                System.currentTimeMillis()
            }
        )

        docRef.set(prepared).await()
    }

    suspend fun deleteJournal(
        familyId: String,
        journalId: String
    ): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        val trimmedJournalId = journalId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy thông tin gia đình." }
        require(trimmedJournalId.isNotEmpty()) { "Thiếu mã nhật ký cần xóa." }

        journalsCollection(trimmedFamilyId)
            .document(trimmedJournalId)
            .delete()
            .await()
    }

    private companion object {
        const val COLLECTION_FAMILIES = "families"
        const val COLLECTION_JOURNALS = "journals"
        const val FIELD_DATE = "date"
    }
}
