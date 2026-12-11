package com.familycare.auth

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.lifecycleScope
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.repository.AuthRepository
import com.familycare.util.SessionManager
import kotlinx.coroutines.launch

class RoleSelectionActivity : AppCompatActivity() {
    private enum class Role { PARENT, MEMBER }

    private var selectedRole = Role.PARENT
    private var isNavigatingBack = false
    private lateinit var authRepository: AuthRepository
    private lateinit var sessionManager: SessionManager
    private lateinit var backButton: TextView
    private lateinit var continueButton: Button
    private lateinit var parentCard: LinearLayout
    private lateinit var memberCard: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_role_selection)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val rootView = findViewById<View>(R.id.roleSelectionRoot)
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

        backButton = findViewById(R.id.btnRoleBack)
        backButton.setOnClickListener { navigateBackToLogin() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                navigateBackToLogin()
            }
        })

        parentCard = findViewById(R.id.parentRoleCard)
        memberCard = findViewById(R.id.memberRoleCard)
        val parentCheck = findViewById<TextView>(R.id.parentRoleCheck)
        val memberCheck = findViewById<TextView>(R.id.memberRoleCheck)
        continueButton = findViewById(R.id.continueRoleButton)

        fun renderSelection() {
            val parentSelected = selectedRole == Role.PARENT
            parentCard.setBackgroundResource(
                if (parentSelected) R.drawable.bg_role_card_selected else R.drawable.bg_login_card
            )
            parentCard.backgroundTintList = null
            parentCheck.text = if (parentSelected) "✓" else "○"
            parentCheck.backgroundTintList = if (parentSelected) {
                ColorStateList.valueOf(Color.rgb(0, 107, 88))
            } else null
            parentCheck.setTextColor(
                if (parentSelected) Color.WHITE
                else Color.parseColor("#007F6B")
            )

            memberCard.setBackgroundResource(
                if (parentSelected) R.drawable.bg_login_card else R.drawable.bg_role_card_selected
            )
            memberCard.backgroundTintList = null
            memberCheck.text = if (parentSelected) "○" else "✓"
            memberCheck.backgroundTintList = if (parentSelected) null else {
                ColorStateList.valueOf(Color.rgb(0, 107, 88))
            }
            memberCheck.setTextColor(
                if (parentSelected) Color.parseColor("#007F6B")
                else Color.WHITE
            )
            continueButton.text = if (parentSelected) {
                "Tiếp tục với vai trò Bố / Mẹ  ➜"
            } else {
                "Tiếp tục với vai trò Ông / Bà  ➜"
            }
        }

        parentCard.setOnClickListener {
            selectedRole = Role.PARENT
            renderSelection()
        }
        memberCard.setOnClickListener {
            selectedRole = Role.MEMBER
            renderSelection()
        }
        continueButton.setOnClickListener {
            if (isNavigatingBack) return@setOnClickListener
            val uiRole = if (selectedRole == Role.PARENT) {
                HomeActivity.ROLE_PARENT
            } else {
                HomeActivity.ROLE_MEMBER
            }
            val firestoreRole = SessionManager.toFirestoreRole(uiRole)
            val uid = authRepository.currentUid ?: sessionManager.getUid()
            if (uid.isNullOrBlank()) {
                Toast.makeText(
                    this,
                    "Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.",
                    Toast.LENGTH_SHORT
                ).show()
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
                return@setOnClickListener
            }

            setLoading(true)
            lifecycleScope.launch {
                authRepository.updateUserRole(uid, firestoreRole)
                    .onSuccess {
                        sessionManager.saveRole(uiRole)
                        val destination = if (selectedRole == Role.PARENT) {
                            CreateFamilyActivity::class.java
                        } else {
                            JoinFamilyActivity::class.java
                        }
                        setLoading(false)
                        renderSelection()
                        startActivity(Intent(this@RoleSelectionActivity, destination))
                    }
                    .onFailure { error ->
                        setLoading(false)
                        renderSelection()
                        Toast.makeText(
                            this@RoleSelectionActivity,
                            error.localizedMessage ?: "Không thể cập nhật vai trò",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
        }

        renderSelection()
    }

    private fun setLoading(isLoading: Boolean) {
        backButton.isEnabled = !isLoading
        continueButton.isEnabled = !isLoading
        parentCard.isEnabled = !isLoading
        memberCard.isEnabled = !isLoading
        if (isLoading) {
            continueButton.text = "Đang lưu vai trò..."
        }
    }

    private fun navigateBackToLogin() {
        if (isNavigatingBack) return
        isNavigatingBack = true
        backButton.isEnabled = false
        continueButton.isEnabled = false
        parentCard.isEnabled = false
        memberCard.isEnabled = false

        SessionManager.isLoggingOut = true
        sessionManager.clearSession()
        authRepository.signOut()

        lifecycleScope.launch {
            try {
                CredentialManager.create(this@RoleSelectionActivity)
                    .clearCredentialState(ClearCredentialStateRequest())
            } catch (_: Exception) {
                // Ignore credential state clear errors on unsupported devices or when no credential exists.
            }
            val intent = Intent(this@RoleSelectionActivity, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }
    }
}
