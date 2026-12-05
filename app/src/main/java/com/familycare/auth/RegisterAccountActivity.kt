package com.familycare.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.familycare.R
import com.familycare.data.repository.AuthRepository
import com.familycare.util.SessionManager
import kotlinx.coroutines.launch

class RegisterAccountActivity : AppCompatActivity() {

    private lateinit var authRepository: AuthRepository
    private lateinit var sessionManager: SessionManager
    private lateinit var registerButton: Button
    private lateinit var tvBackToLogin: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register_account)

        authRepository = AuthRepository()
        sessionManager = SessionManager(this)

        val nameInput = findViewById<EditText>(R.id.nameInput)
        val emailInput = findViewById<EditText>(R.id.emailInput)
        val passwordInput = findViewById<EditText>(R.id.passwordInput)
        val confirmPasswordInput = findViewById<EditText>(R.id.confirmPasswordInput)
        registerButton = findViewById(R.id.registerButton)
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

        tvBackToLogin.setOnClickListener {
            finish()
        }
    }

    private fun setLoading(isLoading: Boolean) {
        registerButton.isEnabled = !isLoading
        registerButton.text = if (isLoading) "Đang tạo tài khoản..." else "Tạo tài khoản  ➜"
        tvBackToLogin.isEnabled = !isLoading
    }
}
