package com.familycare.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.HealthMetric
import com.familycare.data.model.Meal
import com.familycare.data.model.MedicationLog
import com.familycare.data.model.User
import com.familycare.data.repository.AuthRepository
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.HealthMetricRepository
import com.familycare.data.repository.MealRepository
import com.familycare.data.repository.MedicationRepository
import com.familycare.util.MedicationDoseItem
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class HomeFragment : Fragment() {

    private val authRepository by lazy { AuthRepository() }
    private val medicationRepository by lazy { MedicationRepository() }
    private val familyRepository by lazy { FamilyRepository() }
    private val healthMetricRepository by lazy { HealthMetricRepository() }
    private val mealRepository by lazy { MealRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvScheduleCount: TextView
    private lateinit var scheduleContainer: LinearLayout
    private lateinit var tvScheduleEmpty: TextView

    private lateinit var tvGreetingTitle: TextView
    private lateinit var ivHomeProfile: ShapeableImageView
    private lateinit var tvGreetingSub: TextView
    private lateinit var tvHomeMemberCount: TextView
    private lateinit var homeMembersContainer: LinearLayout
    private lateinit var layoutHomeMemberAll: View
    private lateinit var ivHomeMemberAll: ShapeableImageView
    private lateinit var tvHomeMemberAll: TextView
    private lateinit var layoutHomeMemberAdd: View
    private lateinit var layoutFamilyCodeBadge: View
    private lateinit var tvFamilyCodeBadge: TextView
    private lateinit var tvHealthCardTitle: TextView
    private lateinit var tvWeightValue: TextView
    private lateinit var tvWeightStatus: TextView
    private lateinit var tvHeightValue: TextView
    private lateinit var tvHeightStatus: TextView
    private lateinit var tvBmiValue: TextView
    private lateinit var tvBmiStatus: TextView
    private lateinit var tvBloodPressureTitle: TextView
    private lateinit var tvBloodPressureValue: TextView
    private lateinit var tvBloodPressureStatus: TextView

    private lateinit var badgeMealType: TextView
    private lateinit var tvMealTitle: TextView
    private lateinit var tvMealCalories: TextView
    private lateinit var tvAllergyNote: TextView
    private lateinit var tvMealDesc: TextView
    private lateinit var tvNutritionGroup: TextView

    private var selectedMemberId: String? = null
    private var cachedInviteCode: String? = null
    private var currentFamilyId: String = ""
    private var latestMembers: List<FamilyMember> = emptyList()
    private var latestMetrics: List<HealthMetric> = emptyList()
    private var latestDoseItems: List<MedicationDoseItem> = emptyList()
    private var isSyncingAvatarFromRemote: Boolean = false
    private var medicationsJob: Job? = null
    private var observedTodayDate: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_home, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        tvScheduleCount = view.findViewById(R.id.tvHomeScheduleCount)
        scheduleContainer = view.findViewById(R.id.homeScheduleContainer)
        tvScheduleEmpty = view.findViewById(R.id.tvHomeScheduleEmpty)

        tvGreetingTitle = view.findViewById(R.id.tvGreetingTitle)
        ivHomeProfile = view.findViewById(R.id.ivHomeProfile)
        tvGreetingSub = view.findViewById(R.id.tvGreetingSub)
        tvHomeMemberCount = view.findViewById(R.id.tvHomeMemberCount)
        homeMembersContainer = view.findViewById(R.id.homeMembersContainer)
        layoutHomeMemberAll = view.findViewById(R.id.layoutHomeMemberAll)
        ivHomeMemberAll = view.findViewById(R.id.ivHomeMemberAll)
        tvHomeMemberAll = view.findViewById(R.id.tvHomeMemberAll)
        layoutHomeMemberAdd = view.findViewById(R.id.layoutHomeMemberAdd)
        layoutFamilyCodeBadge = view.findViewById(R.id.layoutFamilyCodeBadge)
        tvFamilyCodeBadge = view.findViewById(R.id.tvFamilyCodeBadge)
        tvHealthCardTitle = view.findViewById(R.id.tvHealthCardTitle)
        tvWeightValue = view.findViewById(R.id.tvWeightValue)
        tvWeightStatus = view.findViewById(R.id.tvWeightStatus)
        tvHeightValue = view.findViewById(R.id.tvHeightValue)
        tvHeightStatus = view.findViewById(R.id.tvHeightStatus)
        tvBmiValue = view.findViewById(R.id.tvBmiValue)
        tvBmiStatus = view.findViewById(R.id.tvBmiStatus)
        tvBloodPressureTitle = view.findViewById(R.id.tvBloodPressureTitle)
        tvBloodPressureValue = view.findViewById(R.id.tvBloodPressureValue)
        tvBloodPressureStatus = view.findViewById(R.id.tvBloodPressureStatus)

        badgeMealType = view.findViewById(R.id.badgeMealType)
        tvMealTitle = view.findViewById(R.id.tvMealTitle)
        tvMealCalories = view.findViewById(R.id.tvMealCalories)
        tvAllergyNote = view.findViewById(R.id.tvAllergyNote)
        tvMealDesc = view.findViewById(R.id.tvMealDesc)
        tvNutritionGroup = view.findViewById(R.id.tvNutritionGroup)

        currentFamilyId = sessionManager.getFamilyId().orEmpty()

        refreshGreetingHeader()
        loadCurrentUserAvatar()

        layoutHomeMemberAll.setOnClickListener {
            selectMember(null)
        }
        layoutHomeMemberAdd.setOnClickListener {
            onAddMemberClicked()
        }

        ivHomeProfile.setOnClickListener {
            (activity as? HomeActivity)?.openAccountActivity()
        }
        view.findViewById<View>(R.id.tvViewAllSchedule)?.setOnClickListener {
            activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId =
                R.id.nav_schedule
        }
        view.findViewById<View>(R.id.btnViewHealthDetails)?.setOnClickListener {
            activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId =
                R.id.nav_health
        }
        view.findViewById<View>(R.id.btnViewRecipe)?.setOnClickListener {
            activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId =
                R.id.nav_nutrition
        }

        loadFamilyInviteCode()
        observeTodayMedications()
        observeHealthAndNutrition()
    }

    override fun onResume() {
        super.onResume()
        currentFamilyId = sessionManager.getFamilyId().orEmpty()
        refreshGreetingHeader()
        loadCurrentUserAvatar()
        if (latestMembers.isNotEmpty()) {
            renderMembersStrip(latestMembers)
        }
        renderDoseList(currentFamilyId, latestDoseItems)
        if (medicationsJob?.isActive != true || observedTodayDate != MedicationUiHelper.todayDateString()) {
            observeTodayMedications()
        }
    }

    private fun refreshGreetingHeader() {
        val name = sessionManager.getFullName()?.takeIf { it.isNotBlank() } ?: return
        tvGreetingTitle.text = "Chào $name"
    }

    private fun loadCurrentUserAvatar() {
        if (!isAdded || view == null) return
        val currentUid = sessionManager.getUid()?.takeIf { it.isNotBlank() }
            ?: authRepository.currentUid.orEmpty()
        val localAvatarKey = sessionManager.getAvatarKey()?.trim().orEmpty()
        val currentMember = latestMembers.firstOrNull { it.uid == currentUid }
        val resolvedKey = localAvatarKey.ifBlank { currentMember?.avatarKey?.trim().orEmpty() }

        if (resolvedKey.isNotBlank() && localAvatarKey.isBlank()) {
            sessionManager.saveAvatarKey(resolvedKey)
        }

        applyCurrentUserAvatar(
            avatarKey = resolvedKey,
            fallbackRelation = currentMember?.relation,
            fallbackRole = currentMember?.role ?: SessionManager.toFirestoreRole(sessionManager.getRole())
        )

        if (resolvedKey.isBlank() && currentUid.isNotBlank() && !isSyncingAvatarFromRemote) {
            isSyncingAvatarFromRemote = true
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    authRepository.fetchUser(currentUid).onSuccess { user ->
                        if (!isAdded || view == null) return@onSuccess
                        val remoteKey = user?.avatarKey?.trim().orEmpty()
                        if (remoteKey.isNotBlank()) {
                            sessionManager.saveAvatarKey(remoteKey)
                            val member = latestMembers.firstOrNull { it.uid == currentUid }
                            applyCurrentUserAvatar(
                                avatarKey = remoteKey,
                                fallbackRelation = member?.relation,
                                fallbackRole = user?.role ?: SessionManager.toFirestoreRole(sessionManager.getRole())
                            )
                            if (latestMembers.isNotEmpty()) {
                                renderMembersStrip(latestMembers)
                            }
                        }
                    }
                } finally {
                    isSyncingAvatarFromRemote = false
                }
            }
        }
    }

    private fun applyCurrentUserAvatar(
        avatarKey: String?,
        fallbackRelation: String?,
        fallbackRole: String?
    ) {
        if (!isAdded || view == null) return
        val drawableRes = MedicationUiHelper.resolveAvatarDrawable(
            avatarKey = avatarKey,
            fallbackRelation = fallbackRelation,
            fallbackRole = fallbackRole
        )
        ivHomeProfile.imageTintList = null
        ivHomeProfile.scaleType = ImageView.ScaleType.CENTER_CROP
        ivHomeProfile.setImageResource(drawableRes)
    }

    private fun loadFamilyInviteCode() {
        val isAdmin = SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN
        val familyId = currentFamilyId
        if (!isAdmin || familyId.isBlank()) {
            layoutFamilyCodeBadge.visibility = View.GONE
            return
        }

        val cachedCode = sessionManager.getInviteCode()
        if (!cachedCode.isNullOrBlank()) {
            cachedInviteCode = cachedCode
            tvFamilyCodeBadge.text = "# $cachedCode"
            layoutFamilyCodeBadge.visibility = View.VISIBLE
            layoutFamilyCodeBadge.setOnClickListener {
                copyInviteCodeToClipboard(cachedCode)
            }
            return
        }

        layoutFamilyCodeBadge.visibility = View.GONE
        viewLifecycleOwner.lifecycleScope.launch {
            familyRepository.fetchFamily(familyId).onSuccess { family ->
                val inviteCode = family?.inviteCode?.trim().orEmpty()
                if (inviteCode.isNotEmpty()) {
                    sessionManager.saveInviteCode(inviteCode)
                }
                if (inviteCode.isNotEmpty() && isAdded) {
                    cachedInviteCode = inviteCode
                    tvFamilyCodeBadge.text = "# $inviteCode"
                    layoutFamilyCodeBadge.visibility = View.VISIBLE
                    layoutFamilyCodeBadge.setOnClickListener {
                        copyInviteCodeToClipboard(inviteCode)
                    }
                }
            }
        }
    }

    private fun copyInviteCodeToClipboard(inviteCode: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Family Invite Code", inviteCode))
        Toast.makeText(
            requireContext(),
            "Đã sao chép mã mời: $inviteCode. Hãy gửi mã này cho người thân để tham gia gia đình.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun onAddMemberClicked() {
        val isAdmin = SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN
        if (!isAdmin) {
            Toast.makeText(
                requireContext(),
                "Chỉ Quản trị viên mới có thể cấp mã mời.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val existingCode = cachedInviteCode?.trim().orEmpty()
            .ifEmpty { sessionManager.getInviteCode().orEmpty() }
        if (existingCode.isNotEmpty()) {
            cachedInviteCode = existingCode
            showInviteCodeDialog(existingCode)
            return
        }

        val familyId = currentFamilyId
        if (familyId.isBlank()) {
            Toast.makeText(requireContext(), "Chưa tìm thấy thông tin gia đình.", Toast.LENGTH_SHORT).show()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            familyRepository.fetchFamily(familyId)
                .onSuccess { family ->
                    if (!isAdded) return@onSuccess
                    val code = family?.inviteCode?.trim().orEmpty()
                    if (code.isNotEmpty()) {
                        sessionManager.saveInviteCode(code)
                        cachedInviteCode = code
                        tvFamilyCodeBadge.text = "# $code"
                        layoutFamilyCodeBadge.visibility = View.VISIBLE
                        layoutFamilyCodeBadge.setOnClickListener { copyInviteCodeToClipboard(code) }
                        showInviteCodeDialog(code)
                    } else {
                        Toast.makeText(requireContext(), "Chưa có mã mời gia đình.", Toast.LENGTH_SHORT).show()
                    }
                }
                .onFailure {
                    if (!isAdded) return@onFailure
                    Toast.makeText(requireContext(), "Không thể tải mã mời gia đình.", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun showInviteCodeDialog(inviteCode: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Mời thành viên mới")
            .setMessage("Chia sẻ mã mời gia đình bên dưới cho người thân để tham gia:\n\n$inviteCode")
            .setPositiveButton("Sao chép mã") { _, _ ->
                copyInviteCodeToClipboard(inviteCode)
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun selectMember(memberId: String?) {
        if (selectedMemberId == memberId) return
        selectedMemberId = memberId
        renderMembersStrip(latestMembers)
        renderHealthSummary(latestMembers, latestMetrics)
        renderDoseList(currentFamilyId, latestDoseItems)
    }

    private fun applyMemberSelectionStyle(
        avatar: ShapeableImageView,
        labelView: TextView,
        displayName: String,
        isSelected: Boolean
    ) {
        val ctx = requireContext()
        val primaryColor = ContextCompat.getColor(ctx, R.color.primary)
        val onSurfaceColor = ContextCompat.getColor(ctx, R.color.on_surface)
        val strokeWidthPx = resources.getDimension(R.dimen.stroke_thick)

        if (isSelected) {
            avatar.strokeColor = ColorStateList.valueOf(primaryColor)
            avatar.strokeWidth = strokeWidthPx
            labelView.text = "$displayName●"
            labelView.setTextColor(primaryColor)
        } else {
            avatar.strokeWidth = 0f
            labelView.text = displayName
            labelView.setTextColor(onSurfaceColor)
        }
    }

    private fun renderMembersStrip(members: List<FamilyMember>) {
        if (selectedMemberId != null && members.none { it.uid == selectedMemberId }) {
            selectedMemberId = null
        }

        tvHomeMemberCount.text = "${members.size} người"
        applyMemberSelectionStyle(
            avatar = ivHomeMemberAll,
            labelView = tvHomeMemberAll,
            displayName = "Cả nhà",
            isSelected = selectedMemberId == null
        )

        homeMembersContainer.removeAllViews()
        homeMembersContainer.addView(layoutHomeMemberAll)

        val inflater = LayoutInflater.from(requireContext())
        members.forEach { member ->
            val itemView = inflater.inflate(R.layout.item_home_member, homeMembersContainer, false)
            val ivAvatar = itemView.findViewById<ShapeableImageView>(R.id.ivHomeMemberAvatar)
            val tvName = itemView.findViewById<TextView>(R.id.tvHomeMemberName)
            val displayName = member.displayName.ifBlank { "Thành viên" }

            ivAvatar.setImageResource(
                MedicationUiHelper.resolveMemberAvatar(
                    member = member,
                    currentUid = sessionManager.getUid(),
                    currentAvatarKey = sessionManager.getAvatarKey()
                )
            )
            ivAvatar.contentDescription = displayName
            applyMemberSelectionStyle(
                avatar = ivAvatar,
                labelView = tvName,
                displayName = displayName,
                isSelected = selectedMemberId == member.uid
            )

            itemView.setOnClickListener {
                selectMember(member.uid)
            }
            homeMembersContainer.addView(itemView)
        }

        homeMembersContainer.addView(layoutHomeMemberAdd)
    }

    private fun observeHealthAndNutrition() {
        val familyId = currentFamilyId
        if (familyId.isBlank()) {
            latestMembers = emptyList()
            latestMetrics = emptyList()
            renderMembersStrip(emptyList())
            renderHealthSummary(emptyList(), emptyList())
            renderNutritionSummary(emptyList(), emptyList())
            return
        }

        val today = MedicationUiHelper.todayDateString()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    familyRepository.observeFamilyMembers(familyId),
                    healthMetricRepository.observeHealthMetrics(familyId),
                    mealRepository.observeMealsByDate(familyId, today)
                ) { members, metrics, meals ->
                    Triple(members, metrics, meals)
                }
                    .catch { error ->
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải dữ liệu sức khỏe & dinh dưỡng.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { (members, metrics, meals) ->
                        val previousSelected = selectedMemberId
                        latestMembers = members
                        latestMetrics = metrics
                        val currentUid = sessionManager.getUid()
                        members.firstOrNull { it.uid == currentUid }?.displayName
                            ?.takeIf { it.isNotBlank() }
                            ?.let { tvGreetingTitle.text = "Chào $it" }
                        loadCurrentUserAvatar()
                        renderMembersStrip(members)
                        renderHealthSummary(members, metrics)
                        renderNutritionSummary(members, meals)
                        if (previousSelected != selectedMemberId) {
                            renderDoseList(familyId, latestDoseItems)
                        }
                    }
            }
        }
    }

    private fun renderHealthSummary(members: List<FamilyMember>, metrics: List<HealthMetric>) {
        val familyName = sessionManager.getFamilyName()?.takeIf { it.isNotBlank() } ?: "Gia đình"
        tvGreetingSub.text = "$familyName (${members.size} thành viên)"

        val ctx = requireContext()
        val colorPrimary = ContextCompat.getColor(ctx, R.color.primary)
        val colorWarning = ContextCompat.getColor(ctx, R.color.chart_orange)
        val colorError = ContextCompat.getColor(ctx, R.color.error)
        val colorNeutral = ContextCompat.getColor(ctx, R.color.on_surface_variant)

        val currentUid = sessionManager.getUid()
        val focusMember = selectedMemberId?.let { id -> members.firstOrNull { it.uid == id } }
            ?: members.firstOrNull { it.uid == currentUid }
            ?: members.firstOrNull()
        if (focusMember == null) {
            tvHealthCardTitle.text = "Chỉ số sức khỏe"
            tvWeightValue.text = "--"
            tvWeightStatus.text = "Chưa có dữ liệu"
            tvWeightStatus.setTextColor(colorNeutral)
            tvHeightValue.text = "--"
            tvHeightStatus.text = "Chưa cập nhật"
            tvHeightStatus.setTextColor(colorNeutral)
            tvBmiValue.text = "--"
            tvBmiValue.setTextColor(colorNeutral)
            tvBmiStatus.text = "Chưa đủ dữ liệu"
            tvBmiStatus.setTextColor(colorNeutral)
            tvBloodPressureTitle.text = "Huyết áp gần nhất"
            tvBloodPressureValue.text = "--/--"
            tvBloodPressureStatus.text = "Chưa có dữ liệu"
            tvBloodPressureStatus.setTextColor(colorNeutral)
            return
        }

        tvHealthCardTitle.text = "Chỉ số sức khỏe: ${focusMember.displayName}"
        val memberMetrics = metrics.filter { it.memberId == focusMember.uid }
        val weightMetrics = memberMetrics.filter { it.type == HealthMetric.TYPE_WEIGHT }
        val latestWeight = weightMetrics.firstOrNull()
        val prevWeight = weightMetrics.getOrNull(1)
        val latestBp = memberMetrics.firstOrNull { it.type == HealthMetric.TYPE_BLOOD_PRESSURE }
        val rawHeight = focusMember.healthProfile.heightCm
        val heightCm = if (rawHeight > 0.0 && rawHeight < 3.0) rawHeight * 100.0 else rawHeight

        if (heightCm > 0.0) {
            tvHeightValue.text = heightCm.roundToInt().toString()
            val bloodType = focusMember.healthProfile.bloodType.trim()
            tvHeightStatus.text = if (bloodType.isNotEmpty()) "Nhóm máu: $bloodType" else "Đã cập nhật"
            tvHeightStatus.setTextColor(colorNeutral)
        } else {
            tvHeightValue.text = "--"
            tvHeightStatus.text = "Chưa cập nhật"
            tvHeightStatus.setTextColor(colorNeutral)
        }

        if (latestWeight != null) {
            tvWeightValue.text = String.format(Locale.US, "%.1f", latestWeight.value1)
            if (prevWeight != null) {
                val diff = latestWeight.value1 - prevWeight.value1
                when {
                    kotlin.math.abs(diff) < 0.1 -> {
                        tvWeightStatus.text = "Ổn định"
                        tvWeightStatus.setTextColor(colorPrimary)
                    }
                    diff > 0 -> {
                        tvWeightStatus.text = String.format(Locale.US, "+%.1f kg", diff)
                        tvWeightStatus.setTextColor(colorWarning)
                    }
                    else -> {
                        tvWeightStatus.text = String.format(Locale.US, "%.1f kg", diff)
                        tvWeightStatus.setTextColor(colorPrimary)
                    }
                }
            } else {
                tvWeightStatus.text = "Mới ghi nhận"
                tvWeightStatus.setTextColor(colorPrimary)
            }
        } else {
            tvWeightValue.text = "--"
            tvWeightStatus.text = "Chưa có dữ liệu"
            tvWeightStatus.setTextColor(colorNeutral)
        }

        if (heightCm > 0.0 && latestWeight != null && latestWeight.value1 > 0.0) {
            val heightM = heightCm / 100.0
            val rawBmi = latestWeight.value1 / (heightM * heightM)
            val bmi = (rawBmi * 10.0).roundToInt() / 10.0
            Log.d(
                "HealthDebug",
                "HomeFragment BMI -> memberId=${focusMember.uid}, heightCm=$heightCm, weightKg=${latestWeight.value1}, bmiResult=$bmi"
            )
            tvBmiValue.text = String.format(Locale.US, "%.1f", bmi)
            val (bmiLabel, bmiColor) = when {
                bmi < 18.5 -> "Thiếu cân" to colorWarning
                bmi < 25.0 -> "Bình thường" to colorPrimary
                bmi < 30.0 -> "Thừa cân" to colorWarning
                else -> "Béo phì" to colorError
            }
            tvBmiStatus.text = bmiLabel
            tvBmiStatus.setTextColor(bmiColor)
            tvBmiValue.setTextColor(bmiColor)
        } else {
            Log.d(
                "HealthDebug",
                "HomeFragment BMI skipped -> memberId=${focusMember.uid}, heightCm=$heightCm, weightKg=${latestWeight?.value1}, bmiResult=null"
            )
            tvBmiValue.text = "--"
            tvBmiValue.setTextColor(colorNeutral)
            tvBmiStatus.text = "Chưa đủ dữ liệu"
            tvBmiStatus.setTextColor(colorNeutral)
        }

        if (latestBp != null) {
            val sys = latestBp.value1.roundToInt()
            val dia = (latestBp.value2 ?: 80.0).roundToInt()
            tvBloodPressureValue.text = "$sys/$dia"
            val (bpDayLabel, bpTimeLabel) = formatBloodPressureDateTime(latestBp.recordedAt)
            tvBloodPressureTitle.text = bpDayLabel
            tvBloodPressureStatus.text = bpTimeLabel
            tvBloodPressureStatus.setTextColor(colorNeutral)
        } else {
            tvBloodPressureTitle.text = "Huyết áp gần nhất"
            tvBloodPressureValue.text = "--/--"
            tvBloodPressureStatus.text = "Chưa có dữ liệu"
            tvBloodPressureStatus.setTextColor(colorNeutral)
        }
    }

    private fun formatBloodPressureDateTime(recordedAt: Date?): Pair<String, String> {
        val targetDate = recordedAt ?: Date()
        val nowCal = Calendar.getInstance()
        val targetCal = Calendar.getInstance().apply { time = targetDate }

        val isSameDay = nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)

        val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val isYesterday = yesterdayCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            yesterdayCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)

        val dayLabel = when {
            isSameDay -> "Huyết áp đo hôm nay"
            isYesterday -> "Huyết áp đo hôm qua"
            else -> {
                val dateStr = SimpleDateFormat("dd/MM", Locale.getDefault()).format(targetDate)
                "Huyết áp ngày $dateStr"
            }
        }
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(targetDate)
        return dayLabel to "Lúc $timeStr"
    }

    private fun renderNutritionSummary(members: List<FamilyMember>, meals: List<Meal>) {
        val allergies = members.flatMap { it.healthProfile.allergies }.distinct()
        tvAllergyNote.text = if (allergies.isEmpty()) {
            "Chưa ghi nhận dị ứng thực phẩm trong gia đình."
        } else {
            "Lưu ý dị ứng: ${allergies.joinToString(", ")}"
        }

        if (meals.isEmpty()) {
            badgeMealType.text = "Thực đơn hôm nay"
            tvMealTitle.text = "Chưa có thực đơn"
            tvMealCalories.text = "0\nkcal"
            tvMealDesc.text = "Nhấn nút bên dưới để thêm món ăn cho gia đình."
            tvNutritionGroup.text = "Chưa cập nhật"
            return
        }

        val preferredMeals = meals.filter { it.mealType == Meal.TYPE_LUNCH }.ifEmpty { meals }
        val mealTypeLabel = when (preferredMeals.first().mealType) {
            Meal.TYPE_BREAKFAST -> "Bữa sáng gia đình"
            Meal.TYPE_DINNER -> "Bữa tối gia đình"
            else -> "Bữa trưa gia đình"
        }
        val totalCal = preferredMeals.sumOf { it.calories }
        val dishesSummary = preferredMeals.flatMap { it.dishes }.distinct()

        badgeMealType.text = mealTypeLabel
        tvMealTitle.text = preferredMeals.joinToString(" & ") { it.title }
        tvMealCalories.text = "~$totalCal\nkcal"
        tvMealDesc.text = preferredMeals.mapNotNull { it.note.takeIf { n -> n.isNotBlank() } }
            .joinToString(" • ")
            .ifBlank { dishesSummary.joinToString(" • ").ifBlank { "Thực đơn dinh dưỡng gia đình" } }
        tvNutritionGroup.text = "${preferredMeals.size} món\nhôm nay"
    }

    private fun observeTodayMedications() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        currentFamilyId = familyId
        if (familyId.isBlank()) {
            medicationsJob?.cancel()
            medicationsJob = null
            renderDoseList("", emptyList())
            return
        }

        val today = MedicationUiHelper.todayDateString()
        observedTodayDate = today
        medicationsJob?.cancel()
        medicationsJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    medicationRepository.observeActiveMedications(familyId),
                    medicationRepository.observeMedicationLogsByDate(familyId, today)
                ) { meds, logs ->
                    MedicationUiHelper.buildDoseItems(meds, logs, today)
                }
                    .catch { error ->
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải lịch thuốc hôm nay.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { items ->
                        latestDoseItems = items
                        renderDoseList(familyId, items)
                    }
            }
        }
    }

    private fun renderDoseList(familyId: String, items: List<MedicationDoseItem>) {
        val visibleItems = selectedMemberId?.let { memberId ->
            items.filter { it.medication.memberId == memberId }
        } ?: items

        tvScheduleCount.text = visibleItems.size.toString()
        scheduleContainer.removeAllViews()

        if (visibleItems.isEmpty()) {
            tvScheduleEmpty.visibility = View.VISIBLE
            return
        }
        tvScheduleEmpty.visibility = View.GONE

        val inflater = LayoutInflater.from(requireContext())
        val ctx = requireContext()

        visibleItems.forEach { item ->
            val card = inflater.inflate(R.layout.item_home_dose_card, scheduleContainer, false)
            val root = card.findViewById<View>(R.id.cardHomeDoseRoot)
            val iconBg = card.findViewById<FrameLayout>(R.id.flHomeDoseIconBg)
            val icon = card.findViewById<ImageView>(R.id.ivHomeDoseIcon)
            val tvTitle = card.findViewById<TextView>(R.id.tvHomeDoseTitle)
            val tvMember = card.findViewById<TextView>(R.id.tvHomeDoseMemberBadge)
            val tvSubtitle = card.findViewById<TextView>(R.id.tvHomeDoseSubtitle)

            val med = item.medication
            tvTitle.text = med.name
            tvMember.text = med.memberName.ifBlank { "Thành viên" }

            when (item.status) {
                MedicationLog.STATUS_TAKEN -> {
                    root.setBackgroundResource(R.drawable.bg_stat_box)
                    iconBg.setBackgroundResource(R.drawable.bg_teal_circle)
                    icon.setImageResource(R.drawable.ic_white_check)
                    tvTitle.setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                    tvTitle.paintFlags = tvTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    val takenTime = MedicationUiHelper.formatTime(item.log?.takenAt)
                    tvSubtitle.text = if (takenTime.isNotBlank()) {
                        "${item.scheduledTime} • Đã uống lúc $takenTime"
                    } else {
                        "${item.scheduledTime} • Đã hoàn thành"
                    }
                }
                MedicationLog.STATUS_SKIPPED -> {
                    root.setBackgroundResource(R.drawable.bg_stat_box)
                    iconBg.setBackgroundResource(R.drawable.bg_gray_badge)
                    icon.setImageResource(R.drawable.ic_member_minus_circle)
                    tvTitle.setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                    tvTitle.paintFlags = tvTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                    tvSubtitle.text = "${item.scheduledTime} • Đã bỏ qua"
                }
                else -> {
                    root.setBackgroundResource(R.drawable.bg_card_white)
                    iconBg.setBackgroundResource(R.drawable.bg_coral_circle)
                    icon.setImageResource(R.drawable.ic_white_clock)
                    tvTitle.setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
                    tvTitle.paintFlags = tvTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                    tvSubtitle.text = listOf(item.scheduledTime, med.dosage, med.mealTiming)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                }
            }

            root.setOnClickListener {
                MedicationDetailBottomSheet.newInstance(familyId, item)
                    .show(parentFragmentManager, MedicationDetailBottomSheet.TAG)
            }

            scheduleContainer.addView(card)
        }
    }
}
