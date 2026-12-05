package com.familycare.auth

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.util.SessionManager

class FamilyCreatedActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_family_created)

        val sessionManager = SessionManager(this)

        val code = intent.getStringExtra(EXTRA_FAMILY_CODE).orEmpty()
        val familyName = intent.getStringExtra(EXTRA_FAMILY_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: sessionManager.getFamilyName().orEmpty().ifBlank { "Gia đình của bạn" }
        val creatorName = intent.getStringExtra(EXTRA_CREATOR_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: sessionManager.getFullName().orEmpty().ifBlank { "Quản trị viên" }

        findViewById<TextView>(R.id.familyCodeText).text = code.ifBlank { "------" }
        findViewById<TextView>(R.id.familySummary).text = "⌂  $familyName\n\n♧  $creatorName"

        val copyCodeButton = findViewById<Button>(R.id.copyCodeButton)
        copyCodeButton.isEnabled = code.isNotBlank()
        copyCodeButton.setOnClickListener {
            if (code.isBlank()) {
                Toast.makeText(this, "Không có mã gia đình để sao chép", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Family code", code))
            Toast.makeText(this, "Đã sao chép mã gia đình: $code", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.goHomeButton).setOnClickListener {
            startActivity(Intent(this, HomeActivity::class.java).apply {
                putExtra(HomeActivity.EXTRA_USER_ROLE, HomeActivity.ROLE_PARENT)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            })
            finish()
        }
    }

    companion object {
        const val EXTRA_FAMILY_CODE = "family_code"
        const val EXTRA_FAMILY_NAME = "family_name"
        const val EXTRA_CREATOR_NAME = "creator_name"
    }
}
