package com.familycare

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.familycare.data.model.User
import com.familycare.data.repository.AuthRepository
import com.familycare.data.repository.FamilyRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.card.MaterialCardView
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily
import kotlinx.coroutines.launch

class EditProfileActivity : AppCompatActivity() {

    private data class AvatarOption(
        val key: String,
        val label: String,
        val drawableRes: Int
    )

    private lateinit var sessionManager: SessionManager
    private val authRepository by lazy { AuthRepository() }
    private val familyRepository by lazy { FamilyRepository() }

    private lateinit var avatarOptionsContainer: LinearLayout
    private lateinit var etFullName: EditText
    private lateinit var layoutRelationSection: View
    private lateinit var etRelation: EditText
    private lateinit var etEmail: EditText
    private lateinit var btnCancel: View
    private lateinit var btnSave: View
    private lateinit var pbSave: ProgressBar
    private lateinit var tvSaveText: TextView

    private val avatarOptions = listOf(
        AvatarOption(MedicationUiHelper.AVATAR_KEY_BO, "Bố", R.drawable.bonam),
        AvatarOption(MedicationUiHelper.AVATAR_KEY_ME, "Mẹ / Bà", R.drawable.melan),
        AvatarOption(MedicationUiHelper.AVATAR_KEY_ONG, "Ông", R.drawable.onghung),
        AvatarOption(MedicationUiHelper.AVATAR_KEY_BE, "Bé / Con", R.drawable.bebo),
        AvatarOption(MedicationUiHelper.AVATAR_KEY_DEFAULT, "Mặc định", R.drawable.avataemail)
    )

    private val avatarCardViews = mutableMapOf<String, MaterialCardView>()
    private var selectedAvatarKey: String = MedicationUiHelper.AVATAR_KEY_DEFAULT
    private var currentFamilyId: String = ""
    private var isSaving: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        setContentView(R.layout.activity_edit_profile)

        sessionManager = SessionManager(this)

        val rootLayout = findViewById<View>(R.id.editProfileRootLayout)
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        bindViews()
        setupAvatarPicker()
        setupRelationChips()
        setupActions()
        loadInitialProfile()
    }

    private fun bindViews() {
        avatarOptionsContainer = findViewById(R.id.avatarOptionsContainer)
        etFullName = findViewById(R.id.etEditFullName)
        layoutRelationSection = findViewById(R.id.layoutRelationSection)
        etRelation = findViewById(R.id.etEditRelation)
        etEmail = findViewById(R.id.etEditEmail)
        btnCancel = findViewById(R.id.btnEditProfileCancel)
        btnSave = findViewById(R.id.btnEditProfileSave)
        pbSave = findViewById(R.id.pbEditProfileSave)
        tvSaveText = findViewById(R.id.tvEditProfileSaveText)
    }

    private fun setupAvatarPicker() {
        avatarOptionsContainer.removeAllViews()
        avatarCardViews.clear()

        val density = resources.displayMetrics.density
        val itemMarginEnd = (10 * density).toInt()
        val itemPad = (10 * density).toInt()
        val avatarSize = (56 * density).toInt()
        val cardRadius = 16 * density

        avatarOptions.forEachIndexed { index, option ->
            val card = MaterialCardView(this).apply {
                radius = cardRadius
                cardElevation = 0f
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index < avatarOptions.lastIndex) {
                        marginEnd = itemMarginEnd
                    }
                }
                setOnClickListener {
                    selectAvatar(option.key)
                }
            }

            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(itemPad, itemPad, itemPad, itemPad)
            }

            val imageView = ShapeableImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                setImageResource(option.drawableRes)
                contentDescription = option.label
                shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                    .setAllCorners(CornerFamily.ROUNDED, avatarSize / 2f)
                    .build()
            }

            val labelView = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (6 * density).toInt()
                }
                text = option.label
                setTextAppearance(R.style.TextAppearance_FamilyCare_LabelMedium)
                setTextColor(ContextCompat.getColor(this@EditProfileActivity, R.color.on_surface))
            }

            content.addView(imageView)
            content.addView(labelView)
            card.addView(content)
            avatarOptionsContainer.addView(card)
            avatarCardViews[option.key] = card
        }

        updateAvatarSelectionUI()
    }

    private fun selectAvatar(avatarKey: String) {
        selectedAvatarKey = avatarKey
        updateAvatarSelectionUI()
    }

    private fun updateAvatarSelectionUI() {
        val primaryColor = ContextCompat.getColor(this, R.color.primary)
        val unselectedBorder = ContextCompat.getColor(this, R.color.outline_variant)
        val selectedBg = ContextCompat.getColor(this, R.color.health_mint_pill_bg)
        val unselectedBg = ContextCompat.getColor(this, R.color.surface_container_lowest)
        val strokeSelected = (2 * resources.displayMetrics.density).toInt()
        val strokeUnselected = (1 * resources.displayMetrics.density).toInt()

        avatarCardViews.forEach { (key, card) ->
            val isSelected = key == selectedAvatarKey
            card.strokeColor = if (isSelected) primaryColor else unselectedBorder
            card.strokeWidth = if (isSelected) strokeSelected else strokeUnselected
            card.setCardBackgroundColor(if (isSelected) selectedBg else unselectedBg)
        }
    }

    private fun setupRelationChips() {
        val chipPairs = listOf(
            R.id.chipRelationBo to "Bố",
            R.id.chipRelationMe to "Mẹ",
            R.id.chipRelationOng to "Ông",
            R.id.chipRelationBa to "Bà",
            R.id.chipRelationCon to "Con"
        )
        chipPairs.forEach { (viewId, value) ->
            findViewById<TextView>(viewId).setOnClickListener {
                etRelation.setText(value)
                etRelation.setSelection(value.length)
            }
        }
    }

    private fun setupActions() {
        findViewById<ImageButton>(R.id.btnEditProfileBack).setOnClickListener {
            if (!isSaving) finish()
        }
        btnCancel.setOnClickListener {
            if (!isSaving) finish()
        }
        btnSave.setOnClickListener {
            saveProfileChanges()
        }
    }

    private fun loadInitialProfile() {
        val cachedName = sessionManager.getFullName().orEmpty()
        val cachedEmail = sessionManager.getEmail().orEmpty()
            .ifEmpty { authRepository.currentUser?.email.orEmpty() }
        val cachedAvatar = sessionManager.getAvatarKey().orEmpty()
        currentFamilyId = sessionManager.getFamilyId().orEmpty()

        etFullName.setText(cachedName)
        etFullName.setSelection(cachedName.length)
        etEmail.setText(cachedEmail.ifEmpty { "Chưa cập nhật email" })
        layoutRelationSection.visibility = if (currentFamilyId.isNotBlank()) View.VISIBLE else View.GONE

        selectedAvatarKey = resolveInitialAvatarKey(
            avatarKey = cachedAvatar,
            role = SessionManager.toFirestoreRole(sessionManager.getRole())
        )
        updateAvatarSelectionUI()

        val uid = sessionManager.getUid()?.takeIf { it.isNotBlank() }
            ?: authRepository.currentUid.orEmpty()
        if (uid.isBlank()) return

        lifecycleScope.launch {
            authRepository.fetchUser(uid).onSuccess { user ->
                if (user != null) {
                    if (etFullName.text.isNullOrBlank() && user.fullName.isNotBlank()) {
                        etFullName.setText(user.fullName)
                        etFullName.setSelection(user.fullName.length)
                    }
                    if (user.email.isNotBlank()) {
                        etEmail.setText(user.email)
                    }
                    currentFamilyId = user.familyId.orEmpty()
                    layoutRelationSection.visibility =
                        if (currentFamilyId.isNotBlank()) View.VISIBLE else View.GONE

                    if (user.avatarKey.isNotBlank()) {
                        selectedAvatarKey = resolveInitialAvatarKey(user.avatarKey, user.role)
                        if (sessionManager.getAvatarKey().isNullOrBlank()) {
                            sessionManager.saveAvatarKey(selectedAvatarKey)
                        }
                        updateAvatarSelectionUI()
                    }
                }
            }

            if (currentFamilyId.isNotBlank()) {
                familyRepository.fetchFamilyMember(currentFamilyId, uid).onSuccess { member ->
                    if (member != null) {
                        if (member.relation.isNotBlank() && etRelation.text.isNullOrBlank()) {
                            etRelation.setText(member.relation)
                            etRelation.setSelection(member.relation.length)
                        }
                        if (sessionManager.getAvatarKey().isNullOrBlank()) {
                            selectedAvatarKey = if (member.avatarKey.isNotBlank()) {
                                resolveInitialAvatarKey(member.avatarKey, member.role)
                            } else {
                                resolveAvatarKeyFromMember(
                                    relation = member.relation,
                                    role = member.role
                                )
                            }
                            updateAvatarSelectionUI()
                        }
                    }
                }
            }
        }
    }

    private fun resolveInitialAvatarKey(avatarKey: String, role: String): String {
        val valid = avatarOptions.any { it.key == avatarKey.trim() }
        if (valid) return avatarKey.trim()
        return if (role == User.ROLE_ADMIN) {
            MedicationUiHelper.AVATAR_KEY_BO
        } else {
            MedicationUiHelper.AVATAR_KEY_DEFAULT
        }
    }

    private fun resolveAvatarKeyFromMember(relation: String, role: String): String {
        val lower = relation.lowercase()
        return when {
            lower.contains("ông") -> MedicationUiHelper.AVATAR_KEY_ONG
            lower.contains("bà") || lower.contains("mẹ") -> MedicationUiHelper.AVATAR_KEY_ME
            lower.contains("bé") || lower.contains("con") -> MedicationUiHelper.AVATAR_KEY_BE
            lower.contains("bố") || role == User.ROLE_ADMIN -> MedicationUiHelper.AVATAR_KEY_BO
            else -> MedicationUiHelper.AVATAR_KEY_DEFAULT
        }
    }

    private fun saveProfileChanges() {
        if (isSaving) return

        val fullName = etFullName.text?.toString()?.trim().orEmpty()
        if (fullName.isEmpty()) {
            etFullName.error = "Vui lòng nhập họ và tên"
            etFullName.requestFocus()
            Toast.makeText(this, "Họ và tên không được để trống.", Toast.LENGTH_SHORT).show()
            return
        }

        val relation = if (currentFamilyId.isNotBlank()) {
            etRelation.text?.toString()?.trim()
        } else {
            null
        }

        setLoadingState(true)
        lifecycleScope.launch {
            authRepository.updateOwnProfile(
                fullName = fullName,
                avatarKey = selectedAvatarKey,
                relation = relation
            ).onSuccess { updatedUser ->
                sessionManager.saveUserSession(updatedUser)
                sessionManager.saveProfileInfo(updatedUser.fullName, updatedUser.avatarKey)
                Toast.makeText(
                    this@EditProfileActivity,
                    "Đã cập nhật thông tin cá nhân.",
                    Toast.LENGTH_SHORT
                ).show()
                setResult(
                    RESULT_OK,
                    Intent().apply {
                        putExtra(EXTRA_UPDATED_NAME, updatedUser.fullName)
                        putExtra(EXTRA_UPDATED_AVATAR_KEY, updatedUser.avatarKey)
                        putExtra(EXTRA_UPDATED_RELATION, relation.orEmpty())
                    }
                )
                finish()
            }.onFailure { error ->
                setLoadingState(false)
                Toast.makeText(
                    this@EditProfileActivity,
                    error.localizedMessage ?: "Không thể lưu thay đổi. Vui lòng thử lại.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun setLoadingState(loading: Boolean) {
        isSaving = loading
        btnSave.isEnabled = !loading
        btnCancel.isEnabled = !loading
        btnSave.alpha = if (loading) 0.7f else 1f
        pbSave.visibility = if (loading) View.VISIBLE else View.GONE
        tvSaveText.text = if (loading) "Đang lưu..." else "Lưu thay đổi"
    }

    companion object {
        const val EXTRA_UPDATED_NAME = "extra_updated_name"
        const val EXTRA_UPDATED_AVATAR_KEY = "extra_updated_avatar_key"
        const val EXTRA_UPDATED_RELATION = "extra_updated_relation"
    }
}
