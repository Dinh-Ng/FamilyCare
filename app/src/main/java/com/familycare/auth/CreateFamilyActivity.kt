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

class CreateFamilyActivity : AppCompatActivity() {

    private lateinit var familyRepository: FamilyRepository
    private lateinit var sessionManager: SessionManager

    private lateinit var familyNameInput: TextInputEditText
    private lateinit var emergencyPhoneInput: TextInputEditText
    private lateinit var createFamilyButton: Button
    private lateinit var backButton: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_create_family)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val rootView = findViewById<View>(R.id.createFamilyRoot)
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

        backButton = findViewById(R.id.btnCreateBack)
        familyNameInput = findViewById(R.id.familyNameInput)
        emergencyPhoneInput = findViewById(R.id.emergencyPhoneInput)
        createFamilyButton = findViewById(R.id.createFamilyButton)

        backButton.setOnClickListener { finish() }

        createFamilyButton.setOnClickListener {
            val familyName = familyNameInput.text?.toString().orEmpty().trim()
            val emergencyPhone = emergencyPhoneInput.text?.toString().orEmpty().trim()

            if (!validateInputs(familyName, emergencyPhone)) {
                return@setOnClickListener
            }

            val creatorName = sessionManager.getFullName().orEmpty()
            setLoading(true)

            lifecycleScope.launch {
                familyRepository.createFamily(
                    familyName = familyName,
                    emergencyPhone = emergencyPhone,
                    creatorName = creatorName
                ).onSuccess { family ->
                    sessionManager.saveFamilyInfo(family.id, family.name)
                    sessionManager.saveInviteCode(family.inviteCode)
                    sessionManager.saveRole(User.ROLE_ADMIN)

                    val resolvedCreatorName = creatorName.ifBlank { "Quản trị viên" }
                    setLoading(false)
                    startActivity(Intent(this@CreateFamilyActivity, FamilyCreatedActivity::class.java).apply {
                        putExtra(FamilyCreatedActivity.EXTRA_FAMILY_CODE, family.inviteCode)
                        putExtra(FamilyCreatedActivity.EXTRA_FAMILY_NAME, family.name)
                        putExtra(FamilyCreatedActivity.EXTRA_CREATOR_NAME, resolvedCreatorName)
                    })
                    finish()
                }.onFailure { error ->
                    setLoading(false)
                    Toast.makeText(
                        this@CreateFamilyActivity,
                        error.localizedMessage ?: "Không thể tạo nhóm gia đình. Vui lòng thử lại.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun validateInputs(familyName: String, emergencyPhone: String): Boolean {
        if (familyName.isBlank()) {
            familyNameInput.error = "Vui lòng nhập tên gia đình"
            familyNameInput.requestFocus()
            return false
        }
        familyNameInput.error = null

        val digitsOnly = emergencyPhone.filter { it.isDigit() }
        if (emergencyPhone.isBlank()) {
            emergencyPhoneInput.error = "Vui lòng nhập số điện thoại khẩn cấp"
            emergencyPhoneInput.requestFocus()
            return false
        }
        if (digitsOnly.length !in 9..15) {
            emergencyPhoneInput.error = "Số điện thoại khẩn cấp không hợp lệ"
            emergencyPhoneInput.requestFocus()
            return false
        }
        emergencyPhoneInput.error = null
        return true
    }

    private fun setLoading(isLoading: Boolean) {
        createFamilyButton.isEnabled = !isLoading
        familyNameInput.isEnabled = !isLoading
        emergencyPhoneInput.isEnabled = !isLoading
        backButton.isEnabled = !isLoading
        createFamilyButton.text = if (isLoading) {
            "Đang tạo nhóm gia đình..."
        } else {
            "Tạo nhóm Gia đình  ➜"
        }
    }
}
