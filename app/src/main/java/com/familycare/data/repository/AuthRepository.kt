package com.familycare.data.repository

import com.familycare.data.model.User
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

/**
 * Repository handling Firebase Authentication (Email/Password & Google Sign-In)
 * and synchronizing user profiles in Firestore `users/{uid}`.
 */
class AuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    private val usersCollection = db.collection(COLLECTION_USERS)

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    val currentUid: String?
        get() = auth.currentUser?.uid

    suspend fun signInWithEmail(email: String, password: String): Result<User> = runCatching {
        val authResult = auth.signInWithEmailAndPassword(email.trim(), password).await()
        val firebaseUser = authResult.user
            ?: throw IllegalStateException("Đăng nhập thất bại: không tìm thấy thông tin người dùng.")
        ensureUserDocument(firebaseUser)
    }

    suspend fun registerWithEmail(
        fullName: String,
        email: String,
        password: String
    ): Result<User> = runCatching {
        val authResult = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val firebaseUser = authResult.user
            ?: throw IllegalStateException("Đăng ký thất bại: không thể tạo tài khoản.")

        val trimmedName = fullName.trim()
        if (trimmedName.isNotEmpty()) {
            val profileUpdates = UserProfileChangeRequest.Builder()
                .setDisplayName(trimmedName)
                .build()
            firebaseUser.updateProfile(profileUpdates).await()
        }

        val newUser = User(
            uid = firebaseUser.uid,
            fullName = trimmedName,
            email = firebaseUser.email ?: email.trim(),
            role = User.ROLE_MEMBER
        )
        writeUserBatch(newUser)
        newUser
    }

    suspend fun signInWithGoogle(idToken: String): Result<User> = runCatching {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val authResult = auth.signInWithCredential(credential).await()
        val firebaseUser = authResult.user
            ?: throw IllegalStateException("Đăng nhập Google thất bại.")
        completeGoogleFirebaseUser(firebaseUser).getOrThrow()
    }

    suspend fun completeGoogleFirebaseUser(firebaseUser: FirebaseUser): Result<User> = runCatching {
        ensureUserDocument(firebaseUser)
    }

    fun buildGoogleOAuthProvider(): OAuthProvider {
        return OAuthProvider.newBuilder("google.com")
            .setScopes(listOf("email", "profile"))
            .addCustomParameter("prompt", "select_account")
            .build()
    }

    fun getPendingAuthResult(): Task<AuthResult>? = auth.pendingAuthResult

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> = runCatching {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    suspend fun fetchUser(uid: String): Result<User?> = runCatching {
        val snapshot = getDocumentFromServer(usersCollection.document(uid))
        snapshot.toObject(User::class.java)
    }

    suspend fun updateUserRole(uid: String, role: String): Result<Unit> = runCatching {
        val batch = db.batch()
        val userRef = usersCollection.document(uid)
        batch.update(userRef, FIELD_ROLE, role)
        batch.commit().await()
    }

    /**
     * Clears `familyId` (to `null`) and resets `role` to `"MEMBER"` on the signed-in user's
     * own `users/{currentUid}` document.
     */
    suspend fun clearOwnFamilyBinding(): Result<Unit> = runCatching {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")

        usersCollection.document(uid)
            .update(
                mapOf(
                    FIELD_FAMILY_ID to null,
                    FIELD_ROLE to User.ROLE_MEMBER
                )
            )
            .await()
    }

    /**
     * Atomically updates the current user's profile in `users/{uid}` (fullName, avatarKey)
     * and, if the user belongs to a family, in `families/{familyId}/members/{uid}`
     * (displayName, and relation when provided), without modifying `role` or `familyId`.
     */
    suspend fun updateOwnProfile(
        fullName: String,
        avatarKey: String,
        relation: String?
    ): Result<User> = runCatching {
        val firebaseUser = auth.currentUser
            ?: throw IllegalStateException("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.")
        val uid = firebaseUser.uid

        val trimmedName = fullName.trim()
        require(trimmedName.isNotEmpty()) { "Họ và tên không được để trống." }

        val normalizedAvatarKey = avatarKey.trim()
        val userRef = usersCollection.document(uid)
        val existingUser = getDocumentFromServer(userRef).toObject(User::class.java)
            ?: throw IllegalStateException("Không tìm thấy hồ sơ người dùng trên hệ thống.")

        val batch = db.batch()
        batch.update(
            userRef,
            mapOf(
                FIELD_FULL_NAME to trimmedName,
                FIELD_AVATAR_KEY to normalizedAvatarKey
            )
        )

        val currentFamilyId = existingUser.familyId?.trim().orEmpty()
        if (currentFamilyId.isNotEmpty()) {
            val memberRef = db.collection(COLLECTION_FAMILIES)
                .document(currentFamilyId)
                .collection(COLLECTION_MEMBERS)
                .document(uid)
            val memberUpdates = mutableMapOf<String, Any>(
                FIELD_DISPLAY_NAME to trimmedName,
                FIELD_AVATAR_KEY to normalizedAvatarKey
            )
            val trimmedRelation = relation?.trim().orEmpty()
            if (trimmedRelation.isNotEmpty()) {
                memberUpdates[FIELD_RELATION] = trimmedRelation
            }
            batch.update(memberRef, memberUpdates)
        }

        batch.commit().await()

        try {
            val profileUpdates = UserProfileChangeRequest.Builder()
                .setDisplayName(trimmedName)
                .build()
            firebaseUser.updateProfile(profileUpdates).await()
        } catch (_: Exception) {
            // Keep Firestore profile update intact if FirebaseAuth profile sync is slow/fails.
        }

        existingUser.copy(
            fullName = trimmedName,
            avatarKey = normalizedAvatarKey
        )
    }

    fun signOut() {
        auth.signOut()
    }

    private suspend fun ensureUserDocument(firebaseUser: FirebaseUser): User {
        val docRef = usersCollection.document(firebaseUser.uid)
        val snapshot = getDocumentFromServer(docRef)
        val existing = snapshot.toObject(User::class.java)
        if (existing != null) {
            return existing
        }

        val fallbackUser = User(
            uid = firebaseUser.uid,
            fullName = firebaseUser.displayName.orEmpty(),
            email = firebaseUser.email.orEmpty(),
            familyId = null,
            role = User.ROLE_MEMBER
        )
        writeUserBatch(fallbackUser)
        return fallbackUser
    }

    private suspend fun getDocumentFromServer(docRef: DocumentReference): DocumentSnapshot {
        return try {
            docRef.get(Source.SERVER).await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                docRef.get(Source.DEFAULT).await()
            } else {
                throw e
            }
        }
    }

    private suspend fun writeUserBatch(user: User) {
        val batch = db.batch()
        batch.set(usersCollection.document(user.uid), user)
        batch.commit().await()
    }

    companion object {
        private const val COLLECTION_USERS = "users"
        private const val COLLECTION_FAMILIES = "families"
        private const val COLLECTION_MEMBERS = "members"

        private const val FIELD_FAMILY_ID = "familyId"
        private const val FIELD_ROLE = "role"
        private const val FIELD_FULL_NAME = "fullName"
        private const val FIELD_AVATAR_KEY = "avatarKey"
        private const val FIELD_DISPLAY_NAME = "displayName"
        private const val FIELD_RELATION = "relation"
    }
}
