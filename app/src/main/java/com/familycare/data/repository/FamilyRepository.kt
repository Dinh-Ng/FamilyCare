package com.familycare.data.repository

import android.util.Log
import com.familycare.data.model.Family
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.HealthProfile
import com.familycare.data.model.InviteCode
import com.familycare.data.model.User
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

/**
 * Repository handling family creation (Admin) and joining via invite code (Member)
 * using atomic Firestore WriteBatch operations.
 */
class FamilyRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    private val familiesCollection = db.collection(COLLECTION_FAMILIES)
    private val inviteCodesCollection = db.collection(COLLECTION_INVITE_CODES)
    private val usersCollection = db.collection(COLLECTION_USERS)
    private val random = SecureRandom()

    /**
     * Creates a new family as Admin, generates a unique 6-character invite code,
     * and atomically writes:
     * 1. families/{familyId}
     * 2. inviteCodes/{code}
     * 3. families/{familyId}/members/{uid}
     * 4. users/{uid} (familyId, role = "ADMIN")
     */
    suspend fun createFamily(
        familyName: String,
        emergencyPhone: String,
        creatorName: String = ""
    ): Result<Family> = runCatching {
        val currentUser = auth.currentUser
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val uid = currentUser.uid

        val trimmedName = familyName.trim()
        require(trimmedName.isNotEmpty()) { "Vui lòng nhập tên gia đình." }

        val trimmedPhone = emergencyPhone.trim()
        require(trimmedPhone.isNotEmpty()) { "Vui lòng nhập số điện thoại khẩn cấp." }

        val resolvedCreatorName = creatorName.trim()
            .ifEmpty { currentUser.displayName.orEmpty().trim() }
            .ifEmpty { "Quản trị viên" }

        val inviteCodeValue = generateUniqueInviteCode()
        val familyRef = familiesCollection.document()
        val familyId = familyRef.id

        val family = Family(
            id = familyId,
            name = trimmedName,
            adminId = uid,
            inviteCode = inviteCodeValue
        )
        val inviteCodeDoc = InviteCode(
            code = inviteCodeValue,
            familyId = familyId,
            familyName = trimmedName,
            adminId = uid
        )
        val adminMember = FamilyMember(
            uid = uid,
            displayName = resolvedCreatorName,
            relation = DEFAULT_ADMIN_RELATION,
            role = User.ROLE_ADMIN,
            joinedWithCode = inviteCodeValue,
            healthProfile = HealthProfile(emergencyPhone = trimmedPhone)
        )

        val inviteCodeRef = inviteCodesCollection.document(inviteCodeValue)
        val memberRef = familyRef.collection(COLLECTION_MEMBERS).document(uid)
        val userRef = usersCollection.document(uid)

        val batch = db.batch()
        batch.set(familyRef, family)
        batch.set(inviteCodeRef, inviteCodeDoc)
        batch.set(memberRef, adminMember)
        batch.update(
            userRef,
            mapOf(
                FIELD_FAMILY_ID to familyId,
                FIELD_ROLE to User.ROLE_ADMIN
            )
        )
        batch.commit().await()

        family
    }

    /**
     * Joins an existing family using a 6-character invite code via targeted document lookup
     * (`inviteCodes/{code}`), then atomically writes:
     * 1. families/{familyId}/members/{uid}
     * 2. users/{uid} (familyId, role = "MEMBER")
     */
    suspend fun joinFamily(
        inviteCode: String,
        memberName: String = ""
    ): Result<InviteCode> = runCatching {
        val currentUser = auth.currentUser
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val uid = currentUser.uid

        val normalizedCode = inviteCode.trim().uppercase()
        require(normalizedCode.length == INVITE_CODE_LENGTH) {
            "Mã gia đình phải gồm $INVITE_CODE_LENGTH ký tự."
        }

        // Targeted document get (Security Rules forbid `list` queries on inviteCodes)
        val codeSnapshot = inviteCodesCollection.document(normalizedCode).get().await()
        if (!codeSnapshot.exists()) {
            throw IllegalArgumentException("Mã gia đình \"$normalizedCode\" không tồn tại. Vui lòng kiểm tra lại.")
        }

        val invite = codeSnapshot.toObject(InviteCode::class.java)
            ?: throw IllegalStateException("Không thể đọc thông tin mã gia đình.")
        if (invite.familyId.isBlank()) {
            throw IllegalStateException("Mã gia đình không hợp lệ.")
        }

        val resolvedMemberName = memberName.trim()
            .ifEmpty { currentUser.displayName.orEmpty().trim() }
            .ifEmpty { "Thành viên" }

        val member = FamilyMember(
            uid = uid,
            displayName = resolvedMemberName,
            relation = DEFAULT_MEMBER_RELATION,
            role = User.ROLE_MEMBER,
            joinedWithCode = normalizedCode
        )

        val memberRef = familiesCollection.document(invite.familyId)
            .collection(COLLECTION_MEMBERS)
            .document(uid)
        val userRef = usersCollection.document(uid)

        val batch = db.batch()
        batch.set(memberRef, member)
        batch.update(
            userRef,
            mapOf(
                FIELD_FAMILY_ID to invite.familyId,
                FIELD_ROLE to User.ROLE_MEMBER
            )
        )
        batch.commit().await()

        invite
    }

    /**
     * Fetches a single family document once from `families/{familyId}`.
     */
    suspend fun fetchFamily(familyId: String): Result<Family?> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy mã gia đình." }

        val snapshot = try {
            familiesCollection.document(trimmedFamilyId)
                .get()
                .await()
        } catch (e: Exception) {
            Log.e(
                TAG_FAMILY_NAME_DEBUG,
                "fetchFamily failed: familyId=$trimmedFamilyId, error=${e.javaClass.simpleName}: ${e.message}",
                e
            )
            throw e
        }

        val exists = snapshot.exists()
        val rawName = snapshot.getString("name")?.trim().orEmpty()
        val fallbackName = snapshot.getString("familyName")?.trim().orEmpty()
        val resolvedName = rawName.ifBlank { fallbackName }

        Log.d(
            TAG_FAMILY_NAME_DEBUG,
            "fetchFamily snapshot: familyId=$trimmedFamilyId, exists=$exists, rawName='$rawName', fallbackFamilyName='$fallbackName', resolvedName='$resolvedName'"
        )

        if (!exists) {
            return@runCatching null
        }

        val parsed = snapshot.toObject(Family::class.java)
        val baseFamily = parsed ?: Family(
            id = snapshot.id,
            name = resolvedName,
            adminId = snapshot.getString("adminId")?.trim().orEmpty(),
            inviteCode = snapshot.getString("inviteCode")?.trim().orEmpty()
        )
        baseFamily.copy(
            id = baseFamily.id.ifBlank { snapshot.id },
            name = resolvedName.ifBlank { baseFamily.name.trim() }
        )
    }

    /**
     * Fetches a single family member document once from `families/{familyId}/members/{uid}`.
     */
    suspend fun fetchFamilyMember(familyId: String, uid: String): Result<FamilyMember?> = runCatching {
        val trimmedFamilyId = familyId.trim()
        val trimmedUid = uid.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy mã gia đình." }
        require(trimmedUid.isNotEmpty()) { "Không tìm thấy mã thành viên." }

        val snapshot = familiesCollection.document(trimmedFamilyId)
            .collection(COLLECTION_MEMBERS)
            .document(trimmedUid)
            .get()
            .await()

        snapshot.toObject(FamilyMember::class.java)?.let { member ->
            if (member.uid.isBlank()) member.copy(uid = snapshot.id) else member
        }
    }

    /**
     * Fetches all members of a family once from `families/{familyId}/members`.
     */
    suspend fun fetchFamilyMembers(familyId: String): Result<List<FamilyMember>> = runCatching {
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy mã gia đình." }

        val snapshot = familiesCollection.document(trimmedFamilyId)
            .collection(COLLECTION_MEMBERS)
            .get()
            .await()

        snapshot.documents.mapNotNull { doc ->
            doc.toObject(FamilyMember::class.java)?.let { member ->
                if (member.uid.isBlank()) member.copy(uid = doc.id) else member
            }
        }
    }

    /**
     * Observes real-time updates of `families/{familyId}/members`.
     */
    fun observeFamilyMembers(familyId: String): Flow<List<FamilyMember>> = callbackFlow {
        val trimmedFamilyId = familyId.trim()
        if (trimmedFamilyId.isEmpty()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = familiesCollection.document(trimmedFamilyId)
            .collection(COLLECTION_MEMBERS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val members = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toObject(FamilyMember::class.java)?.let { member ->
                        if (member.uid.isBlank()) member.copy(uid = doc.id) else member
                    }
                }
                trySend(members)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Allows a non-admin member to leave the family they joined (e.g. wrong invite code).
     * Atomically deletes `families/{familyId}/members/{currentUid}`, deactivates any active
     * medications belonging to `currentUid`, and clears `familyId` on `users/{currentUid}`
     * while resetting `role` to `"MEMBER"`.
     */
    suspend fun leaveFamily(familyId: String): Result<Unit> = runCatching {
        val currentUser = auth.currentUser
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val currentUid = currentUser.uid
        val trimmedFamilyId = familyId.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy mã gia đình." }

        val familyRef = familiesCollection.document(trimmedFamilyId)
        val familySnapshot = familyRef.get().await()
        val family = familySnapshot.toObject(Family::class.java)
        if (family?.adminId == currentUid) {
            throw IllegalStateException("Quản trị viên không thể tự rời khỏi gia đình.")
        }

        val memberRef = familyRef.collection(COLLECTION_MEMBERS).document(currentUid)
        val memberSnapshot = memberRef.get().await()
        val memberRole = memberSnapshot.getString(FIELD_ROLE).orEmpty()
        if (memberRole.equals(User.ROLE_ADMIN, ignoreCase = true)) {
            throw IllegalStateException("Quản trị viên không thể tự rời khỏi gia đình.")
        }

        val userRef = usersCollection.document(currentUid)
        val batch = db.batch()
        batch.delete(memberRef)
        deactivateMemberMedications(familyRef, currentUid, batch)
        batch.update(
            userRef,
            mapOf(
                FIELD_FAMILY_ID to null,
                FIELD_ROLE to User.ROLE_MEMBER
            )
        )
        batch.commit().await()
    }

    /**
     * Allows the family Admin to remove another member from the family.
     * Atomically deletes `families/{familyId}/members/{targetUid}` and deactivates
     * any active medications belonging to `targetUid` (client-filtered from `isActive == true`
     * to avoid requiring a Composite Index on Spark).
     * Also attempts a non-fatal best-effort cleanup of `users/{targetUid}`.
     */
    suspend fun removeMember(familyId: String, targetUid: String): Result<Unit> = runCatching {
        val currentUser = auth.currentUser
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val currentUid = currentUser.uid
        val trimmedFamilyId = familyId.trim()
        val trimmedTargetUid = targetUid.trim()

        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy mã gia đình." }
        require(trimmedTargetUid.isNotEmpty()) { "Không tìm thấy mã thành viên." }
        require(trimmedTargetUid != currentUid) { "Không thể tự xóa chính mình khỏi gia đình." }

        val familyRef = familiesCollection.document(trimmedFamilyId)
        val familySnapshot = familyRef.get().await()
        val family = familySnapshot.toObject(Family::class.java)
            ?: throw IllegalStateException("Không tìm thấy thông tin gia đình.")

        if (family.adminId != currentUid) {
            throw IllegalStateException("Chỉ quản trị viên mới có quyền xóa thành viên.")
        }
        if (trimmedTargetUid == family.adminId) {
            throw IllegalArgumentException("Không thể xóa quản trị viên khỏi gia đình.")
        }

        val memberRef = familyRef.collection(COLLECTION_MEMBERS).document(trimmedTargetUid)
        val batch = db.batch()
        batch.delete(memberRef)
        deactivateMemberMedications(familyRef, trimmedTargetUid, batch)
        batch.commit().await()

        // Best-effort secondary cleanup; member devices also self-heal if rules deny cross-user writes.
        try {
            usersCollection.document(trimmedTargetUid)
                .update(
                    mapOf(
                        FIELD_FAMILY_ID to null,
                        FIELD_ROLE to User.ROLE_MEMBER
                    )
                )
                .await()
        } catch (_: Exception) {
            // Non-fatal (e.g., PERMISSION_DENIED under strict user-owned Security Rules)
        }
    }

    /**
     * Checks directly from Firestore (`Source.SERVER`) whether
     * `families/{familyId}/members/{uid}` still exists.
     * Refreshes/validates the current auth token before querying to avoid cold-start false
     * `PERMISSION_DENIED` errors.
     * Returns `Result.success(false)` only when the server confirms the document does not exist
     * or returns `PERMISSION_DENIED` while `auth.currentUser != null`.
     * Network/unavailable errors return `Result.failure`.
     */
    suspend fun isUserStillMember(familyId: String, uid: String): Result<Boolean> = runCatching {
        val trimmedFamilyId = familyId.trim()
        val trimmedUid = uid.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy mã gia đình." }
        require(trimmedUid.isNotEmpty()) { "Không tìm thấy mã thành viên." }

        val currentUser = auth.currentUser
        if (currentUser != null) {
            try {
                currentUser.getIdToken(false).await()
            } catch (_: Exception) {
            }
        }

        val memberRef = familiesCollection.document(trimmedFamilyId)
            .collection(COLLECTION_MEMBERS)
            .document(trimmedUid)

        try {
            val snapshot = memberRef.get(Source.SERVER).await()
            snapshot.exists()
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> {
                    if (auth.currentUser != null) {
                        false
                    } else {
                        throw e
                    }
                }
                FirebaseFirestoreException.Code.UNAVAILABLE -> throw e
                else -> throw e
            }
        }
    }

    /**
     * Observes real-time membership status of `families/{familyId}/members/{uid}`.
     * Ignores empty snapshots coming only from local cache before server sync, and closes with
     * error on `PERMISSION_DENIED` (without emitting `false`) so callers can verify with
     * [isUserStillMember].
     */
    fun observeMembershipStatus(familyId: String, uid: String): Flow<Boolean> = callbackFlow {
        val trimmedFamilyId = familyId.trim()
        val trimmedUid = uid.trim()
        if (trimmedFamilyId.isEmpty() || trimmedUid.isEmpty()) {
            trySend(false)
            close()
            return@callbackFlow
        }

        val registration = familiesCollection.document(trimmedFamilyId)
            .collection(COLLECTION_MEMBERS)
            .document(trimmedUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    if (!snapshot.exists() && snapshot.metadata.isFromCache) {
                        return@addSnapshotListener
                    }
                    trySend(snapshot.exists())
                }
            }

        awaitClose { registration.remove() }
    }

    /**
     * Updates the [HealthProfile] of a specific member at `families/{familyId}/members/{uid}`.
     */
    suspend fun updateHealthProfile(
        familyId: String,
        uid: String,
        healthProfile: HealthProfile
    ): Result<Unit> = runCatching {
        val trimmedFamilyId = familyId.trim()
        val trimmedUid = uid.trim()
        require(trimmedFamilyId.isNotEmpty()) { "Không tìm thấy mã gia đình." }
        require(trimmedUid.isNotEmpty()) { "Không tìm thấy mã thành viên." }
        val sanitizedProfile = if (healthProfile.heightCm != 0.0) {
            val rawHeight = healthProfile.heightCm
            val normalizedHeight = if (rawHeight > 0.0 && rawHeight < 3.0) rawHeight * 100.0 else rawHeight
            val heightError = HealthMetricRepository.validateHeightCm(normalizedHeight)
            require(heightError == null) { heightError ?: "Chiều cao không hợp lệ." }
            healthProfile.copy(heightCm = normalizedHeight)
        } else {
            healthProfile
        }

        familiesCollection.document(trimmedFamilyId)
            .collection(COLLECTION_MEMBERS)
            .document(trimmedUid)
            .update(FIELD_HEALTH_PROFILE, sanitizedProfile)
            .await()
    }

    private suspend fun deactivateMemberMedications(
        familyRef: DocumentReference,
        memberUid: String,
        batch: WriteBatch
    ) {
        val activeMedicationsSnapshot = familyRef.collection(COLLECTION_MEDICATIONS)
            .whereEqualTo(FIELD_IS_ACTIVE, true)
            .get()
            .await()

        val targetMemberMedDocs = activeMedicationsSnapshot.documents.filter { doc ->
            doc.getString(FIELD_MEMBER_ID)?.trim() == memberUid
        }
        for (medDoc in targetMemberMedDocs) {
            batch.update(medDoc.reference, FIELD_IS_ACTIVE, false)
        }
    }

    private suspend fun generateUniqueInviteCode(): String {
        repeat(MAX_CODE_GENERATION_ATTEMPTS) {
            val candidate = buildString(INVITE_CODE_LENGTH) {
                repeat(INVITE_CODE_LENGTH) {
                    append(INVITE_CODE_ALPHABET[random.nextInt(INVITE_CODE_ALPHABET.length)])
                }
            }
            val existing = inviteCodesCollection.document(candidate).get().await()
            if (!existing.exists()) {
                return candidate
            }
        }
        throw IllegalStateException("Không thể tạo mã gia đình mới. Vui lòng thử lại.")
    }

    companion object {
        private const val TAG_FAMILY_NAME_DEBUG = "FamilyNameDebug"

        private const val COLLECTION_FAMILIES = "families"
        private const val COLLECTION_INVITE_CODES = "inviteCodes"
        private const val COLLECTION_MEMBERS = "members"
        private const val COLLECTION_MEDICATIONS = "medications"
        private const val COLLECTION_USERS = "users"

        private const val FIELD_FAMILY_ID = "familyId"
        private const val FIELD_ROLE = "role"
        private const val FIELD_HEALTH_PROFILE = "healthProfile"
        private const val FIELD_IS_ACTIVE = "isActive"
        private const val FIELD_MEMBER_ID = "memberId"

        private const val DEFAULT_ADMIN_RELATION = "Quản trị viên"
        private const val DEFAULT_MEMBER_RELATION = "Thành viên"

        private const val INVITE_CODE_LENGTH = 6
        private const val MAX_CODE_GENERATION_ATTEMPTS = 10

        // Excludes ambiguous characters: O, 0, I, 1
        private const val INVITE_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }
}
