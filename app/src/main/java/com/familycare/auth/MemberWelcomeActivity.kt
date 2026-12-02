package com.familycare.auth

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.familycare.HomeActivity
import com.familycare.R

class MemberWelcomeActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_member_welcome)

        findViewById<TextView>(R.id.btnMemberWelcomeHome).setOnClickListener {
            startActivity(Intent(this, HomeActivity::class.java).apply {
                putExtra(HomeActivity.EXTRA_USER_ROLE, HomeActivity.ROLE_MEMBER)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            finish()
        }
    }
}
