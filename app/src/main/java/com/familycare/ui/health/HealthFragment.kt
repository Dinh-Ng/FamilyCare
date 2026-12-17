package com.familycare.ui.health

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.StyleSpan
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.ai.NutritionAiAdvisor
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.HealthMetric
import com.familycare.data.model.HealthProfile
import com.familycare.data.model.User
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.HealthMetricRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class HealthFragment : Fragment() {

    private val familyRepository by lazy { FamilyRepository() }
    private val healthMetricRepository by lazy { HealthMetricRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvMemberCount: TextView
    private lateinit var membersContainer: LinearLayout
    private lateinit var tvLastMeasuredDate: TextView
    private lateinit var btnEditPhysical: View

    private lateinit var tvHeightValue: TextView
    private lateinit var tvHeightStatus: TextView
    private lateinit var tvWeightValue: TextView
    private lateinit var tvWeightStatus: TextView
    private lateinit var tvBloodPressureValue: TextView
    private lateinit var tvBloodPressureStatus: TextView

    private lateinit var tvBmiSubtitle: TextView
    private lateinit var tvBmiValue: TextView
    private lateinit var tvBmiStatus: TextView
    private lateinit var tvBmiPointerValue: TextView
    private lateinit var layoutBmiPointer: View

    private lateinit var tvAlertsEdit: View
    private lateinit var tvAllergyDetail: TextView
    private lateinit var tvAllergyStatusBadge: TextView
    private lateinit var tvFamilyHistoryDetail: TextView

    private lateinit var tvWhoSubtitle: TextView
    private lateinit var tvViewMorePhysicalChart: TextView
    private lateinit var tvWhoStatus: TextView
    private lateinit var tabHeightHaz: TextView
    private lateinit var tabWeightWaz: TextView
    private lateinit var tabBmiForAge: TextView
    private lateinit var tvAxisLabel: TextView
    private lateinit var tvChartLatestBadge: TextView
    private lateinit var healthPhysicalChartView: HealthPhysicalChartView
    private lateinit var tvChartLegendMember: TextView

    private enum class PhysicalChartTab {
        HEIGHT, WEIGHT, BMI
    }

    private var members: List<FamilyMember> = emptyList()
    private var allMetrics: List<HealthMetric> = emptyList()
    private var selectedMemberId: String? = null
    private var selectedChartTab: PhysicalChartTab = PhysicalChartTab.HEIGHT
    private var isSaving: Boolean = false

    private val shortDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN"))
    private val chartDateFormat = SimpleDateFormat("dd/MM", Locale("vi", "VN"))
    private val chartTimeFormat = SimpleDateFormat("HH:mm", Locale("vi", "VN"))
    private val chartDayKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_health_profile, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        bindViews(view)
        setupActions(view)
        observeFamilyHealth()
    }

    private fun bindViews(view: View) {
        tvMemberCount = view.findViewById(R.id.tvMemberCount)
        membersContainer = view.findViewById(R.id.healthMembersContainer)
        tvLastMeasuredDate = view.findViewById(R.id.tvLastMeasuredDate)
        btnEditPhysical = view.findViewById(R.id.btnEditPhysical)

        tvHeightValue = view.findViewById(R.id.tvHeightValue)
        tvHeightStatus = view.findViewById(R.id.tvHeightStatus)
        tvWeightValue = view.findViewById(R.id.tvWeightValue)
        tvWeightStatus = view.findViewById(R.id.tvWeightStatus)
        tvBloodPressureValue = view.findViewById(R.id.tvBloodPressureValue)
        tvBloodPressureStatus = view.findViewById(R.id.tvBloodPressureStatus)

        tvBmiSubtitle = view.findViewById(R.id.tvBmiSubtitle)
        tvBmiValue = view.findViewById(R.id.tvBmiValue)
        tvBmiStatus = view.findViewById(R.id.tvBmiStatus)
        tvBmiPointerValue = view.findViewById(R.id.tvBmiPointerValue)
        layoutBmiPointer = view.findViewById(R.id.layoutBmiPointer)

        tvAlertsEdit = view.findViewById(R.id.tvAlertsEdit)
        tvAllergyDetail = view.findViewById(R.id.tvAllergyDetail)
        tvAllergyStatusBadge = view.findViewById(R.id.tvAllergyStatusBadge)
        tvFamilyHistoryDetail = view.findViewById(R.id.tvFamilyHistoryDetail)

        tvWhoSubtitle = view.findViewById(R.id.tvWhoSubtitle)
        tvViewMorePhysicalChart = view.findViewById(R.id.tvViewMorePhysicalChart)
        tvWhoStatus = view.findViewById(R.id.tvWhoStatus)
        tabHeightHaz = view.findViewById(R.id.tabHeightHaz)
        tabWeightWaz = view.findViewById(R.id.tabWeightWaz)
        tabBmiForAge = view.findViewById(R.id.tabBmiForAge)
        tvAxisLabel = view.findViewById(R.id.tvAxisLabel)
        tvChartLatestBadge = view.findViewById(R.id.tvChartLatestBadge)
        healthPhysicalChartView = view.findViewById(R.id.healthPhysicalChartView)
        tvChartLegendMember = view.findViewById(R.id.tvChartLegendMember)
    }

    private fun setupActions(view: View) {
        btnEditPhysical.setOnClickListener {
            val target = currentSelectedMember()
            if (target != null && !canEditMember(target)) {
                Toast.makeText(
                    requireContext(),
                    "Bạn chỉ có quyền ghi nhận chỉ số cho chính mình.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            showAddMetricDialog()
        }
        tvAlertsEdit.setOnClickListener {
            val target = currentSelectedMember()
            if (target == null) {
                Toast.makeText(requireContext(), "Chưa có thông tin thành viên.", Toast.LENGTH_SHORT).show()
            } else if (!canEditMember(target)) {
                Toast.makeText(
                    requireContext(),
                    "Bạn chỉ có quyền chỉnh sửa hồ sơ của chính mình.",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                showEditHealthProfileDialog(target)
            }
        }
        tabHeightHaz.setOnClickListener { switchChartTab(PhysicalChartTab.HEIGHT) }
        tabWeightWaz.setOnClickListener { switchChartTab(PhysicalChartTab.WEIGHT) }
        tabBmiForAge.setOnClickListener { switchChartTab(PhysicalChartTab.BMI) }
        tvViewMorePhysicalChart.setOnClickListener {
            val familyId = sessionManager.getFamilyId().orEmpty()
            val memberId = currentSelectedMember()?.uid ?: selectedMemberId.orEmpty()
            if (familyId.isBlank() || memberId.isBlank()) {
                Toast.makeText(
                    requireContext(),
                    "Chưa có thông tin thành viên.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            val intent = Intent(requireContext(), HealthPhysicalDetailActivity::class.java).apply {
                putExtra(HealthPhysicalDetailActivity.EXTRA_FAMILY_ID, familyId)
                putExtra(HealthPhysicalDetailActivity.EXTRA_MEMBER_ID, memberId)
                putExtra(HealthPhysicalDetailActivity.EXTRA_INITIAL_TAB, selectedChartTab.name)
            }
            startActivity(intent)
        }
        updateChartTabStyles()
    }

    private fun observeFamilyHealth() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            renderEmptyState()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    familyRepository.observeFamilyMembers(familyId),
                    healthMetricRepository.observeHealthMetrics(familyId)
                ) { familyMembers, metrics ->
                    familyMembers to metrics
                }
                    .catch { error ->
                        if (isPermissionDenied(error)) {
                            Log.w("HealthFragment", "Health stream PERMISSION_DENIED", error)
                            (activity as? HomeActivity)?.handleMemberRemovedFromFamily()
                            return@catch
                        }
                        if (!isAdded || view == null) return@catch
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải hồ sơ sức khỏe.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { (familyMembers, metrics) ->
                        if (!isAdded || view == null) return@collect
                        members = familyMembers
                        allMetrics = metrics
                        if (selectedMemberId == null || members.none { it.uid == selectedMemberId }) {
                            val currentUid = sessionManager.getUid()
                            selectedMemberId = members.firstOrNull { it.uid == currentUid }?.uid
                                ?: members.firstOrNull()?.uid
                        }
                        renderMemberChips()
                        renderSelectedMemberHealth()
                    }
            }
        }
    }

    private fun currentSelectedMember(): FamilyMember? {
        return members.firstOrNull { it.uid == selectedMemberId } ?: members.firstOrNull()
    }

    private fun isCurrentUserAdmin(): Boolean {
        return SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN
    }

    private fun canEditMember(selectedMember: FamilyMember): Boolean {
        val currentUid = sessionManager.getUid()
        return isCurrentUserAdmin() || (selectedMember.uid == currentUid)
    }

    private fun renderMemberChips() {
        tvMemberCount.text = "${members.size} người"
        membersContainer.removeAllViews()

        val ctx = requireContext()
        val avatarSize = resources.getDimensionPixelSize(R.dimen.avatar_size_lg)
        val marginEnd = resources.getDimensionPixelSize(R.dimen.screen_margin_horizontal)
        val strokeSelected = resources.getDimensionPixelSize(R.dimen.stroke_thick)

        members.forEach { member ->
            val isSelected = member.uid == selectedMemberId
            val itemLayout = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    this.marginEnd = marginEnd
                }
                isClickable = true
                isFocusable = true
            }

            val avatarCard = MaterialCardView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
                radius = avatarSize / 2f
                cardElevation = 0f
                preventCornerOverlap = false
                strokeWidth = if (isSelected) strokeSelected else 0
                strokeColor = ContextCompat.getColor(ctx, R.color.primary)
            }
            val avatarImg = ImageView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(MedicationUiHelper.resolveMemberAvatar(member))
            }
            avatarCard.addView(avatarImg)

            val nameView = TextView(ctx).apply {
                setTextAppearance(R.style.TextAppearance_FamilyCare_LabelMedium)
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (isSelected) R.color.primary else R.color.on_surface_variant
                    )
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = resources.getDimensionPixelSize(R.dimen.space_xs)
                }
                text = if (isSelected) "${member.displayName} •" else member.displayName
            }

            itemLayout.addView(avatarCard)
            itemLayout.addView(nameView)
            itemLayout.setOnClickListener {
                selectedMemberId = member.uid
                renderMemberChips()
                renderSelectedMemberHealth()
            }
            membersContainer.addView(itemLayout)
        }
    }

    private fun renderSelectedMemberHealth() {
        if (!isAdded || view == null) return
        val member = currentSelectedMember()
        if (member == null) {
            renderEmptyState()
            return
        }

        val currentUid = sessionManager.getUid()
        val isCurrentUserAdmin = isCurrentUserAdmin()
        val canEditProfile = isCurrentUserAdmin || (member.uid == currentUid)
        val editVisibility = if (canEditProfile) View.VISIBLE else View.GONE
        tvAlertsEdit.visibility = editVisibility
        btnEditPhysical.visibility = editVisibility

        val memberMetrics = allMetrics.filter { it.memberId == member.uid }
        val latestWeight = memberMetrics.firstOrNull { it.type == HealthMetric.TYPE_WEIGHT }
        val prevWeight = memberMetrics.filter { it.type == HealthMetric.TYPE_WEIGHT }.getOrNull(1)
        val latestBp = memberMetrics.firstOrNull { it.type == HealthMetric.TYPE_BLOOD_PRESSURE }
        val latestAny = memberMetrics.firstOrNull()

        tvLastMeasuredDate.text = if (latestAny?.recordedAt != null) {
            "Lần đo gần nhất: ${shortDateFormat.format(latestAny.recordedAt)} (${member.displayName})"
        } else {
            "Chưa có dữ liệu đo (${member.displayName})"
        }

        // Height from HealthProfile (fallback to latest HEIGHT metric if profile is empty)
        val latestHeightMetric = memberMetrics.firstOrNull {
            it.type.equals(HealthMetricRepository.TYPE_HEIGHT, ignoreCase = true)
        }
        val heightCm = normalizeHeightCm(member.healthProfile.heightCm)
            .takeIf { it > 0.0 }
            ?: normalizeHeightCm(latestHeightMetric?.value1 ?: 0.0)
        if (heightCm > 0.0) {
            tvHeightValue.text = formatOneDecimal(heightCm)
            tvHeightStatus.text = "Nhóm máu: ${member.healthProfile.bloodType.ifBlank { "--" }}"
        } else {
            tvHeightValue.text = "--"
            tvHeightStatus.text = "Cập nhật ở Hồ sơ y tế"
        }

        // Weight
        if (latestWeight != null) {
            tvWeightValue.text = String.format(Locale.US, "%.1f", latestWeight.value1)
            tvWeightStatus.text = if (prevWeight != null) {
                val diff = latestWeight.value1 - prevWeight.value1
                val sign = if (diff >= 0) "+" else ""
                String.format(Locale.US, "%s%.1f kg", sign, diff)
            } else {
                "Đã ghi nhận"
            }
        } else {
            tvWeightValue.text = "--"
            tvWeightStatus.text = "Chưa đo"
        }

        // Blood Pressure
        if (latestBp != null) {
            val sys = latestBp.value1.roundToInt()
            val dia = (latestBp.value2 ?: 80.0).roundToInt()
            tvBloodPressureValue.text = "$sys/$dia"
            tvBloodPressureStatus.text = when {
                sys >= 140 || dia >= 90 -> "Huyết áp cao"
                sys < 90 || dia < 60 -> "Huyết áp thấp"
                else -> "Bình thường"
            }
        } else {
            tvBloodPressureValue.text = "--/--"
            tvBloodPressureStatus.text = "Chưa đo"
        }

        // BMI Card
        val weightKg = latestWeight?.value1 ?: 0.0
        if (heightCm > 0.0 && weightKg > 0.0) {
            val heightM = heightCm / 100.0
            val rawBmi = weightKg / (heightM * heightM)
            val bmi = (rawBmi * 10.0).roundToInt() / 10.0
            Log.d(
                "HealthDebug",
                "HealthFragment BMI -> memberId=${member.uid}, heightCm=$heightCm, weightKg=$weightKg, bmiResult=$bmi"
            )
            val bmiFormatted = String.format(Locale.US, "%.1f", bmi)
            val heightFormatted = String.format(Locale.US, "%.2fm", heightM)
            tvBmiSubtitle.text = "${member.displayName} ($heightFormatted - ${String.format(Locale.US, "%.1f", weightKg)}kg)"
            tvBmiValue.text = bmiFormatted
            tvBmiPointerValue.text = bmiFormatted
            tvBmiStatus.text = when {
                bmi < 18.5 -> "Thiếu cân"
                bmi < 25.0 -> "Cân đối (Lý tưởng)"
                bmi < 30.0 -> "Thừa cân"
                else -> "Béo phì"
            }
            val bias = ((bmi - 15.0) / 20.0).coerceIn(0.05, 0.95).toFloat()
            (layoutBmiPointer.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
                lp.horizontalBias = bias
                layoutBmiPointer.layoutParams = lp
            }
        } else {
            Log.d(
                "HealthDebug",
                "HealthFragment BMI skipped -> memberId=${member.uid}, heightCm=$heightCm, weightKg=$weightKg, bmiResult=null"
            )
            tvBmiValue.text = "--"
            tvBmiPointerValue.text = "--"
            if (heightCm <= 0.0 && weightKg > 0.0) {
                tvBmiSubtitle.text = "${member.displayName} (${String.format(Locale.US, "%.1f", weightKg)}kg - Chưa có chiều cao)"
                tvBmiStatus.text = "Chưa có chiều cao"
            } else if (heightCm > 0.0) {
                tvBmiSubtitle.text = "${member.displayName} (${String.format(Locale.US, "%.2fm", heightCm / 100.0)} - Chưa có cân nặng)"
                tvBmiStatus.text = "Chưa có cân nặng"
            } else {
                tvBmiSubtitle.text = "${member.displayName} (Chưa có chiều cao & cân nặng)"
                tvBmiStatus.text = "Chưa có chiều cao & cân nặng"
            }
            (layoutBmiPointer.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
                lp.horizontalBias = 0.5f
                layoutBmiPointer.layoutParams = lp
            }
        }

        // Medical History & Allergies Card
        val allergies = member.healthProfile.allergies
        val allergyPrefix = "${member.displayName}: "
        val allergyContent = if (allergies.isEmpty()) {
            tvAllergyStatusBadge.text = "An toàn"
            "Chưa ghi nhận dị ứng thuốc hoặc thức ăn."
        } else {
            tvAllergyStatusBadge.text = "Cần lưu ý"
            allergies.joinToString(", ")
        }
        tvAllergyDetail.text = SpannableStringBuilder().apply {
            append(allergyPrefix)
            setSpan(
                StyleSpan(Typeface.BOLD),
                0,
                allergyPrefix.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            append(allergyContent)
        }

        val familyNotes = members.mapNotNull { m ->
            val parts = mutableListOf<String>()
            if (m.healthProfile.allergies.isNotEmpty()) {
                parts.add("dị ứng ${m.healthProfile.allergies.joinToString(", ")}")
            }
            if (m.healthProfile.chronicDiseases.isNotEmpty()) {
                parts.add(m.healthProfile.chronicDiseases.joinToString(", "))
            }
            if (parts.isEmpty()) null else "${m.displayName}: ${parts.joinToString("; ")}"
        }
        tvFamilyHistoryDetail.text = if (familyNotes.isEmpty()) {
            "Gia đình chưa ghi nhận tiền sử bệnh nền hoặc dị ứng đặc biệt."
        } else {
            "Gia đình: ${familyNotes.joinToString(" | ")}"
        }

        renderPhysicalChart(member, memberMetrics)
    }

    private fun switchChartTab(tab: PhysicalChartTab) {
        if (selectedChartTab == tab) return
        selectedChartTab = tab
        updateChartTabStyles()
        val member = currentSelectedMember()
        val memberMetrics = if (member != null) {
            allMetrics.filter { it.memberId == member.uid }
        } else {
            emptyList()
        }
        renderPhysicalChart(member, memberMetrics)
    }

    private fun updateChartTabStyles() {
        val ctx = context ?: return
        val selectedTextColor = ContextCompat.getColor(ctx, R.color.on_primary)
        val unselectedTextColor = ContextCompat.getColor(ctx, R.color.on_surface_variant)

        val tabs = listOf(
            tabHeightHaz to PhysicalChartTab.HEIGHT,
            tabWeightWaz to PhysicalChartTab.WEIGHT,
            tabBmiForAge to PhysicalChartTab.BMI
        )
        tabs.forEach { (tabView, tabType) ->
            if (tabType == selectedChartTab) {
                tabView.setBackgroundResource(R.drawable.bg_tab_selected)
                tabView.setTextColor(selectedTextColor)
            } else {
                tabView.background = null
                tabView.setTextColor(unselectedTextColor)
            }
        }
    }

    private fun renderPhysicalChart(member: FamilyMember?, memberMetrics: List<HealthMetric>) {
        if (member == null) {
            tvWhoSubtitle.text = "Chưa có dữ liệu thành viên"
            tvWhoStatus.text = "Chưa có dữ liệu"
            tvChartLatestBadge.text = ""
            tvChartLegendMember.text = "Thực tế"
            healthPhysicalChartView.showEmptyState("Chưa có dữ liệu gia đình")
            return
        }

        tvWhoSubtitle.text = "${member.displayName} • Cập nhật tự động"
        tvChartLegendMember.text = "${member.displayName} (Thực tế)"

        val heightMetrics = memberMetrics
            .filter { it.type.equals(HealthMetricRepository.TYPE_HEIGHT, ignoreCase = true) }
            .take(10)
            .reversed()
        val latestHeightFromHistory = heightMetrics.lastOrNull()?.let { normalizeHeightCm(it.value1) } ?: 0.0
        val heightCm = normalizeHeightCm(member.healthProfile.heightCm)
            .takeIf { it > 0.0 }
            ?: latestHeightFromHistory
        val heightM = heightCm / 100.0
        val weightMetrics = memberMetrics
            .filter { it.type == HealthMetric.TYPE_WEIGHT }
            .take(10)
            .reversed()

        when (selectedChartTab) {
            PhysicalChartTab.HEIGHT -> {
                tvAxisLabel.text = "Chiều cao (cm)"
                if (heightMetrics.isNotEmpty()) {
                    val xLabels = buildPhysicalChartLabels(heightMetrics)
                    val chartPoints = heightMetrics.mapIndexed { index, metric ->
                        HealthPhysicalChartView.ChartPoint(
                            value = normalizeHeightCm(metric.value1).toFloat(),
                            label = xLabels[index]
                        )
                    }
                    val latestMetric = heightMetrics.last()
                    val latestHeight = normalizeHeightCm(latestMetric.value1)
                    val latestDate = formatLatestBadgeDate(latestMetric.recordedAt)
                    tvChartLatestBadge.text = "$latestDate: ${formatOneDecimal(latestHeight)} cm"
                    tvWhoStatus.text = if (heightMetrics.size >= 2) {
                        val prevHeight = normalizeHeightCm(heightMetrics[heightMetrics.size - 2].value1)
                        val diff = latestHeight - prevHeight
                        when {
                            kotlin.math.abs(diff) < 0.1 -> "Ổn định"
                            diff > 0 -> "Tăng ${formatOneDecimal(diff)} cm"
                            else -> "Giảm ${formatOneDecimal(-diff)} cm"
                        }
                    } else {
                        "Đã cập nhật"
                    }
                    healthPhysicalChartView.setChartData(
                        newPoints = chartPoints,
                        safeRange = null,
                        reference = latestHeight.toFloat(),
                        useDecimals = true
                    )
                } else if (heightCm > 0.0) {
                    tvChartLatestBadge.text = "Hiện tại: ${formatOneDecimal(heightCm)} cm"
                    tvWhoStatus.text = "Đã cập nhật"
                    healthPhysicalChartView.setChartData(
                        newPoints = listOf(
                            HealthPhysicalChartView.ChartPoint(
                                value = heightCm.toFloat(),
                                label = "Hiện tại"
                            )
                        ),
                        safeRange = null,
                        reference = heightCm.toFloat(),
                        useDecimals = heightCm % 1.0 != 0.0
                    )
                } else {
                    tvChartLatestBadge.text = "Chưa có dữ liệu"
                    tvWhoStatus.text = "Chưa cập nhật"
                    healthPhysicalChartView.showEmptyState(
                        "Chưa có dữ liệu chiều cao cho ${member.displayName}"
                    )
                }
            }

            PhysicalChartTab.WEIGHT -> {
                tvAxisLabel.text = "Cân nặng (kg)"
                if (weightMetrics.isEmpty()) {
                    tvChartLatestBadge.text = "Chưa có dữ liệu"
                    tvWhoStatus.text = "Chưa đo"
                    healthPhysicalChartView.showEmptyState(
                        "Chưa có dữ liệu cân nặng cho ${member.displayName}"
                    )
                } else {
                    val latest = weightMetrics.last()
                    val latestDate = formatLatestBadgeDate(latest.recordedAt)
                    tvChartLatestBadge.text = String.format(
                        Locale.US,
                        "%s: %.1f kg",
                        latestDate,
                        latest.value1
                    )
                    tvWhoStatus.text = when {
                        weightMetrics.size >= 2 -> {
                            val prev = weightMetrics[weightMetrics.size - 2]
                            val diff = latest.value1 - prev.value1
                            when {
                                kotlin.math.abs(diff) < 0.1 -> "Ổn định"
                                diff > 0 -> String.format(Locale.US, "Tăng %.1f kg", diff)
                                else -> String.format(Locale.US, "Giảm %.1f kg", -diff)
                            }
                        }
                        heightCm > 0.0 -> {
                            val bmi = latest.value1 / (heightM * heightM)
                            when {
                                bmi < 18.5 -> "Thiếu cân"
                                bmi < 25.0 -> "Cân đối"
                                bmi < 30.0 -> "Thừa cân"
                                else -> "Béo phì"
                            }
                        }
                        else -> "Đã ghi nhận"
                    }
                    val safeWeightRange = if (heightCm > 0.0) {
                        val minSafe = (18.5 * heightM * heightM).toFloat()
                        val maxSafe = (24.9 * heightM * heightM).toFloat()
                        minSafe..maxSafe
                    } else {
                        null
                    }
                    val refWeight = if (heightCm > 0.0) {
                        (21.7 * heightM * heightM).toFloat()
                    } else {
                        null
                    }
                    val xLabels = buildPhysicalChartLabels(weightMetrics)
                    val chartPoints = weightMetrics.mapIndexed { index, metric ->
                        HealthPhysicalChartView.ChartPoint(metric.value1.toFloat(), xLabels[index])
                    }
                    healthPhysicalChartView.setChartData(
                        newPoints = chartPoints,
                        safeRange = safeWeightRange,
                        reference = refWeight,
                        useDecimals = true
                    )
                }
            }

            PhysicalChartTab.BMI -> {
                tvAxisLabel.text = "Chỉ số BMI"
                if (heightCm <= 0.0 || weightMetrics.isEmpty()) {
                    tvChartLatestBadge.text = "Chưa có dữ liệu"
                    val missingLabel = when {
                        heightCm <= 0.0 && weightMetrics.isEmpty() -> "Chưa có chiều cao & cân nặng"
                        heightCm <= 0.0 -> "Chưa có chiều cao"
                        else -> "Chưa có cân nặng"
                    }
                    tvWhoStatus.text = missingLabel
                    healthPhysicalChartView.showEmptyState(
                        "Chưa đủ dữ liệu ($missingLabel) cho ${member.displayName}"
                    )
                } else {
                    val xLabels = buildPhysicalChartLabels(weightMetrics)
                    val bmiPoints = weightMetrics.mapIndexed { index, metric ->
                        val rawBmi = metric.value1 / (heightM * heightM)
                        val roundedBmi = ((rawBmi * 10.0).roundToInt() / 10.0).toFloat()
                        HealthPhysicalChartView.ChartPoint(roundedBmi, xLabels[index])
                    }
                    val latestBmiPoint = bmiPoints.last()
                    val latestDate = formatLatestBadgeDate(weightMetrics.last().recordedAt)
                    tvChartLatestBadge.text = String.format(
                        Locale.US,
                        "%s: %.1f BMI",
                        latestDate,
                        latestBmiPoint.value
                    )
                    tvWhoStatus.text = when {
                        latestBmiPoint.value < 18.5f -> "Thiếu cân"
                        latestBmiPoint.value < 25.0f -> "Bình thường"
                        latestBmiPoint.value < 30.0f -> "Thừa cân"
                        else -> "Béo phì"
                    }
                    healthPhysicalChartView.setChartData(
                        newPoints = bmiPoints,
                        safeRange = 18.5f..24.9f,
                        reference = 21.7f,
                        useDecimals = true
                    )
                }
            }
        }
    }

    private fun renderEmptyState() {
        tvAlertsEdit.visibility = View.GONE
        btnEditPhysical.visibility = View.GONE
        tvMemberCount.text = "0 người"
        tvLastMeasuredDate.text = "Chưa có dữ liệu gia đình"
        tvHeightValue.text = "--"
        tvWeightValue.text = "--"
        tvBloodPressureValue.text = "--/--"
        tvBmiValue.text = "--"
        tvBmiPointerValue.text = "--"
        tvBmiSubtitle.text = "Chưa có dữ liệu"
        tvBmiStatus.text = "Chưa có chiều cao & cân nặng"
        renderPhysicalChart(null, emptyList())
    }

    private fun showAddMetricDialog() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            Toast.makeText(requireContext(), "Bạn chưa tham gia gia đình nào.", Toast.LENGTH_SHORT).show()
            return
        }

        val ctx = requireContext()
        val isCurrentUserAdmin = isCurrentUserAdmin()
        val selectableMembers = if (isCurrentUserAdmin && members.isNotEmpty()) {
            members
        } else {
            val self = members.firstOrNull { it.uid == sessionManager.getUid() }
            if (self != null) listOf(self) else emptyList()
        }

        val dialogView = LayoutInflater.from(ctx).inflate(R.layout.dialog_add_health_metric, null, false)
        val dialog = BottomSheetDialog(ctx).apply {
            setContentView(dialogView)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setOnShowListener { dialogInterface ->
                val bottomSheet = (dialogInterface as? BottomSheetDialog)
                    ?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                bottomSheet?.let { sheet ->
                    sheet.setBackgroundColor(Color.TRANSPARENT)
                    val behavior = BottomSheetBehavior.from(sheet)
                    behavior.state = BottomSheetBehavior.STATE_EXPANDED
                    behavior.skipCollapsed = true
                }
            }
        }

        val layoutMemberField = dialogView.findViewById<View>(R.id.layoutMemberField)
        val spinnerMember = dialogView.findViewById<Spinner>(R.id.spinnerMember)
        val spinnerType = dialogView.findViewById<Spinner>(R.id.spinnerMetricType)
        val tvValue1Label = dialogView.findViewById<TextView>(R.id.tvValue1Label)
        val etValue1 = dialogView.findViewById<EditText>(R.id.etValue1)
        val layoutValue2Field = dialogView.findViewById<View>(R.id.layoutValue2Field)
        val etValue2 = dialogView.findViewById<EditText>(R.id.etValue2)
        val layoutHeightField = dialogView.findViewById<View>(R.id.layoutHeightField)
        val etHeightCm = dialogView.findViewById<EditText>(R.id.etHeightCm)
        val tvEstimatedBmiPreview = dialogView.findViewById<TextView>(R.id.tvEstimatedBmiPreview)
        val etNote = dialogView.findViewById<EditText>(R.id.etNote)
        val btnClose = dialogView.findViewById<View>(R.id.btnDialogClose)
        val btnCancel = dialogView.findViewById<View>(R.id.btnCancelMetric)
        val btnSave = dialogView.findViewById<View>(R.id.btnSaveMetric)

        if (selectableMembers.isNotEmpty()) {
            layoutMemberField.visibility = View.VISIBLE
            val memberAdapter = ArrayAdapter(
                ctx,
                android.R.layout.simple_spinner_item,
                selectableMembers.map { it.displayName }
            ).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            spinnerMember.adapter = memberAdapter
            val idx = selectableMembers.indexOfFirst { it.uid == selectedMemberId }.coerceAtLeast(0)
            spinnerMember.setSelection(idx)
        } else {
            layoutMemberField.visibility = View.GONE
        }

        val typeLabels = arrayOf(
            "Chỉ số thể chất (Cân nặng & Chiều cao)",
            "Huyết áp (mmHg)",
            "Đường huyết (mmol/L)",
            "Nhịp tim (bpm)"
        )
        val typeValues = arrayOf(
            HealthMetric.TYPE_WEIGHT,
            HealthMetric.TYPE_BLOOD_PRESSURE,
            HealthMetric.TYPE_BLOOD_SUGAR,
            HealthMetric.TYPE_HEART_RATE
        )
        val typeUnits = arrayOf("kg", "mmHg", "mmol/L", "bpm")

        val typeAdapter = ArrayAdapter(
            ctx,
            android.R.layout.simple_spinner_item,
            typeLabels
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerType.adapter = typeAdapter

        fun selectedDialogMember(): FamilyMember? {
            return if (isCurrentUserAdmin && selectableMembers.isNotEmpty()) {
                selectableMembers.getOrNull(spinnerMember.selectedItemPosition) ?: currentSelectedMember()
            } else {
                members.firstOrNull { it.uid == sessionManager.getUid() } ?: currentSelectedMember()
            }
        }

        fun prefillHeightForMember(member: FamilyMember?) {
            val currentHeight = normalizeHeightCm(member?.healthProfile?.heightCm ?: 0.0)
            if (currentHeight > 0.0) {
                val formatted = if (currentHeight % 1.0 == 0.0) {
                    currentHeight.toInt().toString()
                } else {
                    String.format(Locale.US, "%.1f", currentHeight)
                }
                etHeightCm.setText(formatted)
            } else {
                etHeightCm.setText("")
            }
        }

        fun updateEstimatedBmiPreview() {
            val selectedType = typeValues.getOrElse(spinnerType.selectedItemPosition) { "" }
            if (selectedType != HealthMetric.TYPE_WEIGHT) {
                tvEstimatedBmiPreview.visibility = View.GONE
                return
            }

            tvEstimatedBmiPreview.visibility = View.VISIBLE
            val weightKg = parseDecimal(etValue1.text.toString())
            val heightCm = parseDecimal(etHeightCm.text.toString())?.let { normalizeHeightCm(it) }
            val secondaryTextColor = ContextCompat.getColor(ctx, R.color.on_surface_variant)

            if (weightKg == null || weightKg !in 2.0..250.0) {
                tvEstimatedBmiPreview.text = "Nhập cân nặng & chiều cao để xem BMI ước tính"
                tvEstimatedBmiPreview.setTextColor(secondaryTextColor)
                return
            }

            if (heightCm == null || heightCm !in 40.0..250.0) {
                tvEstimatedBmiPreview.text = "Nhập chiều cao (cm) để xem BMI ước tính"
                tvEstimatedBmiPreview.setTextColor(secondaryTextColor)
                return
            }

            val heightM = heightCm / 100.0
            val bmi = weightKg / (heightM * heightM)
            val bmiStr = String.format(Locale.US, "%.1f", bmi)
            val (statusText, statusColor) = when {
                bmi < 18.5 -> "Thiếu cân" to Color.parseColor("#C2410C")
                bmi < 25.0 -> "Bình thường" to ContextCompat.getColor(ctx, R.color.primary)
                bmi < 30.0 -> "Thừa cân" to Color.parseColor("#C2410C")
                else -> "Béo phì" to Color.parseColor("#DC2626")
            }
            tvEstimatedBmiPreview.text = "BMI ước tính: $bmiStr ($statusText)"
            tvEstimatedBmiPreview.setTextColor(statusColor)
        }

        prefillHeightForMember(selectedDialogMember())
        updateEstimatedBmiPreview()

        if (selectableMembers.isNotEmpty()) {
            spinnerMember.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    prefillHeightForMember(selectedDialogMember())
                    updateEstimatedBmiPreview()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }

        spinnerType.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedType = typeValues[position]
                etValue1.error = null
                etValue2.error = null
                etHeightCm.error = null
                layoutValue2Field.visibility =
                    if (selectedType == HealthMetric.TYPE_BLOOD_PRESSURE) View.VISIBLE else View.GONE
                layoutHeightField.visibility =
                    if (selectedType == HealthMetric.TYPE_WEIGHT) View.VISIBLE else View.GONE
                when (selectedType) {
                    HealthMetric.TYPE_WEIGHT -> {
                        tvValue1Label.text = "Cân nặng (kg)"
                        etValue1.hint = "VD: 62.5"
                        etHeightCm.hint = "VD: 168.5"
                    }
                    HealthMetric.TYPE_BLOOD_PRESSURE -> {
                        tvValue1Label.text = "Tâm thu (mmHg)"
                        etValue1.hint = "VD: 120"
                    }
                    HealthMetric.TYPE_HEART_RATE -> {
                        tvValue1Label.text = "Nhịp tim (bpm)"
                        etValue1.hint = "VD: 75"
                    }
                    else -> {
                        tvValue1Label.text = "Đường huyết (mmol/L)"
                        etValue1.hint = "VD: 5.8"
                    }
                }
                updateEstimatedBmiPreview()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        etValue1.doAfterTextChanged { updateEstimatedBmiPreview() }
        etHeightCm.doAfterTextChanged { updateEstimatedBmiPreview() }

        btnClose.setOnClickListener { dialog.dismiss() }
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            etValue1.error = null
            etValue2.error = null
            etHeightCm.error = null

            val typeIdx = spinnerType.selectedItemPosition
            val metricType = typeValues[typeIdx]
            val unit = typeUnits[typeIdx]

            val val1 = parseDecimal(etValue1.text.toString())
            if (val1 == null) {
                val msg = "Vui lòng nhập giá trị hợp lệ."
                etValue1.error = msg
                etValue1.requestFocus()
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val val2 = if (metricType == HealthMetric.TYPE_BLOOD_PRESSURE) {
                parseDecimal(etValue2.text.toString())
            } else {
                null
            }
            if (metricType == HealthMetric.TYPE_BLOOD_PRESSURE && val2 == null) {
                val msg = "Vui lòng nhập huyết áp tâm trương."
                etValue2.error = msg
                etValue2.requestFocus()
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val validationError = HealthMetricRepository.validateMetricValues(metricType, val1, val2, unit)
            if (validationError != null) {
                if (metricType == HealthMetric.TYPE_BLOOD_PRESSURE &&
                    validationError.contains("tâm trương", ignoreCase = true)
                ) {
                    etValue2.error = validationError
                    etValue2.requestFocus()
                } else {
                    etValue1.error = validationError
                    etValue1.requestFocus()
                }
                Toast.makeText(ctx, validationError, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val normalizedHeightCm = if (metricType == HealthMetric.TYPE_WEIGHT) {
                val rawHeightText = etHeightCm.text.toString().trim()
                if (rawHeightText.isNotEmpty()) {
                    val parsedHeight = parseDecimal(rawHeightText)
                    if (parsedHeight == null || parsedHeight <= 0.0) {
                        val msg = "Vui lòng nhập chiều cao hợp lệ (> 0)."
                        etHeightCm.error = msg
                        etHeightCm.requestFocus()
                        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    val normalized = normalizeHeightCm(parsedHeight)
                    val heightError = HealthMetricRepository.validateHeightCm(normalized)
                    if (heightError != null) {
                        etHeightCm.error = heightError
                        etHeightCm.requestFocus()
                        Toast.makeText(ctx, heightError, Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    normalized
                } else {
                    null
                }
            } else {
                null
            }

            val targetMember = selectedDialogMember()
            val targetUid = targetMember?.uid?.takeIf { it.isNotBlank() }
                ?: selectedMemberId?.takeIf { isCurrentUserAdmin && it.isNotBlank() }
                ?: sessionManager.getUid().orEmpty()

            Log.d(
                "HealthDebug",
                "HealthFragment save metric -> memberId=$targetUid, type=$metricType, value1=$val1, value2=$val2, heightCm=$normalizedHeightCm"
            )
            saveHealthMetric(
                familyId = familyId,
                metric = HealthMetric(
                    memberId = targetUid,
                    type = metricType,
                    value1 = val1,
                    value2 = val2,
                    unit = typeUnits[typeIdx],
                    note = etNote.text.toString().trim()
                ),
                targetMember = targetMember,
                newHeightCm = normalizedHeightCm
            )
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun saveHealthMetric(
        familyId: String,
        metric: HealthMetric,
        targetMember: FamilyMember? = null,
        newHeightCm: Double? = null
    ) {
        if (isSaving) return
        isSaving = true
        viewLifecycleOwner.lifecycleScope.launch {
            val metricResult = healthMetricRepository.addHealthMetric(familyId, metric)
            var profileUpdateError: Throwable? = null
            if (metricResult.isSuccess &&
                newHeightCm != null &&
                newHeightCm in HealthMetricRepository.MIN_HEIGHT_CM..HealthMetricRepository.MAX_HEIGHT_CM
            ) {
                val previousHeightCm = normalizeHeightCm(targetMember?.healthProfile?.heightCm ?: 0.0)
                val hasHeightChanged = kotlin.math.abs(newHeightCm - previousHeightCm) > 0.01
                val hasHeightHistory = allMetrics.any {
                    it.memberId == metric.memberId &&
                        it.type.equals(HealthMetricRepository.TYPE_HEIGHT, ignoreCase = true)
                }

                if (metric.type == HealthMetric.TYPE_WEIGHT && (hasHeightChanged || !hasHeightHistory)) {
                    val heightHistoryResult = healthMetricRepository.addHealthMetric(
                        familyId,
                        HealthMetric(
                            memberId = metric.memberId,
                            type = HealthMetricRepository.TYPE_HEIGHT,
                            value1 = newHeightCm,
                            unit = "cm"
                        )
                    )
                    heightHistoryResult.onFailure { err ->
                        Log.w("HealthDebug", "Failed to auto-log HEIGHT metric: ${err.localizedMessage}")
                    }
                }

                if (targetMember != null &&
                    canEditMember(targetMember) &&
                    kotlin.math.abs(newHeightCm - targetMember.healthProfile.heightCm) > 0.01
                ) {
                    val updatedProfile = targetMember.healthProfile.copy(heightCm = newHeightCm)
                    val profileResult = familyRepository.updateHealthProfile(familyId, targetMember.uid, updatedProfile)
                    if (profileResult.isSuccess) {
                        NutritionAiAdvisor.clearSafetyCache()
                    }
                    profileUpdateError = profileResult.exceptionOrNull()
                    Log.d(
                        "HealthDebug",
                        "HealthFragment update heightCm -> memberId=${targetMember.uid}, heightCm=$newHeightCm, success=${profileResult.isSuccess}"
                    )
                }
            }
            isSaving = false
            if (!isAdded || view == null) return@launch
            metricResult.onSuccess {
                if (metric.memberId.isNotBlank()) {
                    selectedMemberId = metric.memberId
                }
                val msg = if (profileUpdateError != null) {
                    "Đã lưu chỉ số, nhưng chưa cập nhật được hồ sơ chiều cao: ${profileUpdateError.localizedMessage}"
                } else {
                    "Đã lưu chỉ số sức khỏe."
                }
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
            }.onFailure { error ->
                Toast.makeText(
                    requireContext(),
                    error.localizedMessage ?: "Không thể lưu chỉ số.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun showEditHealthProfileDialog(member: FamilyMember) {
        if (!canEditMember(member)) {
            Toast.makeText(
                requireContext(),
                "Bạn chỉ có quyền chỉnh sửa hồ sơ của chính mình.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) return

        val ctx = requireContext()
        val profile = member.healthProfile
        val dialogView = LayoutInflater.from(ctx).inflate(R.layout.dialog_edit_health_profile, null, false)
        val dialog = BottomSheetDialog(ctx).apply {
            setContentView(dialogView)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setOnShowListener { dialogInterface ->
                val bottomSheet = (dialogInterface as? BottomSheetDialog)
                    ?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                bottomSheet?.let { sheet ->
                    sheet.setBackgroundColor(Color.TRANSPARENT)
                    val behavior = BottomSheetBehavior.from(sheet)
                    behavior.state = BottomSheetBehavior.STATE_EXPANDED
                    behavior.skipCollapsed = true
                }
            }
        }

        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvEditProfileSubtitle)
        val btnClose = dialogView.findViewById<View>(R.id.btnEditProfileClose)
        val etBloodType = dialogView.findViewById<EditText>(R.id.etProfileBloodType)
        val etHeightCm = dialogView.findViewById<EditText>(R.id.etProfileHeightCm)
        val etAllergies = dialogView.findViewById<EditText>(R.id.etProfileAllergies)
        val etChronicDiseases = dialogView.findViewById<EditText>(R.id.etProfileChronicDiseases)
        val etEmergencyPhone = dialogView.findViewById<EditText>(R.id.etProfileEmergencyPhone)
        val btnCancel = dialogView.findViewById<View>(R.id.btnCancelEditProfile)
        val btnSave = dialogView.findViewById<View>(R.id.btnSaveEditProfile)

        tvSubtitle.text = "Thành viên: ${member.displayName}"
        etBloodType.setText(profile.bloodType)
        val normalizedCurrentHeight = normalizeHeightCm(profile.heightCm)
        if (normalizedCurrentHeight > 0.0) {
            val formattedHeight = if (normalizedCurrentHeight % 1.0 == 0.0) {
                normalizedCurrentHeight.toInt().toString()
            } else {
                String.format(Locale.US, "%.1f", normalizedCurrentHeight)
            }
            etHeightCm.setText(formattedHeight)
        } else {
            etHeightCm.setText("")
        }
        etAllergies.setText(profile.allergies.joinToString(", "))
        etChronicDiseases.setText(profile.chronicDiseases.joinToString(", "))
        etEmergencyPhone.setText(profile.emergencyPhone)

        btnClose.setOnClickListener { dialog.dismiss() }
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            if (isSaving) return@setOnClickListener
            etHeightCm.error = null

            val rawHeight = etHeightCm.text.toString().trim()
            val normalizedHeightCm = if (rawHeight.isNotEmpty()) {
                val parsedHeight = parseDecimal(rawHeight)
                if (parsedHeight == null || parsedHeight <= 0.0) {
                    val msg = "Vui lòng nhập chiều cao hợp lệ (> 0)."
                    etHeightCm.error = msg
                    etHeightCm.requestFocus()
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val normalized = normalizeHeightCm(parsedHeight)
                val heightError = HealthMetricRepository.validateHeightCm(normalized)
                if (heightError != null) {
                    etHeightCm.error = heightError
                    etHeightCm.requestFocus()
                    Toast.makeText(ctx, heightError, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                normalized
            } else {
                0.0
            }

            val updatedProfile = HealthProfile(
                bloodType = etBloodType.text.toString().trim().uppercase(Locale.US),
                heightCm = normalizedHeightCm,
                allergies = etAllergies.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() },
                chronicDiseases = etChronicDiseases.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() },
                emergencyPhone = etEmergencyPhone.text.toString().trim()
            )

            isSaving = true
            btnSave.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val result = familyRepository.updateHealthProfile(familyId, member.uid, updatedProfile)
                if (result.isSuccess) {
                    NutritionAiAdvisor.clearSafetyCache()
                }
                if (result.isSuccess &&
                    normalizedHeightCm in HealthMetricRepository.MIN_HEIGHT_CM..HealthMetricRepository.MAX_HEIGHT_CM
                ) {
                    val previousHeightCm = normalizeHeightCm(profile.heightCm)
                    val hasHeightChanged = kotlin.math.abs(normalizedHeightCm - previousHeightCm) > 0.01
                    val hasHeightHistory = allMetrics.any {
                        it.memberId == member.uid &&
                            it.type.equals(HealthMetricRepository.TYPE_HEIGHT, ignoreCase = true)
                    }
                    if (hasHeightChanged || !hasHeightHistory) {
                        healthMetricRepository.addHealthMetric(
                            familyId,
                            HealthMetric(
                                memberId = member.uid,
                                type = HealthMetricRepository.TYPE_HEIGHT,
                                value1 = normalizedHeightCm,
                                unit = "cm"
                            )
                        ).onFailure { err ->
                            Log.w("HealthDebug", "Failed to log HEIGHT from profile edit: ${err.localizedMessage}")
                        }
                    }
                }
                isSaving = false
                if (!isAdded || view == null) return@launch
                btnSave.isEnabled = true
                result.onSuccess {
                    Toast.makeText(requireContext(), "Đã cập nhật hồ sơ y tế.", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }.onFailure { error ->
                    Toast.makeText(
                        requireContext(),
                        error.localizedMessage ?: "Không thể cập nhật hồ sơ.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        dialog.show()
    }

    private fun buildPhysicalChartLabels(metrics: List<HealthMetric>): List<String> {
        val dayKeys = metrics.map { chartDayKeyFormat.format(it.recordedAt ?: Date()) }
        val dayCounts = dayKeys.groupingBy { it }.eachCount()
        val allSameDay = dayCounts.size == 1 && metrics.size > 1
        return metrics.mapIndexed { index, metric ->
            val date = metric.recordedAt
            if (date == null) {
                "Mới"
            } else {
                val countForDay = dayCounts[dayKeys[index]] ?: 1
                if (allSameDay || countForDay > 1) {
                    chartTimeFormat.format(date)
                } else {
                    chartDateFormat.format(date)
                }
            }
        }
    }

    private fun formatLatestBadgeDate(date: Date?): String {
        if (date == null) return "Mới"
        val isToday = chartDayKeyFormat.format(date) == chartDayKeyFormat.format(Date())
        return if (isToday) {
            "${chartDateFormat.format(date)} ${chartTimeFormat.format(date)}"
        } else {
            chartDateFormat.format(date)
        }
    }

    private fun parseDecimal(raw: String): Double? {
        return raw.trim().replace(',', '.').toDoubleOrNull()
    }

    private fun normalizeHeightCm(rawHeight: Double): Double {
        return if (rawHeight > 0.0 && rawHeight < 3.0) rawHeight * 100.0 else rawHeight
    }

    private fun formatOneDecimal(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    private fun isPermissionDenied(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is FirebaseFirestoreException &&
                current.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }
}
