package com.familycare.ui.health

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.HealthMetric
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.HealthMetricRepository
import com.familycare.util.SessionManager
import com.google.android.material.chip.Chip
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class HealthPhysicalDetailActivity : AppCompatActivity() {

    private lateinit var sessionManager: SessionManager
    private val familyRepository by lazy { FamilyRepository() }
    private val healthMetricRepository by lazy { HealthMetricRepository() }

    private lateinit var btnBack: ImageButton
    private lateinit var tvMemberName: TextView
    private lateinit var tabHeight: TextView
    private lateinit var tabWeight: TextView
    private lateinit var tabBmi: TextView
    private lateinit var chip7Days: Chip
    private lateinit var chip30Days: Chip
    private lateinit var chip3Months: Chip
    private lateinit var chipAll: Chip
    private lateinit var chipCustom: Chip
    private lateinit var tvDateRangeLabel: TextView
    private lateinit var tvStatLatest: TextView
    private lateinit var tvStatAverage: TextView
    private lateinit var tvStatChange: TextView
    private lateinit var tvAxisLabel: TextView
    private lateinit var detailChartView: HealthPhysicalChartView
    private lateinit var layoutBmiScale: View
    private lateinit var tvHistoryCount: TextView
    private lateinit var tvHistoryEmpty: TextView
    private lateinit var rvHistory: RecyclerView

    private lateinit var historyAdapter: PhysicalHistoryAdapter

    private var familyId: String = ""
    private var currentUid: String = ""
    private var targetMemberId: String = ""
    private var isAdmin: Boolean = false

    private var selectedTab: PhysicalTab = PhysicalTab.HEIGHT
    private var selectedRange: DateRangeFilter = DateRangeFilter.DAYS_7
    private var customStartMs: Long? = null
    private var customEndMs: Long? = null

    private var members: List<FamilyMember> = emptyList()
    private var allMetrics: List<HealthMetric> = emptyList()
    private var isDeleting: Boolean = false

    private val fullDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN"))
    private val timestampFormat = SimpleDateFormat("HH:mm • dd/MM/yyyy", Locale("vi", "VN"))
    private val chartDateFormat = SimpleDateFormat("dd/MM", Locale("vi", "VN"))
    private val chartTimeFormat = SimpleDateFormat("HH:mm", Locale("vi", "VN"))
    private val chartDayKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private enum class PhysicalTab {
        HEIGHT, WEIGHT, BMI
    }

    private enum class DateRangeFilter {
        DAYS_7, DAYS_30, MONTHS_3, ALL, CUSTOM
    }

    private data class HistoryItem(
        val metricId: String,
        val valueText: String,
        val badgeText: String,
        val isNegativeDelta: Boolean,
        val timestampText: String,
        val canDelete: Boolean
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        setContentView(R.layout.activity_health_physical_detail)

        sessionManager = SessionManager(this)
        familyId = intent.getStringExtra(EXTRA_FAMILY_ID).orEmpty()
            .ifBlank { sessionManager.getFamilyId().orEmpty() }
        currentUid = sessionManager.getUid().orEmpty()
        if (!sessionManager.isLoggedIn() || familyId.isBlank() || currentUid.isBlank()) {
            finish()
            return
        }

        isAdmin = SessionManager.toUiRole(sessionManager.getRole()) == HomeActivity.ROLE_PARENT
        targetMemberId = intent.getStringExtra(EXTRA_MEMBER_ID).orEmpty().ifBlank { currentUid }
        selectedTab = when (intent.getStringExtra(EXTRA_INITIAL_TAB)?.uppercase(Locale.US)) {
            "WEIGHT" -> PhysicalTab.WEIGHT
            "BMI" -> PhysicalTab.BMI
            else -> PhysicalTab.HEIGHT
        }

        val rootLayout = findViewById<View>(R.id.physicalDetailRootLayout)
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        bindViews()
        setupActions()
        updateTabStyles()
        updateDateRangeLabel()
        observeData()
    }

    private fun bindViews() {
        btnBack = findViewById(R.id.btnPhysicalDetailBack)
        tvMemberName = findViewById(R.id.tvPhysicalDetailMemberName)
        tabHeight = findViewById(R.id.tabDetailHeight)
        tabWeight = findViewById(R.id.tabDetailWeight)
        tabBmi = findViewById(R.id.tabDetailBmi)
        chip7Days = findViewById(R.id.chipRange7Days)
        chip30Days = findViewById(R.id.chipRange30Days)
        chip3Months = findViewById(R.id.chipRange3Months)
        chipAll = findViewById(R.id.chipRangeAll)
        chipCustom = findViewById(R.id.chipRangeCustom)
        tvDateRangeLabel = findViewById(R.id.tvSelectedDateRangeLabel)
        tvStatLatest = findViewById(R.id.tvStatLatest)
        tvStatAverage = findViewById(R.id.tvStatAverage)
        tvStatChange = findViewById(R.id.tvStatChange)
        tvAxisLabel = findViewById(R.id.tvDetailAxisLabel)
        detailChartView = findViewById(R.id.detailPhysicalChartView)
        layoutBmiScale = findViewById(R.id.layoutDetailBmiScale)
        tvHistoryCount = findViewById(R.id.tvHistoryListCount)
        tvHistoryEmpty = findViewById(R.id.tvHistoryEmptyState)
        rvHistory = findViewById(R.id.rvPhysicalHistory)

        historyAdapter = PhysicalHistoryAdapter { item ->
            confirmDeleteMetric(item)
        }
        rvHistory.layoutManager = LinearLayoutManager(this)
        rvHistory.adapter = historyAdapter
    }

    private fun setupActions() {
        btnBack.setOnClickListener { finish() }

        tabHeight.setOnClickListener { switchTab(PhysicalTab.HEIGHT) }
        tabWeight.setOnClickListener { switchTab(PhysicalTab.WEIGHT) }
        tabBmi.setOnClickListener { switchTab(PhysicalTab.BMI) }

        chip7Days.setOnClickListener { applyPresetRange(DateRangeFilter.DAYS_7) }
        chip30Days.setOnClickListener { applyPresetRange(DateRangeFilter.DAYS_30) }
        chip3Months.setOnClickListener { applyPresetRange(DateRangeFilter.MONTHS_3) }
        chipAll.setOnClickListener { applyPresetRange(DateRangeFilter.ALL) }
        chipCustom.setOnClickListener { openCustomDateRangePicker() }
    }

    private fun switchTab(tab: PhysicalTab) {
        if (selectedTab == tab) return
        selectedTab = tab
        updateTabStyles()
        renderContent()
    }

    private fun updateTabStyles() {
        val selectedTextColor = ContextCompat.getColor(this, R.color.on_primary)
        val unselectedTextColor = ContextCompat.getColor(this, R.color.on_surface_variant)

        val tabs = listOf(
            tabHeight to PhysicalTab.HEIGHT,
            tabWeight to PhysicalTab.WEIGHT,
            tabBmi to PhysicalTab.BMI
        )
        tabs.forEach { (view, tab) ->
            if (tab == selectedTab) {
                view.setBackgroundResource(R.drawable.bg_tab_selected)
                view.setTextColor(selectedTextColor)
            } else {
                view.background = null
                view.setTextColor(unselectedTextColor)
            }
        }
        layoutBmiScale.visibility = if (selectedTab == PhysicalTab.BMI) View.VISIBLE else View.GONE
    }

    private fun applyPresetRange(range: DateRangeFilter) {
        selectedRange = range
        updateDateRangeLabel()
        renderContent()
    }

    private fun openCustomDateRangePicker() {
        val previousRange = selectedRange
        val now = Calendar.getInstance()
        val startCal = Calendar.getInstance().apply {
            customStartMs?.let { timeInMillis = it } ?: add(Calendar.DAY_OF_YEAR, -6)
        }

        val startDialog = DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                val pickedStart = Calendar.getInstance().apply {
                    set(year, month, dayOfMonth, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val endCal = Calendar.getInstance().apply {
                    customEndMs?.let { timeInMillis = it }
                    if (timeInMillis < pickedStart.timeInMillis) {
                        timeInMillis = now.timeInMillis
                    }
                }
                val endDialog = DatePickerDialog(
                    this,
                    { _, endYear, endMonth, endDay ->
                        val pickedEnd = Calendar.getInstance().apply {
                            set(endYear, endMonth, endDay, 23, 59, 59)
                            set(Calendar.MILLISECOND, 999)
                        }
                        customStartMs = pickedStart.timeInMillis
                        customEndMs = pickedEnd.timeInMillis
                        selectedRange = DateRangeFilter.CUSTOM
                        chipCustom.isChecked = true
                        updateDateRangeLabel()
                        renderContent()
                    },
                    endCal.get(Calendar.YEAR),
                    endCal.get(Calendar.MONTH),
                    endCal.get(Calendar.DAY_OF_MONTH)
                )
                endDialog.setTitle("Đến ngày")
                endDialog.datePicker.minDate = pickedStart.timeInMillis
                endDialog.datePicker.maxDate = System.currentTimeMillis()
                endDialog.setOnCancelListener { restorePreviousChip(previousRange) }
                endDialog.show()
            },
            startCal.get(Calendar.YEAR),
            startCal.get(Calendar.MONTH),
            startCal.get(Calendar.DAY_OF_MONTH)
        )
        startDialog.setTitle("Từ ngày")
        startDialog.datePicker.maxDate = System.currentTimeMillis()
        startDialog.setOnCancelListener { restorePreviousChip(previousRange) }
        startDialog.show()
    }

    private fun restorePreviousChip(previousRange: DateRangeFilter) {
        if (selectedRange == DateRangeFilter.CUSTOM && customStartMs != null && customEndMs != null) {
            chipCustom.isChecked = true
            return
        }
        when (previousRange) {
            DateRangeFilter.DAYS_7 -> chip7Days.isChecked = true
            DateRangeFilter.DAYS_30 -> chip30Days.isChecked = true
            DateRangeFilter.MONTHS_3 -> chip3Months.isChecked = true
            DateRangeFilter.ALL -> chipAll.isChecked = true
            DateRangeFilter.CUSTOM -> chipCustom.isChecked = true
        }
    }

    private fun resolveTimeBounds(): Pair<Long?, Long?> {
        if (selectedRange == DateRangeFilter.ALL) return null to null
        if (selectedRange == DateRangeFilter.CUSTOM) {
            return customStartMs to customEndMs
        }
        val endCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        val startCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            when (selectedRange) {
                DateRangeFilter.DAYS_7 -> add(Calendar.DAY_OF_YEAR, -6)
                DateRangeFilter.DAYS_30 -> add(Calendar.DAY_OF_YEAR, -29)
                DateRangeFilter.MONTHS_3 -> add(Calendar.MONTH, -3)
                else -> {}
            }
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }

    private fun updateDateRangeLabel() {
        val (startMs, endMs) = resolveTimeBounds()
        tvDateRangeLabel.text = if (startMs != null && endMs != null) {
            "${fullDateFormat.format(Date(startMs))} - ${fullDateFormat.format(Date(endMs))}"
        } else {
            "Toàn bộ lịch sử"
        }
    }

    private fun observeData() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    familyRepository.observeFamilyMembers(familyId),
                    healthMetricRepository.observeHealthMetrics(familyId, limitCount = 500L)
                ) { familyMembers, metrics ->
                    familyMembers to metrics
                }
                    .catch { error ->
                        if (isPermissionDenied(error)) {
                            Log.w("HealthPhysicalDetail", "PERMISSION_DENIED", error)
                            finish()
                            return@catch
                        }
                        Toast.makeText(
                            this@HealthPhysicalDetailActivity,
                            error.localizedMessage ?: "Không thể tải dữ liệu thể chất.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { (familyMembers, metrics) ->
                        members = familyMembers
                        allMetrics = metrics
                        renderContent()
                    }
            }
        }
    }

    private fun renderContent() {
        val member = members.firstOrNull { it.uid == targetMemberId }
        val memberName = member?.displayName ?: "Thành viên"
        tvMemberName.text = memberName

        val memberAllMetrics = allMetrics.filter { it.memberId == targetMemberId }
        val (startMs, endMs) = resolveTimeBounds()

        fun inRange(metric: HealthMetric): Boolean {
            if (startMs == null || endMs == null) return true
            val time = metric.recordedAt?.time ?: return false
            return time in startMs..endMs
        }

        val allHeightHistory = memberAllMetrics.filter {
            it.type.equals(HealthMetricRepository.TYPE_HEIGHT, ignoreCase = true)
        }
        val latestHeightFromHistory = allHeightHistory.firstOrNull()?.let { normalizeHeightCm(it.value1) } ?: 0.0
        val currentHeightCm = normalizeHeightCm(member?.healthProfile?.heightCm ?: 0.0)
            .takeIf { it > 0.0 }
            ?: latestHeightFromHistory
        val heightM = currentHeightCm / 100.0

        when (selectedTab) {
            PhysicalTab.HEIGHT -> {
                tvAxisLabel.text = "Chiều cao (cm)"
                val filteredDesc = allHeightHistory.filter(::inRange)
                if (filteredDesc.isNotEmpty()) {
                    val chronological = filteredDesc.reversed()
                    val values = chronological.map { normalizeHeightCm(it.value1) }
                    val xLabels = buildPhysicalChartLabels(chronological)
                    val chartPoints = values.mapIndexed { index, v ->
                        HealthPhysicalChartView.ChartPoint(v.toFloat(), xLabels[index])
                    }
                    detailChartView.setChartData(
                        newPoints = chartPoints,
                        safeRange = null,
                        reference = values.last().toFloat(),
                        useDecimals = true
                    )
                    updateStats(values, "cm", isDecimal = true)

                    val items = filteredDesc.mapIndexed { index, metric ->
                        val cur = normalizeHeightCm(metric.value1)
                        val prev = filteredDesc.getOrNull(index + 1)?.let { normalizeHeightCm(it.value1) }
                        val (badge, isNeg) = formatDeltaBadge(cur, prev, "cm")
                        HistoryItem(
                            metricId = metric.id,
                            valueText = "${formatOneDecimal(cur)} cm",
                            badgeText = badge,
                            isNegativeDelta = isNeg,
                            timestampText = formatTimestamp(metric.recordedAt),
                            canDelete = isAdmin || metric.memberId == currentUid
                        )
                    }
                    updateHistoryList(items, "Chưa có lần đo chiều cao nào trong khoảng thời gian này.")
                } else if (allHeightHistory.isEmpty() && currentHeightCm > 0.0 && selectedRange == DateRangeFilter.ALL) {
                    val hStr = formatOneDecimal(currentHeightCm)
                    detailChartView.setChartData(
                        newPoints = listOf(HealthPhysicalChartView.ChartPoint(currentHeightCm.toFloat(), "Hiện tại")),
                        safeRange = null,
                        reference = currentHeightCm.toFloat(),
                        useDecimals = currentHeightCm % 1.0 != 0.0
                    )
                    tvStatLatest.text = "$hStr cm"
                    tvStatAverage.text = "$hStr cm"
                    tvStatChange.text = "Ổn định"
                    val fallbackItem = HistoryItem(
                        metricId = "",
                        valueText = "$hStr cm",
                        badgeText = "Hồ sơ",
                        isNegativeDelta = false,
                        timestampText = "Cập nhật từ Hồ sơ y tế",
                        canDelete = false
                    )
                    updateHistoryList(listOf(fallbackItem), "")
                } else {
                    showEmptyTabState("Chưa có dữ liệu chiều cao cho $memberName")
                }
            }

            PhysicalTab.WEIGHT -> {
                tvAxisLabel.text = "Cân nặng (kg)"
                val filteredDesc = memberAllMetrics
                    .filter { it.type == HealthMetric.TYPE_WEIGHT && inRange(it) }
                if (filteredDesc.isEmpty()) {
                    showEmptyTabState("Chưa có dữ liệu cân nặng cho $memberName")
                } else {
                    val chronological = filteredDesc.reversed()
                    val values = chronological.map { it.value1 }
                    val xLabels = buildPhysicalChartLabels(chronological)
                    val chartPoints = values.mapIndexed { index, v ->
                        HealthPhysicalChartView.ChartPoint(v.toFloat(), xLabels[index])
                    }
                    val safeWeightRange = if (currentHeightCm > 0.0) {
                        (18.5 * heightM * heightM).toFloat()..(24.9 * heightM * heightM).toFloat()
                    } else null
                    val refWeight = if (currentHeightCm > 0.0) (21.7 * heightM * heightM).toFloat() else null

                    detailChartView.setChartData(
                        newPoints = chartPoints,
                        safeRange = safeWeightRange,
                        reference = refWeight,
                        useDecimals = true
                    )
                    updateStats(values, "kg", isDecimal = true)

                    val items = filteredDesc.mapIndexed { index, metric ->
                        val prev = filteredDesc.getOrNull(index + 1)?.value1
                        val (badge, isNeg) = formatDeltaBadge(metric.value1, prev, "kg")
                        HistoryItem(
                            metricId = metric.id,
                            valueText = String.format(Locale.US, "%.1f kg", metric.value1),
                            badgeText = badge,
                            isNegativeDelta = isNeg,
                            timestampText = formatTimestamp(metric.recordedAt),
                            canDelete = isAdmin || metric.memberId == currentUid
                        )
                    }
                    updateHistoryList(items, "Chưa có lần đo cân nặng nào trong khoảng thời gian này.")
                }
            }

            PhysicalTab.BMI -> {
                tvAxisLabel.text = "Chỉ số BMI"
                val filteredDesc = memberAllMetrics
                    .filter { it.type == HealthMetric.TYPE_WEIGHT && inRange(it) }
                if (currentHeightCm <= 0.0) {
                    showEmptyTabState("Chưa có chiều cao của $memberName để tính BMI")
                } else if (filteredDesc.isEmpty()) {
                    showEmptyTabState("Chưa có dữ liệu cân nặng cho $memberName")
                } else {
                    val chronological = filteredDesc.reversed()
                    val bmiValuesChrono = chronological.map { metric ->
                        val raw = metric.value1 / (heightM * heightM)
                        (raw * 10.0).roundToInt() / 10.0
                    }
                    val xLabels = buildPhysicalChartLabels(chronological)
                    val chartPoints = bmiValuesChrono.mapIndexed { index, bmi ->
                        HealthPhysicalChartView.ChartPoint(bmi.toFloat(), xLabels[index])
                    }
                    detailChartView.setChartData(
                        newPoints = chartPoints,
                        safeRange = 18.5f..24.9f,
                        reference = 21.7f,
                        useDecimals = true
                    )
                    updateStats(bmiValuesChrono, "", isDecimal = true)

                    val bmiValuesDesc = bmiValuesChrono.reversed()
                    val items = filteredDesc.mapIndexed { index, metric ->
                        val curBmi = bmiValuesDesc[index]
                        val prevBmi = bmiValuesDesc.getOrNull(index + 1)
                        val (badge, isNeg) = formatDeltaBadge(curBmi, prevBmi, "")
                        HistoryItem(
                            metricId = metric.id,
                            valueText = String.format(Locale.US, "%.1f BMI", curBmi),
                            badgeText = badge,
                            isNegativeDelta = isNeg,
                            timestampText = formatTimestamp(metric.recordedAt),
                            canDelete = isAdmin || metric.memberId == currentUid
                        )
                    }
                    updateHistoryList(items, "Chưa có dữ liệu BMI trong khoảng thời gian này.")
                }
            }
        }
    }

    private fun showEmptyTabState(chartMessage: String) {
        detailChartView.showEmptyState(chartMessage)
        tvStatLatest.text = "--"
        tvStatAverage.text = "--"
        tvStatChange.text = "--"
        updateHistoryList(emptyList(), "Chưa có lần đo nào trong khoảng thời gian này.")
    }

    private fun updateStats(values: List<Double>, unit: String, isDecimal: Boolean) {
        if (values.isEmpty()) {
            tvStatLatest.text = "--"
            tvStatAverage.text = "--"
            tvStatChange.text = "--"
            return
        }
        val suffix = if (unit.isNotBlank()) " $unit" else ""
        val latest = values.last()
        val avg = values.average()
        tvStatLatest.text = formatStatNumber(latest, isDecimal) + suffix
        tvStatAverage.text = formatStatNumber(avg, isDecimal) + suffix

        if (values.size < 2) {
            tvStatChange.text = "Ổn định"
        } else {
            val diff = values.last() - values.first()
            if (abs(diff) < 0.05) {
                tvStatChange.text = "Ổn định"
            } else {
                val sign = if (diff > 0) "+" else ""
                tvStatChange.text = sign + String.format(Locale.US, "%.1f", diff) + suffix
            }
        }
    }

    private fun formatStatNumber(value: Double, isDecimal: Boolean): String {
        return if (isDecimal) {
            String.format(Locale.US, "%.1f", value)
        } else {
            value.roundToInt().toString()
        }
    }

    private fun formatDeltaBadge(current: Double, previous: Double?, unit: String): Pair<String, Boolean> {
        if (previous == null) return "Lần đầu" to false
        val diff = current - previous
        if (abs(diff) < 0.05) return "Ổn định" to false
        val suffix = if (unit.isNotBlank()) " $unit" else ""
        val sign = if (diff > 0) "+" else ""
        return (sign + String.format(Locale.US, "%.1f", diff) + suffix) to (diff < 0)
    }

    private fun updateHistoryList(items: List<HistoryItem>, emptyMessage: String) {
        tvHistoryCount.text = "(${items.size} lần)"
        historyAdapter.submitList(items)
        if (items.isEmpty()) {
            rvHistory.visibility = View.GONE
            tvHistoryEmpty.visibility = View.VISIBLE
            tvHistoryEmpty.text = emptyMessage
        } else {
            rvHistory.visibility = View.VISIBLE
            tvHistoryEmpty.visibility = View.GONE
        }
    }

    private fun confirmDeleteMetric(item: HistoryItem) {
        if (item.metricId.isBlank() || isDeleting) return
        val message = if (selectedTab == PhysicalTab.BMI) {
            "Xóa lần đo cân nặng này sẽ cập nhật lại lịch sử BMI. Bạn có chắc muốn xóa?"
        } else {
            "Bạn có chắc muốn xóa lần đo này không?"
        }

        AlertDialog.Builder(this)
            .setTitle("Xóa lần đo")
            .setMessage(message)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Xóa") { _, _ ->
                performDeleteMetric(item.metricId)
            }
            .show()
    }

    private fun performDeleteMetric(metricId: String) {
        isDeleting = true
        lifecycleScope.launch {
            val result = healthMetricRepository.deleteHealthMetric(familyId, metricId)
            isDeleting = false
            result.onSuccess {
                Toast.makeText(
                    this@HealthPhysicalDetailActivity,
                    "Đã xóa lần đo.",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure { err ->
                Toast.makeText(
                    this@HealthPhysicalDetailActivity,
                    err.localizedMessage ?: "Không thể xóa lần đo.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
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

    private fun formatTimestamp(date: Date?): String {
        return if (date != null) timestampFormat.format(date) else "Chưa rõ thời gian"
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

    private class PhysicalHistoryAdapter(
        private val onDeleteClick: (HistoryItem) -> Unit
    ) : RecyclerView.Adapter<PhysicalHistoryAdapter.ViewHolder>() {

        private var items: List<HistoryItem> = emptyList()

        fun submitList(newItems: List<HistoryItem>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_health_physical_history, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(items[position], onDeleteClick)
        }

        override fun getItemCount(): Int = items.size

        class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tvValue: TextView = itemView.findViewById(R.id.tvHistoryValue)
            private val tvBadge: TextView = itemView.findViewById(R.id.tvHistoryBadge)
            private val tvTimestamp: TextView = itemView.findViewById(R.id.tvHistoryTimestamp)
            private val btnDelete: ImageButton = itemView.findViewById(R.id.btnDeleteMetricItem)

            fun bind(item: HistoryItem, onDeleteClick: (HistoryItem) -> Unit) {
                tvValue.text = item.valueText
                tvBadge.text = item.badgeText
                tvTimestamp.text = item.timestampText

                val (badgeBgColor, badgeTextColor) = resolveBadgeColors(item)
                tvBadge.setBackgroundResource(R.drawable.bg_pill_badge_base)
                ViewCompat.setBackgroundTintList(tvBadge, ColorStateList.valueOf(badgeBgColor))
                tvBadge.setTextColor(badgeTextColor)

                if (item.canDelete && item.metricId.isNotBlank()) {
                    btnDelete.visibility = View.VISIBLE
                    btnDelete.setOnClickListener { onDeleteClick(item) }
                } else {
                    btnDelete.visibility = View.GONE
                    btnDelete.setOnClickListener(null)
                }
            }

            private fun resolveBadgeColors(item: HistoryItem): Pair<Int, Int> {
                val text = item.badgeText.trim()
                return when {
                    item.isNegativeDelta ||
                        text.startsWith("-") ||
                        text.equals("Thiếu cân", ignoreCase = true) ||
                        text.equals("Thừa cân", ignoreCase = true) -> {
                        0xFFFEE2E2.toInt() to 0xFFB91C1C.toInt()
                    }
                    text.startsWith("+") ||
                        text.equals("Bình thường", ignoreCase = true) -> {
                        0xFFDCFCE7.toInt() to 0xFF00614F.toInt()
                    }
                    else -> {
                        0xFFF1F5F9.toInt() to 0xFF475569.toInt()
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_FAMILY_ID = "extra_family_id"
        const val EXTRA_MEMBER_ID = "extra_member_id"
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
    }
}
