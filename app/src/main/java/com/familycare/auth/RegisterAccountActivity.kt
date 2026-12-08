package com.familycare.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CredentialManager
import androidx.lifecycle.lifecycleScope
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.User
import com.familycare.data.repository.AuthRepository
import com.familycare.util.SessionManager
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
    }

    private fun signInWithGoogle() {
        setLoading(true)
        lifecycleScope.launch {
            when (val tokenResult = GoogleSignInHelper.requestGoogleIdToken(this@RegisterAccountActivity, credentialManager)) {
                is GoogleIdTokenResult.MissingWebClientId -> {
                    setLoading(false)
                    Toast.makeText(
                        this@RegisterAccountActivity,
                        "Chưa cấu hình default_web_client_id trong resources. Vui lòng kiểm tra google-services.json.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                is GoogleIdTokenResult.Cancelled -> {
                    setLoading(false)
                    Toast.makeText(
                        this@RegisterAccountActivity,
                        "Đã hủy chọn tài khoản Google",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                is GoogleIdTokenResult.Error -> {
                    setLoading(false)
                    Toast.makeText(
                        this@RegisterAccountActivity,
                        tokenResult.message,
                        Toast.LENGTH_LONG
                    ).show()
                }
                is GoogleIdTokenResult.Success -> {
                    authRepository.signInWithGoogle(tokenResult.idToken)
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
}
