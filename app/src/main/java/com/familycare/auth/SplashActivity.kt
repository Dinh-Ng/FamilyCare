package com.familycare.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.User
import com.familycare.data.repository.AuthRepository
import com.familycare.data.repository.FamilyRepository
import com.familycare.notification.MedicationAlarmScheduler
import com.familycare.util.SessionManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SplashActivity : AppCompatActivity() {

    private lateinit var authRepository: AuthRepository
    private lateinit var familyRepository: FamilyRepository
    private lateinit var sessionManager: SessionManager
    private lateinit var pbSplashLoading: ProgressBar
    private lateinit var tvSplashStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_splash)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.splashRoot)) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        authRepository = AuthRepository()
        familyRepository = FamilyRepository()
        sessionManager = SessionManager(this)
        pbSplashLoading = findViewById(R.id.pbSplashLoading)
        tvSplashStatus = findViewById(R.id.tvSplashStatus)

        checkStartupSession()
    }

    private fun checkStartupSession() {
        val currentUid = authRepository.currentUid
        if (currentUid == null) {
            lifecycleScope.launch {
                delay(SPLASH_GUEST_DELAY_MS)
                openLogin()
            }
            return
        }

        pbSplashLoading.visibility = View.VISIBLE
        tvSplashStatus.visibility = View.VISIBLE

        lifecycleScope.launch {
            authRepository.fetchUser(currentUid)
                .onSuccess { user ->
                    if (user != null) {
                        val familyId = user.familyId?.trim().orEmpty()
                        if (familyId.isNotEmpty()) {
                            val membershipResult = familyRepository.isUserStillMember(familyId, user.uid)
                            when {
                                membershipResult.getOrNull() == true -> {
                                    sessionManager.saveUserSession(user)
                                    openHome(SessionManager.toUiRole(user.role))
                                }
                                membershipResult.getOrNull() == false -> {
                                    sessionManager.saveUserSession(
                                        user.copy(familyId = null, role = User.ROLE_MEMBER)
                                    )
                                    authRepository.clearOwnFamilyBinding()
                                    MedicationAlarmScheduler.cancelAllAlarms(this@SplashActivity)
                                    sessionManager.clearFamilyInfo()
                                    Toast.makeText(
                                        this@SplashActivity,
                                        "Bạn không còn thuộc gia đình trước đó",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    openRoleSelection()
                                }
                                else -> {
                                    val error = membershipResult.exceptionOrNull()
                                    val isUnavailable = isUnavailableError(error)
                                    val canFallbackHome = isUnavailable &&
                                        sessionManager.isLoggedIn() &&
                                        sessionManager.getUid() == currentUid &&
                                        sessionManager.getFamilyId() == familyId
                                    if (canFallbackHome) {
                                        openHome(sessionManager.getRole())
                                    } else {
                                        Toast.makeText(
                                            this@SplashActivity,
                                            "Không thể kết nối mạng. Vui lòng đăng nhập lại.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        openLogin()
                                    }
                                }
                            }
                        } else {
                            sessionManager.saveUserSession(user)
                            openRoleSelection()
                        }
                    } else {
                        authRepository.signOut()
                        sessionManager.clearSession()
                        openLogin()
                    }
                }
                .onFailure { error ->
                    val isUnavailable = isUnavailableError(error)
                    val canFallbackHome = isUnavailable &&
                        sessionManager.isLoggedIn() &&
                        sessionManager.getUid() == currentUid &&
                        !sessionManager.getFamilyId().isNullOrBlank()
                    if (canFallbackHome) {
                        openHome(sessionManager.getRole())
                    } else {
                        Toast.makeText(
                            this@SplashActivity,
                            "Không thể kết nối mạng. Vui lòng đăng nhập lại.",
                            Toast.LENGTH_SHORT
                        ).show()
                        openLogin()
                    }
                }
        }
    }

    private fun openHome(uiRole: String) {
        val intent = Intent(this, HomeActivity::class.java).apply {
            putExtra(HomeActivity.EXTRA_USER_ROLE, uiRole)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(intent)
        finish()
    }

    private fun isUnavailableError(error: Throwable?): Boolean {
        var current = error
        while (current != null) {
            if (current is FirebaseFirestoreException) {
                return current.code == FirebaseFirestoreException.Code.UNAVAILABLE
            }
            current = current.cause
        }
        return false
    }

    private fun openRoleSelection() {
        val intent = Intent(this, RoleSelectionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(intent)
        finish()
    }

    private fun openLogin() {
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
    }

    companion object {
        private const val SPLASH_GUEST_DELAY_MS = 500L
    }
}
