package com.familycare.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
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
        setContentView(R.layout.activity_join_family)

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
