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

class FamilyCreatedActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_family_created)
        val code = "FAM882"
        findViewById<TextView>(R.id.familyCodeText).text = code
        val familyName = intent.getStringExtra(EXTRA_FAMILY_NAME) ?: "Tổ ấm Bắc Hùng"
        findViewById<TextView>(R.id.familySummary).text = "⌂  $familyName\n\n♧  Bố Nam"
        findViewById<Button>(R.id.copyCodeButton).setOnClickListener {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Family code", code))
            Toast.makeText(this, "Đã sao chép mã gia đình", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.goHomeButton).setOnClickListener {
            startActivity(Intent(this, HomeActivity::class.java).apply {
                putExtra(HomeActivity.EXTRA_USER_ROLE, HomeActivity.ROLE_PARENT)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
            finish()
        }
    }

    companion object {
        const val EXTRA_FAMILY_NAME = "family_name"
    }
}