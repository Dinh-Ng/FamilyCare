package com.familycare.auth

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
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
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var authRepository: AuthRepository
    private lateinit var sessionManager: SessionManager
    private lateinit var credentialManager: CredentialManager

    private lateinit var edtEmail: TextInputEditText
    private lateinit var edtPassword: TextInputEditText
    private lateinit var btnLogin: Button
    private lateinit var btnGoogle: View
    private lateinit var tvForgotPassword: TextView
    private lateinit var tvRegister: TextView

    private var isPasswordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.login)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val rootView = findViewById<View>(R.id.main)
        WindowInsetsControllerCompat(window, rootView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        val initialLeft = rootView.paddingLeft
        val initialTop = rootView.paddingTop
        val initialRight = rootView.paddingRight
        val initialBottom = rootView.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(
                initialLeft + systemBars.left,
                initialTop + systemBars.top,
                initialRight + systemBars.right,
                initialBottom + maxOf(systemBars.bottom, ime.bottom)
            )
            insets
        }
        ViewCompat.requestApplyInsets(rootView)

        authRepository = AuthRepository()
        sessionManager = SessionManager(this)
        SessionManager.isLoggingOut = false
        credentialManager = CredentialManager.create(this)

        edtEmail = findViewById(R.id.edtEmail)
        edtPassword = findViewById(R.id.edtPassword)
        btnLogin = findViewById(R.id.btnLogin)
        btnGoogle = findViewById(R.id.btnGoogle)
        tvForgotPassword = findViewById(R.id.tvForgotPassword)
        tvRegister = findViewById(R.id.tvRegister)

        findViewById<ImageButton>(R.id.btnTogglePassword).setOnClickListener {
            togglePasswordVisibility()
        }

        tvRegister.setOnClickListener {
            startActivity(Intent(this, RegisterAccountActivity::class.java))
        }

        btnLogin.setOnClickListener {
            signInWithEmail()
        }

        tvForgotPassword.setOnClickListener {
            sendPasswordReset()
        }

        btnGoogle.setOnClickListener {
            signInWithGoogle()
        }

        val pendingAuthResult = authRepository.getPendingAuthResult()
        if (pendingAuthResult != null) {
            handlePendingAuthResult(pendingAuthResult)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        authRepository.getPendingAuthResult()?.let { pendingAuthResult ->
            handlePendingAuthResult(pendingAuthResult)
        }
    }

    private fun signInWithEmail() {
        val email = edtEmail.text?.toString()?.trim().orEmpty()
        val password = edtPassword.text?.toString().orEmpty()

        if (email.isBlank() || password.isBlank()) {
            Toast.makeText(this, "Vui lòng nhập đầy đủ email và mật khẩu", Toast.LENGTH_SHORT).show()
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            authRepository.signInWithEmail(email, password)
                .onSuccess { user ->
                    handleAuthenticatedUser(user)
                }
                .onFailure { error ->
                    setLoading(false)
                    Toast.makeText(
                        this@LoginActivity,
                        error.localizedMessage ?: "Đăng nhập thất bại",
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    private fun sendPasswordReset() {
        val email = edtEmail.text?.toString()?.trim().orEmpty()
        if (email.isBlank()) {
            Toast.makeText(
                this,
                "Vui lòng nhập email để đặt lại mật khẩu",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            authRepository.sendPasswordResetEmail(email)
                .onSuccess {
                    setLoading(false)
                    Toast.makeText(
                        this@LoginActivity,
                        "Đã gửi email đặt lại mật khẩu. Vui lòng kiểm tra hộp thư.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                .onFailure { error ->
                    setLoading(false)
                    Toast.makeText(
                        this@LoginActivity,
                        error.localizedMessage ?: "Không thể gửi email đặt lại mật khẩu",
                        Toast.LENGTH_LONG
                    ).show()
                }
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

        sessionManager.clearSession()
        setLoading(true)
        lifecycleScope.launch {
            try {
                val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInWithGoogleOption)
                    .build()

                val result = credentialManager.getCredential(
                    context = this@LoginActivity,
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
                                this@LoginActivity,
                                error.localizedMessage ?: "Đăng nhập Google thất bại",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                } else {
                    setLoading(false)
                    Toast.makeText(
                        this@LoginActivity,
                        "Không nhận được thông tin đăng nhập Google hợp lệ",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: GetCredentialCancellationException) {
                setLoading(false)
                Toast.makeText(
                    this@LoginActivity,
                    "Đã hủy chọn tài khoản Google",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: GetCredentialException) {
                Log.d(TAG_AUTH_DEBUG, "CredentialManager failed: ${e::class.java.simpleName} - ${e.message}")
                startGoogleWebOAuthFallback()
            } catch (e: SecurityException) {
                Log.d(TAG_AUTH_DEBUG, "CredentialManager failed: ${e::class.java.simpleName} - ${e.message}")
                startGoogleWebOAuthFallback()
            } catch (e: TimeoutCancellationException) {
                Log.d(TAG_AUTH_DEBUG, "CredentialManager failed: ${e::class.java.simpleName} - ${e.message}")
                startGoogleWebOAuthFallback()
            } catch (e: GoogleIdTokenParsingException) {
                setLoading(false)
                Toast.makeText(
                    this@LoginActivity,
                    e.localizedMessage ?: "Lỗi phân tích Google ID Token",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                setLoading(false)
                Toast.makeText(
                    this@LoginActivity,
                    e.localizedMessage ?: "Đăng nhập Google thất bại",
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
        } catch (e: Exception) {
            setLoading(false)
            Toast.makeText(
                this,
                logAndFormatWebOAuthError(e),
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
                    "Đăng nhập Google qua trình duyệt thất bại",
                    Toast.LENGTH_LONG
                ).show()
                return@addOnSuccessListener
            }
            completeOAuthFirebaseUser(firebaseUser)
        }.addOnFailureListener(this) { error ->
            setLoading(false)
            Toast.makeText(
                this,
                logAndFormatWebOAuthError(error),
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
                        this@LoginActivity,
                        error.localizedMessage ?: "Đăng nhập Google thất bại",
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    private fun logAndFormatWebOAuthError(error: Exception): String {
        val className = error::class.java.simpleName
        val errorCode = (error as? FirebaseAuthException)?.errorCode
        val errorTag = if (!errorCode.isNullOrBlank()) "$className/$errorCode" else className
        val rawMessage = error.localizedMessage ?: error.message.orEmpty()
        Log.e(TAG_AUTH_DEBUG, "Web OAuth failed [$errorTag]: $rawMessage", error)
        val detail = when {
            rawMessage.contains("cancel", ignoreCase = true) ||
                rawMessage.contains("closed", ignoreCase = true) ->
                "Đã hủy đăng nhập qua trình duyệt"
            rawMessage.contains("browser", ignoreCase = true) ||
                error is ActivityNotFoundException ->
                "Thiết bị không có trình duyệt hỗ trợ"
            else ->
                rawMessage.ifBlank { "Không thể xác thực qua trình duyệt" }
        }
        return "Đăng nhập Google thất bại [$errorTag]: $detail"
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

    private fun togglePasswordVisibility() {
        isPasswordVisible = !isPasswordVisible
        edtPassword.inputType = if (isPasswordVisible) {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        edtPassword.setSelection(edtPassword.text?.length ?: 0)
    }

    private fun setLoading(isLoading: Boolean) {
        btnLogin.isEnabled = !isLoading
        btnLogin.text = if (isLoading) "Đang xử lý..." else "Đăng nhập  →"
        btnGoogle.isEnabled = !isLoading
        btnGoogle.alpha = if (isLoading) 0.5f else 1f
        tvForgotPassword.isEnabled = !isLoading
        tvRegister.isEnabled = !isLoading
    }

    companion object {
        private const val TAG_AUTH_DEBUG = "AuthDebug"
    }
}
