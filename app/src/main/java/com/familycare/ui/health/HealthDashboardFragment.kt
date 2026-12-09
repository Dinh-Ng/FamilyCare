package com.familycare.ui.health

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.familycare.R
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.HealthMetric
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.HealthMetricRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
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
    private lateinit var tvBloodPressureBadge: TextView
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
        tvBloodPressureBadge = view.findViewById(R.id.tvBloodPressureBadge)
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
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải chỉ số sức khỏe.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { metrics ->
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
        val latestBp = bpList.firstOrNull()
        if (latestBp != null) {
            val sys = latestBp.value1.roundToInt()
            val dia = (latestBp.value2 ?: 80.0).roundToInt()
            tvBloodPressureVal.text = "$sys/$dia"
            val isNormal = sys in 90..130 && dia in 60..85
            tvBloodPressureBadge.text = if (isNormal) "Ổn định - Tốt" else "Cần theo dõi"
            tvBloodPressureSafety.text = if (isNormal) "Bình thường" else "Ngoài chuẩn"
        } else {
            tvBloodPressureVal.text = "--/--"
            tvBloodPressureBadge.text = "Chưa đo"
            tvBloodPressureSafety.text = "Chưa có dữ liệu"
        }

        // 7-day trend
        if (bpList.isNotEmpty()) {
            val trendPoints = bpList.take(7).reversed().map { it.value1.toFloat() }
            chartTrendView.setPoints(trendPoints)
            tvTrendSubtitle.text = "Hiển thị ${trendPoints.size} lần đo huyết áp tâm thu gần nhất"
        } else {
            chartTrendView.setPoints(emptyList())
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

    private fun showQuickLogDialog(metricType: String) {
        val familyId = sessionManager.getFamilyId().orEmpty()
        val currentUid = sessionManager.getUid().orEmpty()
        if (familyId.isBlank() || currentUid.isBlank()) {
            Toast.makeText(requireContext(), "Phiên đăng nhập chưa gắn gia đình.", Toast.LENGTH_SHORT).show()
            return
        }

        val ctx = requireContext()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = resources.getDimensionPixelSize(R.dimen.space_lg)
            setPadding(pad, pad / 2, pad, 0)
        }

        val isBp = metricType == HealthMetric.TYPE_BLOOD_PRESSURE
        val etVal1 = EditText(ctx).apply {
            hint = if (isBp) "Tâm thu (mmHg, VD: 120)" else "Đường huyết (mmol/L, VD: 5.8)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val etVal2 = EditText(ctx).apply {
            hint = "Tâm trương (mmHg, VD: 80)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            visibility = if (isBp) View.VISIBLE else View.GONE
        }
        val etNote = EditText(ctx).apply {
            hint = "Ghi chú (VD: Trước ăn sáng)"
        }

        container.addView(etVal1)
        container.addView(etVal2)
        container.addView(etNote)

        AlertDialog.Builder(ctx)
            .setTitle(if (isBp) "Ghi nhận Huyết áp" else "Ghi nhận Đường huyết")
            .setView(container)
            .setPositiveButton("Lưu") { _, _ ->
                val v1 = parseDecimal(etVal1.text.toString())
                if (v1 == null || v1 <= 0.0) {
                    Toast.makeText(ctx, "Vui lòng nhập giá trị hợp lệ.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val v2 = if (isBp) parseDecimal(etVal2.text.toString()) else null
                if (isSaving) return@setPositiveButton
                isSaving = true
                Log.d(
                    "HealthDebug",
                    "HealthDashboardFragment save metric -> memberId=$currentUid, type=$metricType, value1=$v1, value2=$v2"
                )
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
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun parseDecimal(raw: String): Double? {
        return raw.trim().replace(',', '.').toDoubleOrNull()
    }
}
