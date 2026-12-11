package com.familycare.ui.health

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.HealthMetric
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.HealthMetricRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class HealthDashboardFragment : Fragment() {

    private val familyRepository by lazy { FamilyRepository() }
    private val healthMetricRepository by lazy { HealthMetricRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvHeaderFamilyTitle: TextView
    private lateinit var tvGreetingTitle: TextView
    private lateinit var tvGreetingSubtitle: TextView

    private lateinit var tvBloodPressureVal: TextView
    private lateinit var layoutBloodPressureBadge: View
    private lateinit var ivBloodPressureBadgeIcon: ImageView
    private lateinit var tvBloodPressureBadge: TextView
    private lateinit var pbBloodPressure: ProgressBar
    private lateinit var tvBloodPressureSafety: TextView
    private lateinit var tvBloodSugarVal: TextView
    private lateinit var tvHeartRateVal: TextView
    private lateinit var tvHeartRateBadge: TextView
    private lateinit var tvDashboardWeightVal: TextView
    private lateinit var tvDashboardWeightBmi: TextView

    private lateinit var tvTrendSubtitle: TextView
    private lateinit var chartTrendView: HealthBloodPressureTrendView

    private var currentMember: FamilyMember? = null
    private var isSaving: Boolean = false
    private val trendDateFormat = SimpleDateFormat("dd/MM", Locale("vi", "VN"))
    private val trendTimeFormat = SimpleDateFormat("HH:mm", Locale("vi", "VN"))

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_health_dashboard, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        bindViews(view)
        setupQuickLogActions(view)
        observeMyHealthMetrics()
    }

    private fun bindViews(view: View) {
        tvHeaderFamilyTitle = view.findViewById(R.id.tvHeaderFamilyTitle)
        tvGreetingTitle = view.findViewById(R.id.tvGreetingTitle)
        tvGreetingSubtitle = view.findViewById(R.id.tvGreetingSubtitle)

        tvBloodPressureVal = view.findViewById(R.id.tvBloodPressureVal)
        layoutBloodPressureBadge = view.findViewById(R.id.layoutBloodPressureBadge)
        ivBloodPressureBadgeIcon = view.findViewById(R.id.ivBloodPressureBadgeIcon)
        tvBloodPressureBadge = view.findViewById(R.id.tvBloodPressureBadge)
        pbBloodPressure = view.findViewById(R.id.pbBloodPressure)
        tvBloodPressureSafety = view.findViewById(R.id.tvBloodPressureSafety)
        tvBloodSugarVal = view.findViewById(R.id.tvBloodSugarVal)
        tvHeartRateVal = view.findViewById(R.id.tvHeartRateVal)
        tvHeartRateBadge = view.findViewById(R.id.tvHeartRateBadge)
        tvDashboardWeightVal = view.findViewById(R.id.tvDashboardWeightVal)
        tvDashboardWeightBmi = view.findViewById(R.id.tvDashboardWeightBmi)

        tvTrendSubtitle = view.findViewById(R.id.tvTrendSubtitle)
        chartTrendView = view.findViewById(R.id.chartTrendView)

        sessionManager.getFamilyName()?.takeIf { it.isNotBlank() }?.let {
            tvHeaderFamilyTitle.text = it
        }
        val name = sessionManager.getFullName()?.takeIf { it.isNotBlank() } ?: "bạn"
        tvGreetingTitle.text = "Xin chào $name, hôm nay bạn thế nào?"
    }

    private fun setupQuickLogActions(view: View) {
        view.findViewById<View>(R.id.cardQuickLogBloodPressure)?.setOnClickListener {
            showQuickLogDialog(HealthMetric.TYPE_BLOOD_PRESSURE)
        }
        view.findViewById<View>(R.id.cardQuickLogBloodSugar)?.setOnClickListener {
            showQuickLogDialog(HealthMetric.TYPE_BLOOD_SUGAR)
        }
    }

    private fun observeMyHealthMetrics() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        val currentUid = sessionManager.getUid().orEmpty()
        if (familyId.isBlank() || currentUid.isBlank()) {
            renderMetrics(emptyList())
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    familyRepository.observeFamilyMembers(familyId),
                    healthMetricRepository.observeHealthMetrics(familyId, memberId = currentUid)
                ) { members, metrics ->
                    currentMember = members.firstOrNull { it.uid == currentUid }
                    metrics
                }
                    .catch { error ->
                        if (isPermissionDenied(error)) {
                            Log.w("HealthDashboardFragment", "Health dashboard stream PERMISSION_DENIED", error)
                            (activity as? HomeActivity)?.handleMemberRemovedFromFamily()
                            return@catch
                        }
                        if (!isAdded || view == null) return@catch
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải chỉ số sức khỏe.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { metrics ->
                        if (!isAdded || view == null) return@collect
                        renderMetrics(metrics)
                    }
            }
        }
    }

    private fun renderMetrics(metrics: List<HealthMetric>) {
        val latestAny = metrics.firstOrNull()
        tvGreetingSubtitle.text = if (latestAny?.recordedAt != null) {
            "Đã cập nhật lúc ${MedicationUiHelper.formatTime(latestAny.recordedAt)}"
        } else {
            "Chưa có chỉ số nào được ghi nhận"
        }

        // Blood Pressure
        val bpList = metrics.filter { it.type == HealthMetric.TYPE_BLOOD_PRESSURE }
        renderBloodPressureCard(bpList.firstOrNull())

        // 7-day trend
        if (bpList.isNotEmpty()) {
            val recentBp = bpList.take(7).reversed()
            val dayKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val dayCounts = recentBp.groupingBy { metric ->
                metric.recordedAt?.let { dayKeyFormat.format(it) } ?: ""
            }.eachCount()
            val trendPoints = recentBp.map { metric ->
                val dayKey = metric.recordedAt?.let { dayKeyFormat.format(it) } ?: ""
                val hasMultipleSameDay = dayKey.isNotEmpty() && (dayCounts[dayKey] ?: 0) > 1
                HealthBloodPressureTrendView.TrendPoint(
                    systolic = metric.value1.toFloat(),
                    diastolic = metric.value2?.toFloat(),
                    dateLabel = formatTrendDateLabel(metric.recordedAt, useTimeOnly = hasMultipleSameDay)
                )
            }
            chartTrendView.setTrendPoints(trendPoints)
            tvTrendSubtitle.text = "Hiển thị ${trendPoints.size} lần đo huyết áp tâm thu gần nhất"
        } else {
            chartTrendView.setTrendPoints(emptyList())
            tvTrendSubtitle.text = "Chưa có dữ liệu huyết áp để vẽ xu hướng"
        }

        // Blood Sugar
        val latestSugar = metrics.firstOrNull { it.type == HealthMetric.TYPE_BLOOD_SUGAR }
        tvBloodSugarVal.text = if (latestSugar != null) {
            String.format(Locale.US, "%.1f", latestSugar.value1)
        } else {
            "--"
        }

        // Heart Rate
        val latestHr = metrics.firstOrNull { it.type == HealthMetric.TYPE_HEART_RATE }
        if (latestHr != null) {
            val bpm = latestHr.value1.roundToInt()
            tvHeartRateVal.text = bpm.toString()
            tvHeartRateBadge.text = if (bpm in 60..100) "Bình thường" else "Cần theo dõi"
        } else {
            tvHeartRateVal.text = "--"
            tvHeartRateBadge.text = "Chưa đo"
        }

        // Weight & BMI
        val latestWeight = metrics.firstOrNull { it.type == HealthMetric.TYPE_WEIGHT }
        if (latestWeight != null) {
            val weightKg = latestWeight.value1
            tvDashboardWeightVal.text = String.format(Locale.US, "%.1f", weightKg)
            val rawHeight = currentMember?.healthProfile?.heightCm ?: 0.0
            val heightCm = if (rawHeight > 0.0 && rawHeight < 3.0) rawHeight * 100.0 else rawHeight
            if (heightCm > 0.0) {
                val heightM = heightCm / 100.0
                val rawBmi = weightKg / (heightM * heightM)
                val bmi = (rawBmi * 10.0).roundToInt() / 10.0
                Log.d(
                    "HealthDebug",
                    "HealthDashboardFragment BMI -> memberId=${currentMember?.uid}, heightCm=$heightCm, weightKg=$weightKg, bmiResult=$bmi"
                )
                tvDashboardWeightBmi.text = String.format(Locale.US, "BMI %.1f", bmi)
            } else {
                Log.d(
                    "HealthDebug",
                    "HealthDashboardFragment BMI skipped -> memberId=${currentMember?.uid}, heightCm=$heightCm, weightKg=$weightKg, bmiResult=null"
                )
                tvDashboardWeightBmi.text = "Cập nhật chiều cao ở Hồ sơ y tế"
            }
        } else {
            tvDashboardWeightVal.text = "--"
            tvDashboardWeightBmi.text = "Chưa đo"
        }
    }

    private fun renderBloodPressureCard(latestBp: HealthMetric?) {
        if (!isAdded || view == null) return

        val state = if (latestBp == null) {
            BloodPressureUiState(
                valueText = "--/--",
                valueColorHex = "#6B7280",
                badgeText = "Chưa đo",
                badgeBgHex = "#F3F4F6",
                badgeTextHex = "#6B7280",
                badgeIconRes = null,
                progress = 0,
                progressColorHex = "#E5E7EB",
                safetyText = "Chưa có dữ liệu",
                safetyColorHex = "#6B7280"
            )
        } else {
            val sys = latestBp.value1.roundToInt()
            val dia = (latestBp.value2 ?: 80.0).roundToInt()
            val progress = (sys / 200f * 100).roundToInt().coerceIn(15, 100)
            when {
                sys >= 140 || dia >= 90 -> BloodPressureUiState(
                    valueText = "$sys/$dia",
                    valueColorHex = "#DC2626",
                    badgeText = "Cần theo dõi",
                    badgeBgHex = "#FEE2E2",
                    badgeTextHex = "#DC2626",
                    badgeIconRes = R.drawable.ic_warning_badge,
                    progress = progress,
                    progressColorHex = "#DC2626",
                    safetyText = "Huyết áp cao",
                    safetyColorHex = "#DC2626"
                )
                sys in 130..139 || dia in 85..89 -> BloodPressureUiState(
                    valueText = "$sys/$dia",
                    valueColorHex = "#C2410C",
                    badgeText = "Cần theo dõi",
                    badgeBgHex = "#FFF4E5",
                    badgeTextHex = "#C2410C",
                    badgeIconRes = R.drawable.ic_warning_badge,
                    progress = progress,
                    progressColorHex = "#F59E0B",
                    safetyText = "Tiền tăng huyết áp",
                    safetyColorHex = "#C2410C"
                )
                sys < 90 || dia < 60 -> BloodPressureUiState(
                    valueText = "$sys/$dia",
                    valueColorHex = "#C2410C",
                    badgeText = "Huyết áp thấp",
                    badgeBgHex = "#FFF4E5",
                    badgeTextHex = "#C2410C",
                    badgeIconRes = R.drawable.ic_warning_badge,
                    progress = progress,
                    progressColorHex = "#F59E0B",
                    safetyText = "Huyết áp thấp",
                    safetyColorHex = "#C2410C"
                )
                else -> BloodPressureUiState(
                    valueText = "$sys/$dia",
                    valueColorHex = "#00614F",
                    badgeText = "Ổn định - Tốt",
                    badgeBgHex = "#E0F7EF",
                    badgeTextHex = "#00614F",
                    badgeIconRes = R.drawable.ic_check_small_teal,
                    progress = progress,
                    progressColorHex = "#00614F",
                    safetyText = "Bình thường",
                    safetyColorHex = "#131E1B"
                )
            }
        }

        val badgeTextColor = Color.parseColor(state.badgeTextHex)
        tvBloodPressureVal.text = state.valueText
        tvBloodPressureVal.setTextColor(Color.parseColor(state.valueColorHex))

        tvBloodPressureBadge.text = state.badgeText
        tvBloodPressureBadge.setTextColor(badgeTextColor)
        ViewCompat.setBackgroundTintList(
            layoutBloodPressureBadge,
            ColorStateList.valueOf(Color.parseColor(state.badgeBgHex))
        )

        if (state.badgeIconRes != null) {
            ivBloodPressureBadgeIcon.visibility = View.VISIBLE
            ivBloodPressureBadgeIcon.setImageResource(state.badgeIconRes)
            ImageViewCompat.setImageTintList(
                ivBloodPressureBadgeIcon,
                ColorStateList.valueOf(badgeTextColor)
            )
        } else {
            ivBloodPressureBadgeIcon.visibility = View.GONE
        }

        pbBloodPressure.progress = state.progress
        pbBloodPressure.progressTintList = ColorStateList.valueOf(Color.parseColor(state.progressColorHex))

        tvBloodPressureSafety.text = state.safetyText
        tvBloodPressureSafety.setTextColor(Color.parseColor(state.safetyColorHex))
    }

    private data class BloodPressureUiState(
        val valueText: String,
        val valueColorHex: String,
        val badgeText: String,
        val badgeBgHex: String,
        val badgeTextHex: String,
        val badgeIconRes: Int?,
        val progress: Int,
        val progressColorHex: String,
        val safetyText: String,
        val safetyColorHex: String
    )

    private fun showQuickLogDialog(metricType: String) {
        val familyId = sessionManager.getFamilyId().orEmpty()
        val currentUid = sessionManager.getUid().orEmpty()
        if (familyId.isBlank() || currentUid.isBlank()) {
            Toast.makeText(requireContext(), "Phiên đăng nhập chưa gắn gia đình.", Toast.LENGTH_SHORT).show()
            return
        }

        val ctx = requireContext()
        val isBp = metricType == HealthMetric.TYPE_BLOOD_PRESSURE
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

        dialogView.findViewById<TextView>(R.id.tvDialogTitle).text =
            if (isBp) "Ghi nhận Huyết áp" else "Ghi nhận Đường huyết"
        dialogView.findViewById<TextView>(R.id.tvDialogSubtitle).text =
            "Cập nhật nhanh chỉ số sức khỏe cá nhân"

        dialogView.findViewById<View>(R.id.layoutMemberField).visibility = View.GONE
        dialogView.findViewById<View>(R.id.layoutTypeField).visibility = View.GONE
        dialogView.findViewById<View>(R.id.layoutHeightField).visibility = View.GONE
        dialogView.findViewById<View>(R.id.layoutValue2Field).visibility =
            if (isBp) View.VISIBLE else View.GONE

        val tvValue1Label = dialogView.findViewById<TextView>(R.id.tvValue1Label)
        val etValue1 = dialogView.findViewById<EditText>(R.id.etValue1)
        val etValue2 = dialogView.findViewById<EditText>(R.id.etValue2)
        val etNote = dialogView.findViewById<EditText>(R.id.etNote)

        tvValue1Label.text = if (isBp) "Tâm thu (mmHg)" else "Đường huyết (mmol/L)"
        etValue1.hint = if (isBp) "VD: 120" else "VD: 5.8"
        etNote.hint = "VD: Trước ăn sáng"

        dialogView.findViewById<View>(R.id.btnDialogClose).setOnClickListener { dialog.dismiss() }
        dialogView.findViewById<View>(R.id.btnCancelMetric).setOnClickListener { dialog.dismiss() }
        dialogView.findViewById<View>(R.id.btnSaveMetric).setOnClickListener {
            etValue1.error = null
            etValue2.error = null

            val v1 = parseDecimal(etValue1.text.toString())
            if (v1 == null) {
                val msg = "Vui lòng nhập giá trị hợp lệ."
                etValue1.error = msg
                etValue1.requestFocus()
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val v2 = if (isBp) parseDecimal(etValue2.text.toString()) else null
            if (isBp && v2 == null) {
                val msg = "Vui lòng nhập huyết áp tâm trương."
                etValue2.error = msg
                etValue2.requestFocus()
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val unit = if (isBp) "mmHg" else "mmol/L"
            val validationError = HealthMetricRepository.validateMetricValues(metricType, v1, v2, unit)
            if (validationError != null) {
                if (isBp && validationError.contains("tâm trương", ignoreCase = true)) {
                    etValue2.error = validationError
                    etValue2.requestFocus()
                } else {
                    etValue1.error = validationError
                    etValue1.requestFocus()
                }
                Toast.makeText(ctx, validationError, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (isSaving) return@setOnClickListener
            isSaving = true
            Log.d(
                "HealthDebug",
                "HealthDashboardFragment save metric -> memberId=$currentUid, type=$metricType, value1=$v1, value2=$v2"
            )
            dialog.dismiss()
            viewLifecycleOwner.lifecycleScope.launch {
                val result = healthMetricRepository.addHealthMetric(
                    familyId,
                    HealthMetric(
                        memberId = currentUid,
                        type = metricType,
                        value1 = v1,
                        value2 = v2,
                        unit = if (isBp) "mmHg" else "mmol/L",
                        note = etNote.text.toString().trim()
                    )
                )
                isSaving = false
                result.onSuccess {
                    Toast.makeText(ctx, "Đã lưu chỉ số.", Toast.LENGTH_SHORT).show()
                }.onFailure { error ->
                    Toast.makeText(
                        ctx,
                        error.localizedMessage ?: "Không thể lưu chỉ số.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        dialog.show()
    }

    private fun formatTrendDateLabel(date: Date?, useTimeOnly: Boolean = false): String {
        if (date == null) return "Mới"
        if (useTimeOnly) {
            return trendTimeFormat.format(date)
        }
        return trendDateFormat.format(date)
    }

    private fun parseDecimal(raw: String): Double? {
        return raw.trim().replace(',', '.').toDoubleOrNull()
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
