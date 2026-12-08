package com.familycare.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/**
 * Result of requesting a Google ID token via Android Credential Manager.
 */
sealed interface GoogleIdTokenResult {
    data class Success(val idToken: String) : GoogleIdTokenResult
    data object Cancelled : GoogleIdTokenResult
    data object MissingWebClientId : GoogleIdTokenResult
    data class Error(val message: String) : GoogleIdTokenResult
}

/**
 * Shared helper for obtaining a Google ID token using Credential Manager.
 */
object GoogleSignInHelper {

    fun resolveWebClientId(context: Context): String? {
        return try {
            val resId = context.resources.getIdentifier(
                "default_web_client_id",
                "string",
                context.packageName
            )
            if (resId == 0) null else context.getString(resId)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun requestGoogleIdToken(
        activityContext: Context,
        credentialManager: CredentialManager = CredentialManager.create(activityContext)
    ): GoogleIdTokenResult {
        val webClientId = resolveWebClientId(activityContext)
        if (webClientId.isNullOrBlank()) {
            return GoogleIdTokenResult.MissingWebClientId
        }

        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result = credentialManager.getCredential(
                context = activityContext,
                request = request
            )

            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                GoogleIdTokenResult.Success(googleIdTokenCredential.idToken)
            } else {
                GoogleIdTokenResult.Error("Không nhận được thông tin đăng nhập Google hợp lệ")
            }
        } catch (_: GetCredentialCancellationException) {
            GoogleIdTokenResult.Cancelled
        } catch (e: GoogleIdTokenParsingException) {
            GoogleIdTokenResult.Error(e.localizedMessage ?: "Lỗi phân tích Google ID Token")
        } catch (e: GetCredentialException) {
            GoogleIdTokenResult.Error(e.localizedMessage ?: "Đăng nhập Google thất bại")
        } catch (e: Exception) {
            GoogleIdTokenResult.Error(e.localizedMessage ?: "Đăng nhập Google thất bại")
        }
    }
}
