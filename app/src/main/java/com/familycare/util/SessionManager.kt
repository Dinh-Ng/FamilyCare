package com.familycare.util

import android.content.Context
import android.content.SharedPreferences
import com.familycare.HomeActivity
import com.familycare.data.model.User
import com.familycare.notification.MedicationAlarmScheduler

/**
 * Centralized local session cache for uid, familyId, role, and basic profile info.
 * Uses the same SharedPreferences file and role key as [HomeActivity] so existing
 * navigation code remains compatible.
 */
class SessionManager(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences = appContext
        .getSharedPreferences(HomeActivity.PREFS_NAME, Context.MODE_PRIVATE)

    fun saveUserSession(user: User) {
        SessionManager.isLoggingOut = false
        val existingUid = getUid()
        if (!existingUid.isNullOrBlank() && existingUid != user.uid) {
            clearSession()
        }

        val previousFamilyId = getFamilyId()
        prefs.edit().apply {
            putString(KEY_UID, user.uid)
            putString(KEY_FULL_NAME, user.fullName)
            putString(KEY_EMAIL, user.email)
            putString(KEY_AVATAR_KEY, user.avatarKey.trim())
            putString(HomeActivity.KEY_USER_ROLE, toUiRole(user.role))
            if (user.familyId.isNullOrBlank()) {
                remove(KEY_FAMILY_ID)
                remove(KEY_FAMILY_NAME)
                remove(KEY_INVITE_CODE)
            } else {
                putString(KEY_FAMILY_ID, user.familyId)
                if (previousFamilyId != user.familyId) {
                    remove(KEY_FAMILY_NAME)
                    remove(KEY_INVITE_CODE)
                }
            }
            apply()
        }
    }

    fun saveRole(uiOrFirestoreRole: String) {
        prefs.edit()
            .putString(HomeActivity.KEY_USER_ROLE, toUiRole(uiOrFirestoreRole))
            .apply()
    }

    fun saveFamilyInfo(familyId: String, familyName: String? = null) {
        prefs.edit().apply {
            putString(KEY_FAMILY_ID, familyId)
            val sanitizedName = familyName?.trim()
            if (!sanitizedName.isNullOrBlank() && sanitizedName != PLACEHOLDER_UPDATING) {
                putString(KEY_FAMILY_NAME, sanitizedName)
            }
            apply()
        }
    }

    fun saveInviteCode(inviteCode: String?) {
        prefs.edit().apply {
            if (!inviteCode.isNullOrBlank()) {
                putString(KEY_INVITE_CODE, inviteCode.trim())
            } else {
                remove(KEY_INVITE_CODE)
            }
            apply()
        }
    }

    fun saveAvatarKey(avatarKey: String) {
        prefs.edit()
            .putString(KEY_AVATAR_KEY, avatarKey.trim())
            .apply()
    }

    fun saveProfileInfo(fullName: String, avatarKey: String) {
        prefs.edit().apply {
            putString(KEY_FULL_NAME, fullName)
            putString(KEY_AVATAR_KEY, avatarKey.trim())
            apply()
        }
    }

    fun getUid(): String? = prefs.getString(KEY_UID, null)

    fun getFullName(): String? = prefs.getString(KEY_FULL_NAME, null)

    fun getEmail(): String? = prefs.getString(KEY_EMAIL, null)

    fun getAvatarKey(): String? = prefs.getString(KEY_AVATAR_KEY, null)

    fun getFamilyId(): String? = prefs.getString(KEY_FAMILY_ID, null)

    fun getFamilyName(): String? = prefs.getString(KEY_FAMILY_NAME, null)
        ?.trim()
        ?.takeIf { it.isNotBlank() && it != PLACEHOLDER_UPDATING }

    fun getInviteCode(): String? = prefs.getString(KEY_INVITE_CODE, null)

    fun getRole(): String =
        prefs.getString(HomeActivity.KEY_USER_ROLE, HomeActivity.ROLE_PARENT)
            ?: HomeActivity.ROLE_PARENT

    fun isLoggedIn(): Boolean = !getUid().isNullOrBlank()

    fun clearFamilyInfo() {
        prefs.edit().apply {
            remove(KEY_FAMILY_ID)
            remove(KEY_FAMILY_NAME)
            remove(KEY_INVITE_CODE)
            putString(HomeActivity.KEY_USER_ROLE, HomeActivity.ROLE_MEMBER)
            apply()
        }
    }

    fun clearSession() {
        MedicationAlarmScheduler.cancelAllAlarms(appContext)
        prefs.edit().clear().apply()
    }

    companion object {
        @Volatile
        var isLoggingOut: Boolean = false

        private const val KEY_UID = "user_uid"
        private const val KEY_FULL_NAME = "user_full_name"
        private const val KEY_EMAIL = "user_email"
        private const val KEY_AVATAR_KEY = "user_avatar_key"
        private const val KEY_FAMILY_ID = "user_family_id"
        private const val KEY_FAMILY_NAME = "user_family_name"
        private const val KEY_INVITE_CODE = "invite_code"
        private const val PLACEHOLDER_UPDATING = "Đang cập nhật..."

        /**
         * Maps Firestore role ("ADMIN" / "MEMBER") to UI navigation role ("PARENT" / "MEMBER").
         */
        fun toUiRole(role: String): String = when (role.uppercase()) {
            User.ROLE_ADMIN, HomeActivity.ROLE_PARENT -> HomeActivity.ROLE_PARENT
            else -> HomeActivity.ROLE_MEMBER
        }

        /**
         * Maps UI navigation role ("PARENT" / "MEMBER") to Firestore role ("ADMIN" / "MEMBER").
         */
        fun toFirestoreRole(role: String): String = when (role.uppercase()) {
            HomeActivity.ROLE_PARENT, User.ROLE_ADMIN -> User.ROLE_ADMIN
            else -> User.ROLE_MEMBER
        }
    }
}
