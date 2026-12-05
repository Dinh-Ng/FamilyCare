package com.familycare.auth

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.util.SessionManager

class MemberWelcomeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_member_welcome)

        val sessionManager = SessionManager(this)
        val familyName = intent.getStringExtra(EXTRA_FAMILY_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: sessionManager.getFamilyName().orEmpty().ifBlank { "Gia đình của bạn" }

        findViewById<TextView>(R.id.memberWelcomeFamilyName).text = familyName
        findViewById<TextView>(R.id.memberWelcomeSubtitle).text =
            "Hồ sơ của bạn đã được liên kết an toàn"

        findViewById<TextView>(R.id.btnMemberWelcomeHome).setOnClickListener {
            startActivity(Intent(this, HomeActivity::class.java).apply {
                putExtra(HomeActivity.EXTRA_USER_ROLE, HomeActivity.ROLE_MEMBER)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            })
            finish()
        }
    }

    companion object {
        const val EXTRA_FAMILY_NAME = "family_name"
    }
}
