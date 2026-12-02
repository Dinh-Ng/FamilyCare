package com.familycare.auth

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.familycare.R

class RoleSelectionActivity : AppCompatActivity() {
    private enum class Role { PARENT, MEMBER }

    private var selectedRole = Role.PARENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_role_selection)
        findViewById<TextView>(R.id.btnRoleBack).setOnClickListener { finish() }

        val parentCard = findViewById<LinearLayout>(R.id.parentRoleCard)
        val memberCard = findViewById<LinearLayout>(R.id.memberRoleCard)
        val parentCheck = findViewById<TextView>(R.id.parentRoleCheck)
        val memberCheck = findViewById<TextView>(R.id.memberRoleCheck)
        val continueButton = findViewById<Button>(R.id.continueRoleButton)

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
            val roleValue = if (selectedRole == Role.PARENT) {
                com.familycare.HomeActivity.ROLE_PARENT
            } else {
                com.familycare.HomeActivity.ROLE_MEMBER
            }
            getSharedPreferences(com.familycare.HomeActivity.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(com.familycare.HomeActivity.KEY_USER_ROLE, roleValue)
                .apply()

            val destination = if (selectedRole == Role.PARENT) {
                CreateFamilyActivity::class.java
            } else {
                JoinFamilyActivity::class.java
            }
            startActivity(Intent(this, destination))
        }

        renderSelection()
    }
}