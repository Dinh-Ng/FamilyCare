package com.familycare.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.familycare.R
import com.familycare.data.model.User
import com.familycare.data.repository.FamilyRepository
import com.familycare.util.SessionManager
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch

class JoinFamilyActivity : AppCompatActivity() {

    private lateinit var familyRepository: FamilyRepository
    private lateinit var sessionManager: SessionManager

    private lateinit var backButton: View
    private lateinit var familyCodeInput: TextInputEditText
    private lateinit var joinFamilyButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_join_family)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val rootView = findViewById<View>(R.id.joinFamilyRoot)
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

        familyRepository = FamilyRepository()
        sessionManager = SessionManager(this)

        backButton = findViewById(R.id.btnJoinBack)
        familyCodeInput = findViewById(R.id.familyCodeInput)
        joinFamilyButton = findViewById(R.id.joinFamilyButton)

        backButton.setOnClickListener { finish() }

        joinFamilyButton.setOnClickListener {
            val rawCode = familyCodeInput.text?.toString().orEmpty().trim().uppercase()
            if (!validateCode(rawCode)) {
                return@setOnClickListener
            }

            val memberName = sessionManager.getFullName().orEmpty()
            setLoading(true)

            lifecycleScope.launch {
                familyRepository.joinFamily(
                    inviteCode = rawCode,
                    memberName = memberName
                ).onSuccess { inviteCode ->
                    sessionManager.saveFamilyInfo(inviteCode.familyId, inviteCode.familyName)
                    sessionManager.saveRole(User.ROLE_MEMBER)

                    setLoading(false)
                    startActivity(Intent(this@JoinFamilyActivity, MemberWelcomeActivity::class.java).apply {
                        putExtra(MemberWelcomeActivity.EXTRA_FAMILY_NAME, inviteCode.familyName)
                    })
                    finish()
                }.onFailure { error ->
                    setLoading(false)
                    Toast.makeText(
                        this@JoinFamilyActivity,
                        error.localizedMessage ?: "Không thể gia nhập gia đình. Vui lòng thử lại.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun validateCode(code: String): Boolean {
        if (code.isBlank()) {
            familyCodeInput.error = "Vui lòng nhập mã gia đình"
            familyCodeInput.requestFocus()
            return false
        }
        if (code.length != INVITE_CODE_LENGTH) {
            familyCodeInput.error = "Mã gia đình phải gồm $INVITE_CODE_LENGTH ký tự"
            familyCodeInput.requestFocus()
            return false
        }
        familyCodeInput.error = null
        return true
    }

    private fun setLoading(isLoading: Boolean) {
        joinFamilyButton.isEnabled = !isLoading
        familyCodeInput.isEnabled = !isLoading
        backButton.isEnabled = !isLoading
        joinFamilyButton.text = if (isLoading) {
            "Đang liên kết mã..."
        } else {
            "Liên kết mã  ➜"
        }
    }

    companion object {
        private const val INVITE_CODE_LENGTH = 6
    }
}
