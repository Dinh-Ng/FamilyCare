package com.familycare

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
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
import com.familycare.auth.RoleSelectionActivity
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.User
import com.familycare.data.repository.AuthRepository
import com.familycare.data.repository.FamilyRepository
import com.familycare.notification.MedicationAlarmScheduler
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.imageview.ShapeableImageView
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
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
    private lateinit var layoutMemberManagementSection: View
    private lateinit var tvNoOtherMembers: TextView
    private lateinit var layoutFamilyMembersContainer: LinearLayout
    private lateinit var btnLeaveFamily: MaterialButton
    private lateinit var rowResetPassword: View
    private lateinit var rowReminderPermissions: View
    private lateinit var tvPermissionSubtitle: TextView
    private lateinit var tvPermissionStatusBadge: TextView
    private lateinit var btnLogout: MaterialButton

    private var currentEmail: String = ""
    private var currentInviteCode: String = ""
    private var currentMemberRelation: String = ""
    private var isSendingResetEmail: Boolean = false
    private var isLeavingFamily: Boolean = false
    private var isRemovingMember: Boolean = false
    private var hasResolvedFamilyName: Boolean = false
    private var memberObserveJob: Job? = null
    private var currentMembers: List<FamilyMember> = emptyList()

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

    override fun onDestroy() {
        memberObserveJob?.cancel()
        super.onDestroy()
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
        layoutMemberManagementSection = findViewById(R.id.layoutMemberManagementSection)
        tvNoOtherMembers = findViewById(R.id.tvNoOtherMembers)
        layoutFamilyMembersContainer = findViewById(R.id.layoutFamilyMembersContainer)
        btnLeaveFamily = findViewById(R.id.btnLeaveFamily)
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

        btnLeaveFamily.setOnClickListener {
            confirmAndLeaveFamily()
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

        val familyName = sessionManager.getFamilyName()
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != FAMILY_NAME_UPDATING }
        val hasFamily = !sessionManager.getFamilyId().isNullOrBlank()
        if (!hasFamily) {
            tvFamilyName.text = "Chưa tham gia gia đình"
        } else if (familyName != null) {
            tvFamilyName.text = familyName
        } else if (!hasResolvedFamilyName) {
            tvFamilyName.text = FAMILY_NAME_UPDATING
        }
        if (!hasFamily) {
            layoutInviteCodeSection.visibility = View.GONE
            layoutMemberManagementSection.visibility = View.GONE
            btnLeaveFamily.visibility = View.GONE
        } else if (isAdmin) {
            btnLeaveFamily.visibility = View.GONE
            layoutMemberManagementSection.visibility = View.VISIBLE
        } else {
            layoutInviteCodeSection.visibility = View.GONE
            layoutMemberManagementSection.visibility = View.GONE
            btnLeaveFamily.visibility = View.VISIBLE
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
                    if (isFinishing || isDestroyed) return@launch
                    if (user != null) {
                        sessionManager.saveUserSession(user)
                        renderSessionInfo()
                    }
                }
            }

            if (isFinishing || isDestroyed) return@launch

            val familyId = sessionManager.getFamilyId().orEmpty()
            if (familyId.isBlank()) {
                hasResolvedFamilyName = true
                tvFamilyName.text = "Chưa tham gia gia đình"
                layoutInviteCodeSection.visibility = View.GONE
                layoutMemberManagementSection.visibility = View.GONE
                btnLeaveFamily.visibility = View.GONE
                memberObserveJob?.cancel()
                return@launch
            }

            if (uid.isNotBlank()) {
                familyRepository.fetchFamilyMember(familyId, uid).onSuccess { member ->
                    if (isFinishing || isDestroyed) return@launch
                    if (member != null && member.relation.isNotBlank()) {
                        currentMemberRelation = member.relation
                        renderSessionInfo()
                    }
                }
            }

            if (isFinishing || isDestroyed) return@launch

            val isAdmin = SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN
            if (isAdmin) {
                startObservingFamilyMembers(familyId, uid)
                val cachedCode = sessionManager.getInviteCode()
                if (!cachedCode.isNullOrBlank()) {
                    currentInviteCode = cachedCode
                    tvInviteCode.text = cachedCode
                    layoutInviteCodeSection.visibility = View.VISIBLE
                }
            }

            val cachedFamilyName = sessionManager.getFamilyName()
                ?.trim()
                ?.takeIf { it.isNotBlank() && it != FAMILY_NAME_UPDATING }
            Log.d(
                TAG_FAMILY_NAME_DEBUG,
                "syncAccountAndFamily: familyId=$familyId, cachedFamilyName=$cachedFamilyName"
            )

            familyRepository.fetchFamily(familyId).onSuccess { family ->
                if (isFinishing || isDestroyed) return@launch
                hasResolvedFamilyName = true

                if (family != null) {
                    val firestoreName = family.name
                        .trim()
                        .takeIf { it.isNotBlank() && it != FAMILY_NAME_UPDATING }

                    if (firestoreName != null) {
                        sessionManager.saveFamilyInfo(familyId, firestoreName)
                        tvFamilyName.text = firestoreName
                        Log.d(
                            TAG_FAMILY_NAME_DEBUG,
                            "Resolved familyName: familyId=$familyId, source=firestore, value='$firestoreName'"
                        )
                    } else if (cachedFamilyName != null) {
                        tvFamilyName.text = cachedFamilyName
                        Log.d(
                            TAG_FAMILY_NAME_DEBUG,
                            "Resolved familyName: familyId=$familyId, source=cache (firestore empty), value='$cachedFamilyName'"
                        )
                    } else {
                        tvFamilyName.text = FAMILY_NAME_EMPTY
                        Log.d(
                            TAG_FAMILY_NAME_DEBUG,
                            "Resolved familyName: familyId=$familyId, source=fallback (firestore & cache empty), value='$FAMILY_NAME_EMPTY'"
                        )
                    }

                    val inviteCode = family.inviteCode.trim()
                    if (isAdmin && inviteCode.isNotEmpty()) {
                        sessionManager.saveInviteCode(inviteCode)
                        currentInviteCode = inviteCode
                        tvInviteCode.text = inviteCode
                        layoutInviteCodeSection.visibility = View.VISIBLE
                    } else if (!isAdmin) {
                        layoutInviteCodeSection.visibility = View.GONE
                    }
                } else if (cachedFamilyName != null) {
                    tvFamilyName.text = cachedFamilyName
                    Log.d(
                        TAG_FAMILY_NAME_DEBUG,
                        "Resolved familyName: familyId=$familyId, source=cache (doc missing), value='$cachedFamilyName'"
                    )
                } else {
                    tvFamilyName.text = FAMILY_NAME_EMPTY
                    Log.d(
                        TAG_FAMILY_NAME_DEBUG,
                        "Resolved familyName: familyId=$familyId, source=fallback (doc missing & cache empty), value='$FAMILY_NAME_EMPTY'"
                    )
                }
            }.onFailure { error ->
                if (isFinishing || isDestroyed) return@launch
                hasResolvedFamilyName = true
                Log.e(
                    TAG_FAMILY_NAME_DEBUG,
                    "fetchFamily failed in AccountActivity: familyId=$familyId, cachedFamilyName=$cachedFamilyName, error=${error.javaClass.simpleName}: ${error.message}",
                    error
                )
                if (cachedFamilyName != null) {
                    tvFamilyName.text = cachedFamilyName
                    Log.d(
                        TAG_FAMILY_NAME_DEBUG,
                        "Resolved familyName: familyId=$familyId, source=cache (after error), value='$cachedFamilyName'"
                    )
                } else {
                    tvFamilyName.text = FAMILY_NAME_ERROR
                    Log.d(
                        TAG_FAMILY_NAME_DEBUG,
                        "Resolved familyName: familyId=$familyId, source=fallback (after error), value='$FAMILY_NAME_ERROR'"
                    )
                }
            }
        }
    }

    private fun startObservingFamilyMembers(familyId: String, currentUid: String) {
        memberObserveJob?.cancel()
        memberObserveJob = lifecycleScope.launch {
            familyRepository.observeFamilyMembers(familyId)
                .catch { /* Keep existing UI state on transient Firestore errors */ }
                .collect { members ->
                    currentMembers = members
                    renderFamilyMembers(familyId, members, currentUid)
                }
        }
    }

    private fun renderFamilyMembers(
        familyId: String,
        members: List<FamilyMember>,
        currentUid: String
    ) {
        val otherMembers = members.filter { it.uid.isNotBlank() && it.uid != currentUid }
        layoutFamilyMembersContainer.removeAllViews()

        if (otherMembers.isEmpty()) {
            tvNoOtherMembers.visibility = View.VISIBLE
            return
        }

        tvNoOtherMembers.visibility = View.GONE
        val density = resources.displayMetrics.density
        val padVertical = (8 * density).toInt()
        val btnHeight = (34 * density).toInt()
        val btnPadH = (12 * density).toInt()

        otherMembers.forEachIndexed { index, member ->
            if (index > 0) {
                val divider = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (1 * density).toInt().coerceAtLeast(1)
                    )
                    setBackgroundColor(ContextCompat.getColor(this@AccountActivity, R.color.surface_container))
                }
                layoutFamilyMembersContainer.addView(divider)
            }

            val row = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, padVertical, 0, padVertical)
            }

            val infoLayout = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
                orientation = LinearLayout.VERTICAL
            }

            val displayName = member.displayName.ifBlank { "Thành viên" }
            val tvName = TextView(this).apply {
                text = displayName
                setTextAppearance(R.style.TextAppearance_FamilyCare_TitleSmall)
                setTextColor(ContextCompat.getColor(this@AccountActivity, R.color.on_surface))
            }

            val relationText = member.relation.ifBlank { "Thành viên" }
            val roleText = if (member.role.equals(User.ROLE_ADMIN, ignoreCase = true)) {
                "Quản trị viên"
            } else {
                "Thành viên"
            }
            val tvMeta = TextView(this).apply {
                text = "$relationText • $roleText"
                setTextAppearance(R.style.TextAppearance_FamilyCare_BodySmall)
                setTextColor(ContextCompat.getColor(this@AccountActivity, R.color.on_surface_variant))
            }

            infoLayout.addView(tvName)
            infoLayout.addView(tvMeta)

            val btnRemove = MaterialButton(
                this,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    btnHeight
                ).apply {
                    marginStart = (8 * density).toInt()
                }
                text = "Xóa"
                isAllCaps = false
                minHeight = 0
                minimumHeight = 0
                minWidth = 0
                minimumWidth = 0
                insetTop = 0
                insetBottom = 0
                setPadding(btnPadH, 0, btnPadH, 0)
                setTextColor(Color.parseColor("#D32F2F"))
                backgroundTintList = ContextCompat.getColorStateList(this@AccountActivity, R.color.alert_light_red_bg)
                strokeColor = android.content.res.ColorStateList.valueOf(Color.parseColor("#D32F2F"))
                strokeWidth = (1 * density).toInt().coerceAtLeast(1)
                cornerRadius = (20 * density).toInt()
                setOnClickListener {
                    confirmAndRemoveMember(familyId, member, currentUid)
                }
            }

            row.addView(infoLayout)
            row.addView(btnRemove)
            layoutFamilyMembersContainer.addView(row)
        }
    }

    private fun confirmAndRemoveMember(
        familyId: String,
        member: FamilyMember,
        currentUid: String
    ) {
        if (isRemovingMember) return
        val memberName = member.displayName.ifBlank { "thành viên này" }
        AlertDialog.Builder(this)
            .setTitle("Xóa thành viên")
            .setMessage("Bạn có chắc chắn muốn xóa $memberName khỏi gia đình? Các lịch nhắc thuốc của thành viên này cũng sẽ bị tắt.")
            .setPositiveButton("Xóa") { _, _ ->
                performRemoveMember(familyId, member, currentUid)
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun performRemoveMember(
        familyId: String,
        member: FamilyMember,
        currentUid: String
    ) {
        if (isRemovingMember) return
        isRemovingMember = true

        lifecycleScope.launch {
            familyRepository.removeMember(familyId, member.uid)
                .onSuccess {
                    currentMembers = currentMembers.filterNot { it.uid == member.uid }
                    renderFamilyMembers(familyId, currentMembers, currentUid)
                    val memberName = member.displayName.ifBlank { "thành viên" }
                    Toast.makeText(
                        this@AccountActivity,
                        "Đã xóa $memberName khỏi gia đình.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .onFailure { error ->
                    Toast.makeText(
                        this@AccountActivity,
                        error.localizedMessage ?: "Không thể xóa thành viên. Vui lòng thử lại.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            isRemovingMember = false
        }
    }

    private fun confirmAndLeaveFamily() {
        if (isLeavingFamily) return
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) return

        AlertDialog.Builder(this)
            .setTitle("Rời khỏi gia đình")
            .setMessage("Bạn sẽ ngắt kết nối với gia đình hiện tại và hủy toàn bộ lịch nhắc thuốc của gia đình trên thiết bị này để có thể nhập lại mã mời mới. Bạn có chắc chắn muốn tiếp tục?")
            .setPositiveButton("Rời gia đình") { _, _ ->
                performLeaveFamily(familyId)
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun performLeaveFamily(familyId: String) {
        if (isLeavingFamily) return
        isLeavingFamily = true
        btnLeaveFamily.isEnabled = false
        btnLeaveFamily.alpha = 0.6f

        lifecycleScope.launch {
            familyRepository.leaveFamily(familyId)
                .onSuccess {
                    MedicationAlarmScheduler.cancelAllAlarms(this@AccountActivity)
                    sessionManager.clearFamilyInfo()
                    Toast.makeText(
                        this@AccountActivity,
                        "Bạn đã rời khỏi gia đình.",
                        Toast.LENGTH_SHORT
                    ).show()
                    val intent = Intent(this@AccountActivity, RoleSelectionActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                }
                .onFailure { error ->
                    isLeavingFamily = false
                    btnLeaveFamily.isEnabled = true
                    btnLeaveFamily.alpha = 1f
                    Toast.makeText(
                        this@AccountActivity,
                        error.localizedMessage ?: "Không thể rời khỏi gia đình. Vui lòng thử lại.",
                        Toast.LENGTH_LONG
                    ).show()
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
        SessionManager.isLoggingOut = true
        memberObserveJob?.cancel()
        sessionManager.clearSession()
        authRepository.signOut()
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
            finishAffinity()
        }
    }

    companion object {
        private const val TAG_FAMILY_NAME_DEBUG = "FamilyNameDebug"
        private const val FAMILY_NAME_UPDATING = "Đang cập nhật..."
        private const val FAMILY_NAME_EMPTY = "Chưa đặt tên gia đình"
        private const val FAMILY_NAME_ERROR = "Không tải được tên gia đình"
    }
}
