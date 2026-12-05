package com.familycare.auth

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.android.material.textfield.TextInputEditText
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

        authRepository = AuthRepository()
        sessionManager = SessionManager(this)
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

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        checkAutoLogin()
    }

    private fun checkAutoLogin() {
        val currentUid = authRepository.currentUid ?: return
        setLoading(true)
        lifecycleScope.launch {
            authRepository.fetchUser(currentUid)
                .onSuccess { user ->
                    if (user != null) {
                        handleAuthenticatedUser(user)
                    } else {
                        setLoading(false)
                    }
                }
                .onFailure {
                    setLoading(false)
                }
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
        val webClientId = resolveWebClientId()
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
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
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
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (_: GetCredentialCancellationException) {
                setLoading(false)
            } catch (e: GoogleIdTokenParsingException) {
                setLoading(false)
                Toast.makeText(
                    this@LoginActivity,
                    e.localizedMessage ?: "Lỗi phân tích Google ID Token",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: GetCredentialException) {
                setLoading(false)
                Toast.makeText(
                    this@LoginActivity,
                    e.localizedMessage ?: "Đăng nhập Google thất bại",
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

    private fun resolveWebClientId(): String? {
        return try {
            val resId = resources.getIdentifier("default_web_client_id", "string", packageName)
            if (resId == 0) null else getString(resId)
        } catch (_: Exception) {
            null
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
}
