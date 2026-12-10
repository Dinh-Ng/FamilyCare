package com.familycare

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Patterns
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.lifecycleScope
import com.familycare.auth.LoginActivity
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.User
import com.familycare.data.repository.AuthRepository
import com.familycare.data.repository.FamilyRepository
import com.familycare.notification.MedicationAlarmScheduler
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.imageview.ShapeableImageView
import kotlinx.coroutines.launch

class AccountActivity : AppCompatActivity() {

    private lateinit var sessionManager: SessionManager
    private val authRepository by lazy { AuthRepository() }
    private val familyRepository by lazy { FamilyRepository() }

    private lateinit var ivAvatar: ShapeableImageView
    private lateinit var btnEditProfile: View
    private lateinit var tvFullName: TextView
    private lateinit var tvEmail: TextView
    private lateinit var tvRoleBadge: TextView
    private lateinit var tvFamilyName: TextView
    private lateinit var layoutInviteCodeSection: View
    private lateinit var tvInviteCode: TextView
    private lateinit var btnCopyInviteCode: MaterialButton
    private lateinit var rowResetPassword: View
    private lateinit var rowReminderPermissions: View
    private lateinit var tvPermissionSubtitle: TextView
    private lateinit var tvPermissionStatusBadge: TextView
    private lateinit var btnLogout: MaterialButton

    private var currentEmail: String = ""
    private var currentInviteCode: String = ""
    private var currentMemberRelation: String = ""
    private var isSendingResetEmail: Boolean = false

    private val editProfileLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val updatedRelation = result.data?.getStringExtra(EditProfileActivity.EXTRA_UPDATED_RELATION)
            if (!updatedRelation.isNullOrBlank()) {
                currentMemberRelation = updatedRelation
            }
            renderSessionInfo()
            syncAccountAndFamily()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        setContentView(R.layout.activity_account)

        sessionManager = SessionManager(this)

        val rootLayout = findViewById<View>(R.id.accountRootLayout)
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        bindViews()
        setupActions()
        renderSessionInfo()
        syncAccountAndFamily()
        refreshPermissionStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        if (MedicationAlarmScheduler.canScheduleExactAlarms(this)) {
            MedicationAlarmScheduler.rescheduleFromCache(this)
        }
    }

    private fun bindViews() {
        ivAvatar = findViewById(R.id.ivAccountAvatar)
        btnEditProfile = findViewById(R.id.btnEditAccountProfile)
        tvFullName = findViewById(R.id.tvAccountFullName)
        tvEmail = findViewById(R.id.tvAccountEmail)
        tvRoleBadge = findViewById(R.id.tvAccountRoleBadge)
        tvFamilyName = findViewById(R.id.tvAccountFamilyName)
        layoutInviteCodeSection = findViewById(R.id.layoutInviteCodeSection)
        tvInviteCode = findViewById(R.id.tvAccountInviteCode)
        btnCopyInviteCode = findViewById(R.id.btnCopyInviteCode)
        rowResetPassword = findViewById(R.id.rowResetPassword)
        rowReminderPermissions = findViewById(R.id.rowReminderPermissions)
        tvPermissionSubtitle = findViewById(R.id.tvPermissionSubtitle)
        tvPermissionStatusBadge = findViewById(R.id.tvPermissionStatusBadge)
        btnLogout = findViewById(R.id.btnAccountLogout)
    }

    private fun setupActions() {
        findViewById<ImageButton>(R.id.btnAccountBack).setOnClickListener {
            finish()
        }

        btnEditProfile.setOnClickListener {
            editProfileLauncher.launch(Intent(this, EditProfileActivity::class.java))
        }

        btnCopyInviteCode.setOnClickListener {
            if (currentInviteCode.isBlank()) return@setOnClickListener
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Family Invite Code", currentInviteCode))
            Toast.makeText(this, "Đã sao chép mã mời: $currentInviteCode", Toast.LENGTH_SHORT).show()
        }

        rowResetPassword.setOnClickListener {
            confirmAndSendPasswordReset()
        }

        rowReminderPermissions.setOnClickListener {
            handlePermissionRowClick()
        }

        btnLogout.setOnClickListener {
            showLogoutConfirmation()
        }
    }

    private fun renderSessionInfo() {
        val fullName = sessionManager.getFullName()?.takeIf { it.isNotBlank() } ?: "Người dùng"
        currentEmail = sessionManager.getEmail()?.trim().orEmpty()
            .ifEmpty { authRepository.currentUser?.email.orEmpty() }

        tvFullName.text = fullName
        tvEmail.text = currentEmail.ifEmpty { "Chưa cập nhật email" }

        val isAdmin = SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN
        val relationLabel = currentMemberRelation.takeIf { it.isNotBlank() }
            ?: if (isAdmin) "Bố/Mẹ" else "Ông/Bà"
        tvRoleBadge.text = if (isAdmin) {
            "Quản trị viên • $relationLabel"
        } else {
            "Thành viên • $relationLabel"
        }

        renderAvatar(fullName, isAdmin)

        val familyName = sessionManager.getFamilyName()?.takeIf { it.isNotBlank() }
        tvFamilyName.text = familyName ?: "Đang cập nhật..."
        if (!isAdmin) {
            layoutInviteCodeSection.visibility = View.GONE
        }
    }

    private fun renderAvatar(fullName: String, isAdmin: Boolean) {
        val avatarKey = sessionManager.getAvatarKey()
        val resolvedByKey = MedicationUiHelper.resolveAvatarByKey(avatarKey)
        val resolvedDrawable = resolvedByKey ?: if (currentMemberRelation.isNotBlank()) {
            MedicationUiHelper.resolveMemberAvatar(
                FamilyMember(
                    uid = sessionManager.getUid().orEmpty(),
                    displayName = fullName,
                    relation = currentMemberRelation,
                    role = if (isAdmin) User.ROLE_ADMIN else User.ROLE_MEMBER
                )
            )
        } else {
            null
        }

        val lp = ivAvatar.layoutParams
        if (resolvedDrawable != null) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            ivAvatar.layoutParams = lp
            ivAvatar.imageTintList = null
            ivAvatar.scaleType = ImageView.ScaleType.CENTER_CROP
            ivAvatar.setImageResource(resolvedDrawable)
        } else {
            val iconSize = (32 * resources.displayMetrics.density).toInt()
            lp.width = iconSize
            lp.height = iconSize
            ivAvatar.layoutParams = lp
            ivAvatar.imageTintList = ContextCompat.getColorStateList(this, R.color.primary)
            ivAvatar.scaleType = ImageView.ScaleType.CENTER_INSIDE
            ivAvatar.setImageResource(R.drawable.ic_person)
        }
    }

    private fun syncAccountAndFamily() {
        val uid = sessionManager.getUid()?.takeIf { it.isNotBlank() }
            ?: authRepository.currentUid.orEmpty()

        lifecycleScope.launch {
            if (uid.isNotBlank()) {
                authRepository.fetchUser(uid).onSuccess { user ->
                    if (user != null) {
                        sessionManager.saveUserSession(user)
                        renderSessionInfo()
                    }
                }
            }

            val familyId = sessionManager.getFamilyId().orEmpty()
            if (familyId.isBlank()) {
                tvFamilyName.text = "Chưa tham gia gia đình"
                layoutInviteCodeSection.visibility = View.GONE
                return@launch
            }

            if (uid.isNotBlank()) {
                familyRepository.fetchFamilyMember(familyId, uid).onSuccess { member ->
                    if (member != null && member.relation.isNotBlank()) {
                        currentMemberRelation = member.relation
                        renderSessionInfo()
                    }
                }
            }

            familyRepository.fetchFamily(familyId).onSuccess { family ->
                if (family != null) {
                    val resolvedName = family.name.takeIf { it.isNotBlank() } ?: "Gia đình của bạn"
                    sessionManager.saveFamilyInfo(familyId, resolvedName)
                    tvFamilyName.text = resolvedName

                    val isAdmin = SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN
                    val inviteCode = family.inviteCode.trim()
                    if (isAdmin && inviteCode.isNotEmpty()) {
                        currentInviteCode = inviteCode
                        tvInviteCode.text = inviteCode
                        layoutInviteCodeSection.visibility = View.VISIBLE
                    } else {
                        layoutInviteCodeSection.visibility = View.GONE
                    }
                } else if (sessionManager.getFamilyName().isNullOrBlank()) {
                    tvFamilyName.text = "Gia đình của bạn"
                }
            }.onFailure {
                if (sessionManager.getFamilyName().isNullOrBlank()) {
                    tvFamilyName.text = "Gia đình của bạn"
                }
            }
        }
    }

    private fun confirmAndSendPasswordReset() {
        if (isSendingResetEmail) return

        val email = currentEmail.trim()
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(
                this,
                "Không tìm thấy địa chỉ email hợp lệ để đặt lại mật khẩu.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Đặt lại mật khẩu")
            .setMessage("Hệ thống sẽ gửi email hướng dẫn đặt lại mật khẩu đến:\n$email")
            .setPositiveButton("Gửi email") { _, _ ->
                sendPasswordReset(email)
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun sendPasswordReset(email: String) {
        if (isSendingResetEmail) return
        isSendingResetEmail = true
        rowResetPassword.isEnabled = false
        rowResetPassword.alpha = 0.6f

        lifecycleScope.launch {
            authRepository.sendPasswordResetEmail(email)
                .onSuccess {
                    Toast.makeText(
                        this@AccountActivity,
                        "Đã gửi email đặt lại mật khẩu tới $email.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                .onFailure { error ->
                    Toast.makeText(
                        this@AccountActivity,
                        error.localizedMessage ?: "Không thể gửi email đặt lại mật khẩu.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            isSendingResetEmail = false
            rowResetPassword.isEnabled = true
            rowResetPassword.alpha = 1f
        }
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun refreshPermissionStatus() {
        val notificationGranted = hasNotificationPermission()
        val exactAlarmGranted = MedicationAlarmScheduler.canScheduleExactAlarms(this)
        val allGranted = notificationGranted && exactAlarmGranted

        if (allGranted) {
            tvPermissionStatusBadge.text = "Đã cấp"
            tvPermissionStatusBadge.setBackgroundResource(R.drawable.bg_badge_mint_pill)
            tvPermissionStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.primary))
            tvPermissionSubtitle.text = "Thông báo & báo thức chính xác đã sẵn sàng"
        } else {
            tvPermissionStatusBadge.text = "Chưa tối ưu"
            tvPermissionStatusBadge.setBackgroundResource(R.drawable.bg_member_badge_coral)
            tvPermissionStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.tertiary))
            tvPermissionSubtitle.text = when {
                !notificationGranted && !exactAlarmGranted ->
                    "Chạm để cấp quyền thông báo & báo thức chính xác"
                !notificationGranted ->
                    "Chạm để bật quyền thông báo nhắc uống thuốc"
                else ->
                    "Chạm để bật quyền báo thức chính xác"
            }
        }
    }

    private fun handlePermissionRowClick() {
        val notificationGranted = hasNotificationPermission()
        val exactAlarmGranted = MedicationAlarmScheduler.canScheduleExactAlarms(this)
        if (notificationGranted && exactAlarmGranted) {
            Toast.makeText(
                this,
                "Ứng dụng đã có đủ quyền nhắc nhở & báo thức.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val targetIntent = if (notificationGranted &&
            !exactAlarmGranted &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
        }

        try {
            startActivity(targetIntent)
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(fallback)
        }
    }

    private fun showLogoutConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("Đăng xuất")
            .setMessage("Bạn có chắc chắn muốn đăng xuất khỏi tài khoản này?")
            .setPositiveButton("Đăng xuất") { _, _ ->
                performLogout()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun performLogout() {
        authRepository.signOut()
        sessionManager.clearSession()
        lifecycleScope.launch {
            try {
                CredentialManager.create(this@AccountActivity)
                    .clearCredentialState(ClearCredentialStateRequest())
            } catch (_: Exception) {
                // Ignore credential state clear errors on unsupported devices.
            }
            val intent = Intent(this@AccountActivity, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }
    }
}
