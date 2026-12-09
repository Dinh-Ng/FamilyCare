package com.familycare.auth

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.User
import com.familycare.data.repository.AuthRepository
import com.familycare.util.SessionManager
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

class RegisterAccountActivity : AppCompatActivity() {

    private lateinit var authRepository: AuthRepository
    private lateinit var sessionManager: SessionManager
    private lateinit var credentialManager: CredentialManager
    private lateinit var registerButton: Button
    private lateinit var btnGoogle: View
    private lateinit var tvBackToLogin: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register_account)

        authRepository = AuthRepository()
        sessionManager = SessionManager(this)
        credentialManager = CredentialManager.create(this)

        val nameInput = findViewById<EditText>(R.id.nameInput)
        val emailInput = findViewById<EditText>(R.id.emailInput)
        val passwordInput = findViewById<EditText>(R.id.passwordInput)
        val confirmPasswordInput = findViewById<EditText>(R.id.confirmPasswordInput)
        registerButton = findViewById(R.id.registerButton)
        btnGoogle = findViewById(R.id.btnGoogle)
        tvBackToLogin = findViewById(R.id.tvBackToLogin)

        registerButton.setOnClickListener {
            val name = nameInput.text.toString().trim()
            val email = emailInput.text.toString().trim()
            val password = passwordInput.text.toString()
            val confirmation = confirmPasswordInput.text.toString()

            if (name.isBlank() || email.isBlank() || password.isBlank()) {
                Toast.makeText(this, "Vui lòng nhập đầy đủ thông tin", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (password != confirmation) {
                Toast.makeText(this, "Mật khẩu xác nhận không khớp", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            setLoading(true)
            lifecycleScope.launch {
                authRepository.registerWithEmail(name, email, password)
                    .onSuccess { user ->
                        sessionManager.saveUserSession(user)
                        startActivity(Intent(this@RegisterAccountActivity, RoleSelectionActivity::class.java))
                        finish()
                    }
                    .onFailure { error ->
                        setLoading(false)
                        Toast.makeText(
                            this@RegisterAccountActivity,
                            error.localizedMessage ?: "Đăng ký thất bại",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }

        btnGoogle.setOnClickListener {
            signInWithGoogle()
        }

        tvBackToLogin.setOnClickListener {
            finish()
        }

        authRepository.getPendingAuthResult()?.let { pendingAuthResult ->
            handlePendingAuthResult(pendingAuthResult)
        }
    }

    private fun signInWithGoogle() {
        val webClientId = GoogleSignInHelper.resolveWebClientId(this)
        if (webClientId.isNullOrBlank()) {
            Toast.makeText(
                this,
                "Chưa cấu hình default_web_client_id trong resources. Vui lòng kiểm tra google-services.json.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            try {
                val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInWithGoogleOption)
                    .build()

                val result = credentialManager.getCredential(
                    context = this@RegisterAccountActivity,
                    request = request
                )

                val credential = result.credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    authRepository.signInWithGoogle(googleIdTokenCredential.idToken)
                        .onSuccess { user ->
                            handleAuthenticatedUser(user)
                        }
                        .onFailure { error ->
                            setLoading(false)
                            Toast.makeText(
                                this@RegisterAccountActivity,
                                error.localizedMessage ?: "Đăng ký Google thất bại",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                } else {
                    setLoading(false)
                    Toast.makeText(
                        this@RegisterAccountActivity,
                        "Không nhận được thông tin đăng nhập Google hợp lệ",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: GetCredentialCancellationException) {
                setLoading(false)
                Toast.makeText(
                    this@RegisterAccountActivity,
                    "Đã hủy chọn tài khoản Google",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (_: NoCredentialException) {
                Log.d(TAG_AUTH_DEBUG, "Fallback to Firebase Web OAuth...")
                startGoogleWebOAuthFallback()
            } catch (_: GetCredentialProviderConfigurationException) {
                Log.d(TAG_AUTH_DEBUG, "Fallback to Firebase Web OAuth...")
                startGoogleWebOAuthFallback()
            } catch (e: GoogleIdTokenParsingException) {
                setLoading(false)
                Toast.makeText(
                    this@RegisterAccountActivity,
                    e.localizedMessage ?: "Lỗi phân tích Google ID Token",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: GetCredentialException) {
                setLoading(false)
                Toast.makeText(
                    this@RegisterAccountActivity,
                    e.localizedMessage ?: "Đăng ký Google thất bại",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                setLoading(false)
                Toast.makeText(
                    this@RegisterAccountActivity,
                    e.localizedMessage ?: "Đăng ký Google thất bại",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun startGoogleWebOAuthFallback() {
        try {
            val task = FirebaseAuth.getInstance()
                .startActivityForSignInWithProvider(this, authRepository.buildGoogleOAuthProvider())
            attachWebOAuthListeners(task)
        } catch (_: Exception) {
            setLoading(false)
            Toast.makeText(
                this,
                "Không thể mở trình duyệt để đăng nhập Google",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun handlePendingAuthResult(pendingTask: Task<AuthResult>) {
        setLoading(true)
        attachWebOAuthListeners(pendingTask)
    }

    private fun attachWebOAuthListeners(task: Task<AuthResult>) {
        task.addOnSuccessListener(this) { authResult ->
            val firebaseUser = authResult.user
            if (firebaseUser == null) {
                setLoading(false)
                Toast.makeText(
                    this,
                    "Đăng ký Google qua trình duyệt thất bại",
                    Toast.LENGTH_LONG
                ).show()
                return@addOnSuccessListener
            }
            completeOAuthFirebaseUser(firebaseUser)
        }.addOnFailureListener(this) { error ->
            setLoading(false)
            Toast.makeText(
                this,
                resolveWebOAuthErrorMessage(error),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun completeOAuthFirebaseUser(firebaseUser: FirebaseUser) {
        lifecycleScope.launch {
            authRepository.completeGoogleFirebaseUser(firebaseUser)
                .onSuccess { user ->
                    handleAuthenticatedUser(user)
                }
                .onFailure { error ->
                    setLoading(false)
                    Toast.makeText(
                        this@RegisterAccountActivity,
                        error.localizedMessage ?: "Đăng ký Google thất bại",
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    private fun resolveWebOAuthErrorMessage(error: Exception): String {
        val message = error.localizedMessage.orEmpty()
        return when {
            message.contains("cancel", ignoreCase = true) ||
                message.contains("closed", ignoreCase = true) ->
                "Đã hủy đăng nhập Google qua trình duyệt"
            message.contains("browser", ignoreCase = true) ||
                error is ActivityNotFoundException ->
                "Thiết bị không có trình duyệt hỗ trợ đăng nhập Google"
            else ->
                message.ifBlank { "Đăng ký Google qua trình duyệt thất bại" }
        }
    }

    private fun handleAuthenticatedUser(user: User) {
        sessionManager.saveUserSession(user)
        if (!user.familyId.isNullOrBlank()) {
            val intent = Intent(this, HomeActivity::class.java).apply {
                putExtra(HomeActivity.EXTRA_USER_ROLE, SessionManager.toUiRole(user.role))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            startActivity(intent)
        } else {
            startActivity(Intent(this, RoleSelectionActivity::class.java))
        }
        finish()
    }

    private fun setLoading(isLoading: Boolean) {
        registerButton.isEnabled = !isLoading
        registerButton.text = if (isLoading) "Đang xử lý..." else "Đăng ký tài khoản  ➜"
        btnGoogle.isEnabled = !isLoading
        btnGoogle.alpha = if (isLoading) 0.5f else 1f
        tvBackToLogin.isEnabled = !isLoading
    }

    companion object {
        private const val TAG_AUTH_DEBUG = "AuthDebug"
    }
}
