package com.familycare.auth

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.repository.FamilyRepository
import com.familycare.notification.MedicationAlarmScheduler
import com.familycare.util.SessionManager
import kotlinx.coroutines.launch

class MemberWelcomeActivity : AppCompatActivity() {

    private val familyRepository by lazy { FamilyRepository() }
    private var isLeavingFamily: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_member_welcome)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val rootView = findViewById<View>(R.id.memberWelcomeRoot)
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

        val sessionManager = SessionManager(this)
        val familyName = intent.getStringExtra(EXTRA_FAMILY_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: sessionManager.getFamilyName().orEmpty().ifBlank { "Gia đình của bạn" }

        findViewById<TextView>(R.id.memberWelcomeFamilyName).text = familyName
        findViewById<TextView>(R.id.memberWelcomeSubtitle).text =
            "Hồ sơ của bạn đã được liên kết an toàn"

        val btnHome = findViewById<TextView>(R.id.btnMemberWelcomeHome)
        btnHome.setOnClickListener {
            startActivity(Intent(this, HomeActivity::class.java).apply {
                putExtra(HomeActivity.EXTRA_USER_ROLE, HomeActivity.ROLE_MEMBER)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            })
            finish()
        }

        val parentLayout = btnHome.parent as? ViewGroup
        if (parentLayout != null) {
            val density = resources.displayMetrics.density
            val tvLeaveWrongCode = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (14 * density).toInt()
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                text = "Nhập nhầm mã? Rời gia đình này"
                setTextAppearance(R.style.TextAppearance_FamilyCare_BodySmall)
                setTextColor(Color.parseColor("#D32F2F"))
                setPadding(
                    (12 * density).toInt(),
                    (8 * density).toInt(),
                    (12 * density).toInt(),
                    (8 * density).toInt()
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    confirmLeaveWrongFamily(sessionManager, this)
                }
            }
            parentLayout.addView(tvLeaveWrongCode)
        }
    }

    private fun confirmLeaveWrongFamily(sessionManager: SessionManager, triggerView: TextView) {
        if (isLeavingFamily) return
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            sessionManager.clearFamilyInfo()
            startActivity(Intent(this, RoleSelectionActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Rời khỏi gia đình")
            .setMessage("Bạn muốn ngắt kết nối khỏi gia đình này để quay lại nhập mã mời khác?")
            .setPositiveButton("Rời gia đình") { _, _ ->
                if (isLeavingFamily) return@setPositiveButton
                isLeavingFamily = true
                triggerView.isEnabled = false
                triggerView.alpha = 0.5f

                lifecycleScope.launch {
                    familyRepository.leaveFamily(familyId)
                        .onSuccess {
                            MedicationAlarmScheduler.cancelAllAlarms(this@MemberWelcomeActivity)
                            sessionManager.clearFamilyInfo()
                            Toast.makeText(
                                this@MemberWelcomeActivity,
                                "Đã rời khỏi gia đình. Vui lòng chọn lại vai trò hoặc nhập mã mời.",
                                Toast.LENGTH_SHORT
                            ).show()
                            startActivity(
                                Intent(this@MemberWelcomeActivity, RoleSelectionActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                }
                            )
                            finish()
                        }
                        .onFailure { error ->
                            isLeavingFamily = false
                            triggerView.isEnabled = true
                            triggerView.alpha = 1f
                            Toast.makeText(
                                this@MemberWelcomeActivity,
                                error.localizedMessage ?: "Không thể rời khỏi gia đình. Vui lòng thử lại.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    companion object {
        const val EXTRA_FAMILY_NAME = "family_name"
    }
}
