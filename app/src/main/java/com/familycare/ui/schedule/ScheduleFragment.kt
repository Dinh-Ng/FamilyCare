package com.familycare.ui.schedule

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.FamilyJournal
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.Medication
import com.familycare.data.model.MedicationLog
import com.familycare.data.model.User
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.JournalRepository
import com.familycare.data.repository.MedicationRepository
import com.familycare.notification.MedicationAlarmScheduler
import com.familycare.reminder.ReminderDialogFragment
import com.familycare.ui.home.MedicationDetailBottomSheet
import com.familycare.util.MedicationDoseItem
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ScheduleFragment : Fragment() {

    private val familyRepository by lazy { FamilyRepository() }
    private val medicationRepository by lazy { MedicationRepository() }
    private val journalRepository by lazy { JournalRepository() }
    private lateinit var sessionManager: SessionManager

    private var selectedDateObj: Date = Date()
    private var selectedDate: String = MedicationUiHelper.todayDateString()
    private var selectedMemberFilterId: String? = null
    private var isAdmin: Boolean = false
    private var currentUid: String = ""
    private var familyId: String = ""

    private var members: List<FamilyMember> = emptyList()
    private var progressAnimator: ValueAnimator? = null
    private var scheduleJob: Job? = null
    private var latestDoseItems: List<MedicationDoseItem> = emptyList()
    private var lastTodayDate: String = MedicationUiHelper.todayDateString()
    private val selectedDateFlow = MutableStateFlow(MedicationUiHelper.todayDateString())
    private val selectedMemberFilterFlow = MutableStateFlow<String?>(null)
    private var dayItems: List<ScheduleDayItem> = emptyList()

    private lateinit var tvMonthYear: TextView
    private lateinit var tvDayHeader: TextView
    private lateinit var btnSelectMonth: View
    private lateinit var tvMonthFilter: TextView
    private lateinit var rvScheduleDays: RecyclerView
    private lateinit var dayLayoutManager: LinearLayoutManager
    private lateinit var dayAdapter: ScheduleDayAdapter
    private lateinit var memberFilterScroll: HorizontalScrollView
    private lateinit var memberFilterContainer: LinearLayout
    private lateinit var tvProgressTitle: TextView
    private lateinit var tvProgressCount: TextView
    private lateinit var tvProgressPercent: TextView
    private lateinit var progressRingView: ScheduleProgressRingView
    private lateinit var progressSegments: LinearLayout
    private lateinit var tvEventCount: TextView
    private lateinit var detailsContainer: LinearLayout
    private lateinit var tvScheduleEmpty: TextView
    private lateinit var btnAddJournal: View
    private lateinit var tvJournalEmpty: TextView
    private lateinit var rvFamilyJournals: RecyclerView
    private lateinit var journalAdapter: FamilyJournalAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_schedule, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())
        familyId = sessionManager.getFamilyId().orEmpty()
        currentUid = sessionManager.getUid().orEmpty()
        isAdmin = SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN
        if (!isAdmin) {
            selectedMemberFilterId = currentUid
        }
        selectedMemberFilterFlow.value = if (isAdmin) selectedMemberFilterId else currentUid
        selectedDateFlow.value = selectedDate

        tvMonthYear = view.findViewById(R.id.tvScheduleMonthYear)
        tvDayHeader = view.findViewById(R.id.tvScheduleDayHeader)
        btnSelectMonth = view.findViewById(R.id.btnSelectMonth)
        tvMonthFilter = view.findViewById(R.id.tvScheduleMonthFilter)
        rvScheduleDays = view.findViewById(R.id.rvScheduleDays)
        memberFilterScroll = view.findViewById(R.id.scheduleMemberFilterScroll)
        memberFilterContainer = view.findViewById(R.id.scheduleMemberFilterContainer)
        tvProgressTitle = view.findViewById(R.id.tvScheduleProgressTitle)
        tvProgressCount = view.findViewById(R.id.tvScheduleProgressCount)
        tvProgressPercent = view.findViewById(R.id.tvScheduleProgressPercent)
        progressRingView = view.findViewById(R.id.scheduleProgressRing)
        progressSegments = view.findViewById(R.id.scheduleProgressSegments)
        tvEventCount = view.findViewById(R.id.tvScheduleEventCount)
        detailsContainer = view.findViewById(R.id.scheduleDetailsContainer)
        tvScheduleEmpty = view.findViewById(R.id.tvScheduleEmpty)
        btnAddJournal = view.findViewById(R.id.btnAddJournal)
        tvJournalEmpty = view.findViewById(R.id.tvJournalEmpty)
        rvFamilyJournals = view.findViewById(R.id.rvFamilyJournals)

        view.findViewById<View>(R.id.btnAddReminder).setOnClickListener {
            val preselectedMemberId = if (isAdmin) {
                selectedMemberFilterId?.takeIf { it.isNotBlank() }
            } else {
                currentUid.takeIf { it.isNotBlank() }
            }
            ReminderDialogFragment.newInstance(preselectedMemberId = preselectedMemberId)
                .show(parentFragmentManager, ReminderDialogFragment.TAG)
        }
        btnSelectMonth.setOnClickListener {
            showMonthPickerBottomSheet()
        }
        btnAddJournal.setOnClickListener {
            showAddJournalBottomSheet()
        }

        if (!isAdmin) {
            memberFilterScroll.visibility = View.GONE
        }

        setupScheduleDayStrip()
        setupJournalList()
        updateDateHeaderAndLabels()
        observeMembersIfAdmin()
        observeScheduleStream()
        observeJournalStream()
    }

    override fun onResume() {
        super.onResume()
        familyId = sessionManager.getFamilyId().orEmpty()
        currentUid = sessionManager.getUid().orEmpty()
        val todayStr = MedicationUiHelper.todayDateString()
        if (selectedDate == lastTodayDate && todayStr != lastTodayDate) {
            lastTodayDate = todayStr
            selectDate(Date(), todayStr, scrollToCenter = true)
        } else {
            lastTodayDate = todayStr
            updateDateHeaderAndLabels()
        }
        renderDoseItems(latestDoseItems)
        if (scheduleJob?.isActive != true) {
            observeScheduleStream()
        }
    }

    override fun onDestroyView() {
        progressAnimator?.cancel()
        progressAnimator = null
        super.onDestroyView()
    }

    private fun setupScheduleDayStrip() {
        dayLayoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        dayAdapter = ScheduleDayAdapter(selectedDate) { item ->
            selectDate(item.dateObj, item.dateStr, scrollToCenter = false)
        }
        rvScheduleDays.layoutManager = dayLayoutManager
        rvScheduleDays.adapter = dayAdapter
        val cal = Calendar.getInstance().apply { time = selectedDateObj }
        dayItems = buildMonthDays(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        dayAdapter.submitList(dayItems, selectedDate)
        scrollToDate(selectedDate)
    }

    private fun selectDate(dateObj: Date, dateStr: String, scrollToCenter: Boolean) {
        if (!isAdded || view == null) return
        val normalized = normalizeDate(dateObj)
        selectedDateObj = normalized
        selectedDate = dateStr
        selectedDateFlow.value = dateStr

        if (dayItems.none { it.dateStr == dateStr }) {
            val cal = Calendar.getInstance().apply { time = normalized }
            dayItems = buildMonthDays(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
            dayAdapter.submitList(dayItems, dateStr)
        } else {
            dayAdapter.updateSelectedDate(dateStr)
        }

        updateDateHeaderAndLabels()
        if (scrollToCenter) {
            scrollToDate(dateStr)
        }
    }

    private fun scrollToDate(dateStr: String) {
        val index = dayItems.indexOfFirst { it.dateStr == dateStr }
        if (index < 0) return
        rvScheduleDays.post {
            if (!isAdded || view == null) return@post
            val availableWidth = rvScheduleDays.width - rvScheduleDays.paddingStart - rvScheduleDays.paddingEnd
            val itemWidth = if (availableWidth > 0) {
                (availableWidth / 7).coerceAtLeast(dpToPx(46))
            } else {
                dpToPx(48)
            }
            val centerOffset = ((availableWidth - itemWidth) / 2).coerceAtLeast(0)
            dayLayoutManager.scrollToPositionWithOffset(index, centerOffset)
        }
    }

    private fun updateDateHeaderAndLabels() {
        val todayStr = MedicationUiHelper.todayDateString()
        val isToday = selectedDate == todayStr
        tvMonthYear.text = MedicationUiHelper.formatMonthYear(selectedDateObj)
        tvDayHeader.text = MedicationUiHelper.formatDayHeader(
            selectedDateObj,
            isToday = isToday
        )
        tvProgressTitle.text = if (isToday) {
            "TIẾN ĐỘ HÔM NAY"
        } else {
            val shortDateFormat = SimpleDateFormat("dd/MM", Locale.US)
            "TIẾN ĐỘ NGÀY ${shortDateFormat.format(selectedDateObj)}"
        }

        val todayCal = Calendar.getInstance()
        val selectedCal = Calendar.getInstance().apply { time = selectedDateObj }
        val isCurrentMonth = selectedCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) &&
            selectedCal.get(Calendar.MONTH) == todayCal.get(Calendar.MONTH)
        tvMonthFilter.text = if (isCurrentMonth) {
            "Tháng này"
        } else {
            String.format(
                Locale.US,
                "Tháng %02d/%d",
                selectedCal.get(Calendar.MONTH) + 1,
                selectedCal.get(Calendar.YEAR)
            )
        }
    }

    private fun showMonthPickerBottomSheet() {
        if (!isAdded || view == null) return
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val sheetView = layoutInflater.inflate(R.layout.dialog_select_month, null)
        dialog.setContentView(sheetView)

        val btnClose = sheetView.findViewById<View>(R.id.btnCloseMonthPicker)
        val btnPrevYear = sheetView.findViewById<View>(R.id.btnPrevYear)
        val btnNextYear = sheetView.findViewById<View>(R.id.btnNextYear)
        val tvPickerYear = sheetView.findViewById<TextView>(R.id.tvPickerYear)
        val gridMonths = sheetView.findViewById<GridLayout>(R.id.gridMonths)
        val btnJumpToToday = sheetView.findViewById<View>(R.id.btnJumpToToday)

        val selectedCal = Calendar.getInstance().apply { time = selectedDateObj }
        val selectedYear = selectedCal.get(Calendar.YEAR)
        val selectedMonth = selectedCal.get(Calendar.MONTH)

        val todayCal = Calendar.getInstance()
        val todayYear = todayCal.get(Calendar.YEAR)
        val todayMonth = todayCal.get(Calendar.MONTH)

        var pickerYear = selectedYear
        val cellHeight = dpToPx(46)
        val cellMargin = dpToPx(4)

        fun renderYearAndMonths() {
            tvPickerYear.text = pickerYear.toString()
            gridMonths.removeAllViews()
            for (monthIndex in 0..11) {
                val isSelectedMonth = pickerYear == selectedYear && monthIndex == selectedMonth
                val isRealCurrentMonth = pickerYear == todayYear && monthIndex == todayMonth

                val monthView = TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_FamilyCare_LabelLarge)
                    gravity = Gravity.CENTER
                    text = "Tháng ${monthIndex + 1}"
                    isClickable = true
                    isFocusable = true
                    layoutParams = GridLayout.LayoutParams(
                        GridLayout.spec(monthIndex / 3),
                        GridLayout.spec(monthIndex % 3, 1f)
                    ).apply {
                        width = 0
                        height = cellHeight
                        setMargins(cellMargin, cellMargin, cellMargin, cellMargin)
                    }
                    when {
                        isSelectedMonth -> {
                            setBackgroundResource(R.drawable.bg_teal_pill)
                            setTextColor(ContextCompat.getColor(ctx, R.color.white))
                        }
                        isRealCurrentMonth -> {
                            setBackgroundResource(R.drawable.bg_pill_mint_light)
                            setTextColor(ContextCompat.getColor(ctx, R.color.primary))
                        }
                        else -> {
                            setBackgroundResource(R.drawable.bg_btn_cancel_pill)
                            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
                        }
                    }
                    setOnClickListener {
                        applyMonthSelection(pickerYear, monthIndex)
                        dialog.dismiss()
                    }
                }
                gridMonths.addView(monthView)
            }
        }

        renderYearAndMonths()

        btnPrevYear.setOnClickListener {
            pickerYear -= 1
            renderYearAndMonths()
        }
        btnNextYear.setOnClickListener {
            pickerYear += 1
            renderYearAndMonths()
        }
        btnClose.setOnClickListener {
            dialog.dismiss()
        }
        btnJumpToToday.setOnClickListener {
            val today = normalizeDate(Date())
            selectDate(today, MedicationUiHelper.formatDate(today), scrollToCenter = true)
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun applyMonthSelection(year: Int, month: Int) {
        val todayCal = Calendar.getInstance()
        val targetDate = if (year == todayCal.get(Calendar.YEAR) && month == todayCal.get(Calendar.MONTH)) {
            normalizeDate(todayCal.time)
        } else {
            val currentDay = Calendar.getInstance().apply { time = selectedDateObj }.get(Calendar.DAY_OF_MONTH)
            val targetCal = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val maxDay = targetCal.getActualMaximum(Calendar.DAY_OF_MONTH)
            targetCal.set(Calendar.DAY_OF_MONTH, currentDay.coerceAtMost(maxDay))
            targetCal.time
        }
        selectDate(targetDate, MedicationUiHelper.formatDate(targetDate), scrollToCenter = true)
    }

    private fun buildMonthDays(year: Int, month: Int): List<ScheduleDayItem> {
        val todayStr = MedicationUiHelper.todayDateString()
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val totalDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val items = ArrayList<ScheduleDayItem>(totalDays)
        for (day in 1..totalDays) {
            cal.set(Calendar.DAY_OF_MONTH, day)
            val dateObj = cal.time
            val dateStr = MedicationUiHelper.formatDate(dateObj)
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            items.add(
                ScheduleDayItem(
                    dateStr = dateStr,
                    dateObj = dateObj,
                    dayOfWeekLabel = dayLabelForCalendarDay(dayOfWeek),
                    dayNumberText = day.toString(),
                    isToday = dateStr == todayStr,
                    isSunday = dayOfWeek == Calendar.SUNDAY
                )
            )
        }
        return items
    }

    private fun normalizeDate(date: Date): Date {
        return Calendar.getInstance().apply {
            time = date
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
    }

    private fun dayLabelForCalendarDay(dayOfWeek: Int): String {
        return when (dayOfWeek) {
            Calendar.MONDAY -> "T2"
            Calendar.TUESDAY -> "T3"
            Calendar.WEDNESDAY -> "T4"
            Calendar.THURSDAY -> "T5"
            Calendar.FRIDAY -> "T6"
            Calendar.SATURDAY -> "T7"
            else -> "CN"
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).roundToInt()
    }

    private fun observeMembersIfAdmin() {
        if (!isAdmin || familyId.isBlank()) return

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                familyRepository.observeFamilyMembers(familyId)
                    .catch { error ->
                        if (isPermissionDenied(error)) {
                            Log.w("ScheduleFragment", "Members stream PERMISSION_DENIED", error)
                            (activity as? HomeActivity)?.handleMemberRemovedFromFamily()
                            return@catch
                        }
                        if (!isAdded || view == null) return@catch
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải danh sách thành viên.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { list ->
                        members = list
                        renderMemberFilterBar()
                    }
            }
        }
    }

    private fun renderMemberFilterBar() {
        if (!isAdded || view == null) return
        val ctx = requireContext()
        memberFilterContainer.removeAllViews()

        val itemWidth = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            72f,
            resources.displayMetrics
        ).roundToInt()
        val avatarSize = resources.getDimensionPixelSize(R.dimen.avatar_size_64dp)
        val innerSize = resources.getDimensionPixelSize(R.dimen.container_size_52dp)
        val iconSize = resources.getDimensionPixelSize(R.dimen.icon_size_28dp)
        val itemGap = resources.getDimensionPixelSize(R.dimen.card_gap)
        val topMargin = resources.getDimensionPixelSize(R.dimen.space_6dp)

        fun addFilterChip(
            label: String,
            isSelected: Boolean,
            avatarRes: Int?,
            isLast: Boolean,
            onClick: () -> Unit
        ) {
            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    itemWidth,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (!isLast) {
                        this.marginEnd = itemGap
                    }
                }
                setOnClickListener { onClick() }
            }

            val ring = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
                if (isSelected) {
                    setBackgroundResource(R.drawable.bg_teal_circle_border)
                }
            }

            if (avatarRes == null) {
                val inner = FrameLayout(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(innerSize, innerSize, Gravity.CENTER)
                    setBackgroundResource(R.drawable.bg_circle_icon)
                }
                val icon = ImageView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
                    setImageResource(R.drawable.ic_family_group)
                    setColorFilter(ContextCompat.getColor(ctx, R.color.primary))
                }
                inner.addView(icon)
                ring.addView(inner)
            } else {
                val avatar = ShapeableImageView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(innerSize, innerSize, Gravity.CENTER)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageResource(avatarRes)
                    shapeAppearanceModel = ShapeAppearanceModel.builder()
                        .setAllCornerSizes(ShapeAppearanceModel.PILL)
                        .build()
                }
                ring.addView(avatar)
            }

            val textView = TextView(ctx).apply {
                setTextAppearance(R.style.TextAppearance_FamilyCare_LabelMedium)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    this.topMargin = topMargin
                }
                gravity = Gravity.CENTER
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                text = if (isSelected) "• $label" else label
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (isSelected) R.color.primary else R.color.on_surface_variant
                    )
                )
            }

            container.addView(ring)
            container.addView(textView)
            memberFilterContainer.addView(container)
        }

        addFilterChip(
            label = "Cả nhà",
            isSelected = selectedMemberFilterId == null,
            avatarRes = null,
            isLast = members.isEmpty()
        ) {
            if (selectedMemberFilterId != null) {
                selectedMemberFilterId = null
                renderMemberFilterBar()
                selectedMemberFilterFlow.value = null
            }
        }

        members.forEachIndexed { index, member ->
            addFilterChip(
                label = member.displayName,
                isSelected = selectedMemberFilterId == member.uid,
                avatarRes = MedicationUiHelper.resolveMemberAvatar(member),
                isLast = index == members.lastIndex
            ) {
                if (selectedMemberFilterId != member.uid) {
                    selectedMemberFilterId = member.uid
                    renderMemberFilterBar()
                    selectedMemberFilterFlow.value = member.uid
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private fun observeScheduleStream() {
        if (familyId.isBlank()) {
            scheduleJob?.cancel()
            scheduleJob = null
            renderDoseItems(emptyList())
            return
        }

        scheduleJob?.cancel()
        scheduleJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var isInitialDateEmission = true
                combine(
                    selectedDateFlow.debounce {
                        if (isInitialDateEmission) {
                            isInitialDateEmission = false
                            0L
                        } else {
                            150L
                        }
                    },
                    selectedMemberFilterFlow
                ) { date, member ->
                    date to member
                }
                    .flatMapLatest { (date, memberFilter) ->
                        val effectiveFilter = if (isAdmin) memberFilter else currentUid
                        combine(
                            medicationRepository.observeActiveMedications(familyId, effectiveFilter),
                            medicationRepository.observeMedicationLogsByDate(familyId, date, effectiveFilter)
                        ) { meds, logs ->
                            MedicationUiHelper.buildDoseItems(meds, logs, date)
                        }
                    }
                    .catch { error ->
                        if (!isAdmin && isPermissionDenied(error)) {
                            Log.w("ScheduleFragment", "Schedule stream PERMISSION_DENIED", error)
                            (activity as? HomeActivity)?.handleMemberRemovedFromFamily()
                            return@catch
                        }
                        if (!isAdded || view == null) return@catch
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải lịch uống thuốc.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { doseItems ->
                        latestDoseItems = doseItems
                        if (!isAdded || view == null) return@collect
                        renderDoseItems(doseItems)
                    }
            }
        }
    }

    private fun renderDoseItems(items: List<MedicationDoseItem>) {
        val total = items.size
        val takenCount = items.count { it.isTaken }

        tvProgressCount.text = "$takenCount/$total"
        tvEventCount.text = "$total sự kiện"
        animateProgressRing(takenCount, total)
        renderProgressSegments(takenCount, total)

        detailsContainer.removeAllViews()
        if (items.isEmpty()) {
            tvScheduleEmpty.visibility = View.VISIBLE
            return
        }
        tvScheduleEmpty.visibility = View.GONE

        val grouped = items.groupBy { MedicationUiHelper.timeGroupIndex(it.scheduledTime) }
        val groupHeaders = mapOf(
            0 to Pair("BUỔI SÁNG (TRƯỚC 11:00)", R.drawable.ic_sunrise),
            1 to Pair("BUỔI TRƯA & CHIỀU (11:00 - 17:59)", R.drawable.ic_sun),
            2 to Pair("BUỔI TỐI (TỪ 18:00)", R.drawable.ic_moon)
        )

        val inflater = LayoutInflater.from(requireContext())
        for (groupIdx in listOf(0, 1, 2)) {
            val groupItems = grouped[groupIdx].orEmpty()
            if (groupItems.isEmpty()) continue

            val headerInfo = groupHeaders[groupIdx]!!
            detailsContainer.addView(buildGroupHeader(headerInfo.first, headerInfo.second))

            for (item in groupItems) {
                val card = inflater.inflate(R.layout.item_schedule_dose_card, detailsContainer, false)
                bindDoseCard(card, item)
                detailsContainer.addView(card)
            }
        }
    }

    private fun animateProgressRing(takenCount: Int, total: Int) {
        progressAnimator?.cancel()
        progressAnimator = null

        val targetProgress = if (total <= 0 || takenCount <= 0) {
            0f
        } else {
            ((takenCount.toFloat() / total.toFloat()) * 100f).coerceIn(0f, 100f)
        }
        val targetPercent = if (total <= 0 || takenCount <= 0) {
            0
        } else {
            ((takenCount * 100) / total).coerceIn(0, 100)
        }
        val startProgress = progressRingView.getCurrentProgress()

        if (startProgress == targetProgress) {
            progressRingView.setProgressValue(targetProgress)
            tvProgressPercent.text = "$targetPercent%"
            return
        }

        progressAnimator = ValueAnimator.ofFloat(startProgress, targetProgress).apply {
            duration = 400L
            interpolator = DecelerateInterpolator()
            var cancelled = false
            addUpdateListener { animator ->
                val animatedValue = animator.animatedValue as Float
                progressRingView.setProgressValue(animatedValue)
                tvProgressPercent.text = "${animatedValue.roundToInt().coerceIn(0, 100)}%"
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) {
                        progressRingView.setProgressValue(targetProgress)
                        tvProgressPercent.text = "$targetPercent%"
                    }
                    if (progressAnimator === animation) {
                        progressAnimator = null
                    }
                }
            })
            start()
        }
    }

    private fun renderProgressSegments(taken: Int, total: Int) {
        val segmentCount = progressSegments.childCount
        val filledSegments = if (total == 0) 0 else ((taken.toFloat() / total) * segmentCount).toInt()
        for (i in 0 until segmentCount) {
            progressSegments.getChildAt(i).setBackgroundResource(
                if (i < filledSegments) R.drawable.bg_teal_pill else R.drawable.bg_gray_badge
            )
        }
    }

    private fun buildGroupHeader(title: String, iconRes: Int): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = resources.getDimensionPixelSize(R.dimen.space_xs)
                bottomMargin = resources.getDimensionPixelSize(R.dimen.space_sm)
            }
        }
        val iconSize = resources.getDimensionPixelSize(R.dimen.icon_size_sm)
        val icon = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                marginEnd = resources.getDimensionPixelSize(R.dimen.space_xs)
            }
            setImageResource(iconRes)
            setColorFilter(ContextCompat.getColor(ctx, R.color.primary))
        }
        val tv = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_LabelMedium)
            text = title
            setTextColor(ContextCompat.getColor(ctx, R.color.primary))
        }
        row.addView(icon)
        row.addView(tv)
        return row
    }

    private fun bindDoseCard(card: View, item: MedicationDoseItem) {
        val ctx = requireContext()
        val med = item.medication

        val root = card.findViewById<View>(R.id.cardScheduleDoseRoot)
        val tvTitle = card.findViewById<TextView>(R.id.tvDoseTitle)
        val tvTime = card.findViewById<TextView>(R.id.tvDoseTimeBadge)
        val tvSubtitle = card.findViewById<TextView>(R.id.tvDoseSubtitle)
        val btnStatus = card.findViewById<FrameLayout>(R.id.btnDoseStatusAction)
        val ivStatus = card.findViewById<ImageView>(R.id.ivDoseStatusIcon)
        val btnDelete = card.findViewById<ImageView>(R.id.btnDeleteMedication)

        val prefix = if (med.memberName.isNotBlank()) "${med.memberName} • " else ""
        tvTitle.text = "$prefix${med.name}"
        tvTime.text = item.scheduledTime
        tvSubtitle.text = MedicationUiHelper.formatMedicationSubtitle(
            dosage = med.dosage,
            mealTiming = med.mealTiming,
            note = med.note
        )

        when (item.status) {
            MedicationLog.STATUS_TAKEN -> {
                root.setBackgroundResource(R.drawable.bg_card_teal_stripe)
                btnStatus.setBackgroundResource(R.drawable.bg_teal_circle)
                ivStatus.setImageResource(R.drawable.ic_white_check)
                ivStatus.setColorFilter(ContextCompat.getColor(ctx, R.color.white))
            }
            MedicationLog.STATUS_SKIPPED -> {
                root.setBackgroundResource(R.drawable.bg_card_gray_stripe)
                btnStatus.setBackgroundResource(R.drawable.bg_gray_badge)
                ivStatus.setImageResource(R.drawable.ic_member_minus_circle)
                ivStatus.setColorFilter(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            }
            else -> {
                root.setBackgroundResource(R.drawable.bg_card_coral_stripe)
                btnStatus.setBackgroundResource(R.drawable.bg_mint_circle)
                ivStatus.setImageResource(R.drawable.ic_white_clock)
                ivStatus.setColorFilter(ContextCompat.getColor(ctx, R.color.primary))
            }
        }

        val canModify = isAdmin || med.memberId == currentUid
        root.setOnClickListener {
            if (!canModify) {
                Toast.makeText(ctx, "Chỉ người uống hoặc Admin mới có thể cập nhật cữ này.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            MedicationDetailBottomSheet.newInstance(familyId, item)
                .show(parentFragmentManager, MedicationDetailBottomSheet.TAG)
        }

        btnStatus.setOnClickListener {
            if (!canModify) {
                Toast.makeText(ctx, "Chỉ người uống hoặc Admin mới có thể cập nhật cữ này.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val nextStatus = if (item.isTaken) MedicationLog.STATUS_PENDING else MedicationLog.STATUS_TAKEN
            toggleDoseStatus(item, nextStatus)
        }

        val canDelete = isAdmin || med.createdBy == currentUid
        btnDelete.visibility = if (canDelete) View.VISIBLE else View.GONE
        btnDelete.setOnClickListener {
            confirmDeleteMedication(med)
        }
    }

    private fun toggleDoseStatus(item: MedicationDoseItem, newStatus: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            medicationRepository.updateMedicationLogStatus(
                familyId = familyId,
                medId = item.medication.id,
                medName = item.medication.name,
                dosage = item.medication.dosage,
                memberId = item.medication.memberId,
                date = item.date,
                scheduledTime = item.scheduledTime,
                status = newStatus
            ).onSuccess {
                if (newStatus == MedicationLog.STATUS_TAKEN || newStatus == MedicationLog.STATUS_SKIPPED) {
                    context?.let { ctx ->
                        MedicationAlarmScheduler.cancelNotification(
                            ctx,
                            item.medication.id,
                            item.scheduledTime
                        )
                    }
                }
            }.onFailure { error ->
                Toast.makeText(
                    requireContext(),
                    error.localizedMessage ?: "Không thể cập nhật trạng thái.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun confirmDeleteMedication(med: Medication) {
        AlertDialog.Builder(requireContext())
            .setTitle("Xóa lịch nhắc")
            .setMessage("Bạn có chắc muốn xóa lịch \"${med.name}\" của ${med.memberName}?")
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Xóa") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    medicationRepository.deleteMedication(familyId, med.id)
                        .onSuccess {
                            if (!isAdded || view == null) return@onSuccess
                            Toast.makeText(requireContext(), "Đã xóa lịch thuốc.", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure { error ->
                            if (!isAdded || view == null) return@onFailure
                            Toast.makeText(
                                requireContext(),
                                error.localizedMessage ?: "Không thể xóa lịch thuốc.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                }
            }
            .show()
    }

    private fun setupJournalList() {
        journalAdapter = FamilyJournalAdapter(
            currentUid = currentUid,
            isAdmin = isAdmin,
            onDeleteClick = { journal -> confirmDeleteJournal(journal) }
        )
        rvFamilyJournals.layoutManager = LinearLayoutManager(requireContext())
        rvFamilyJournals.isNestedScrollingEnabled = false
        rvFamilyJournals.adapter = journalAdapter
    }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private fun observeJournalStream() {
        if (familyId.isBlank()) {
            renderJournals(emptyList())
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var isInitialDateEmission = true
                combine(
                    selectedDateFlow
                        .debounce {
                            if (isInitialDateEmission) {
                                isInitialDateEmission = false
                                0L
                            } else {
                                150L
                            }
                        }
                        .flatMapLatest { date ->
                            journalRepository.observeJournalsByDate(familyId, date)
                        },
                    selectedMemberFilterFlow
                ) { journals, memberFilter ->
                    val effectiveFilter = if (isAdmin) memberFilter else currentUid
                    if (effectiveFilter.isNullOrBlank()) {
                        journals
                    } else {
                        journals.filter {
                            it.targetMemberId == effectiveFilter ||
                                it.targetMemberId == FamilyJournal.TARGET_ALL
                        }
                    }
                }
                    .catch { error ->
                        if (!isAdmin && isPermissionDenied(error)) {
                            Log.w("ScheduleFragment", "Journal stream PERMISSION_DENIED", error)
                            (activity as? HomeActivity)?.handleMemberRemovedFromFamily()
                            return@catch
                        }
                        if (!isAdded || view == null) return@catch
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải nhật ký gia đình.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { filteredJournals ->
                        if (!isAdded || view == null) return@collect
                        renderJournals(filteredJournals)
                    }
            }
        }
    }

    private fun renderJournals(items: List<FamilyJournal>) {
        if (!isAdded || view == null) return
        journalAdapter.submitList(items)
        if (items.isEmpty()) {
            tvJournalEmpty.visibility = View.VISIBLE
            rvFamilyJournals.visibility = View.GONE
        } else {
            tvJournalEmpty.visibility = View.GONE
            rvFamilyJournals.visibility = View.VISIBLE
        }
    }

    private fun showAddJournalBottomSheet() {
        if (!isAdded || view == null) return
        if (familyId.isBlank()) {
            Toast.makeText(requireContext(), "Không tìm thấy thông tin gia đình.", Toast.LENGTH_SHORT).show()
            return
        }

        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val sheetView = layoutInflater.inflate(R.layout.dialog_add_journal, null)
        dialog.setContentView(sheetView)

        val tvDate = sheetView.findViewById<TextView>(R.id.tvJournalDialogDate)
        val btnClose = sheetView.findViewById<View>(R.id.btnCloseJournalDialog)
        val targetContainer = sheetView.findViewById<LinearLayout>(R.id.journalTargetContainer)
        val etContent = sheetView.findViewById<EditText>(R.id.etJournalContent)
        val tvCharCount = sheetView.findViewById<TextView>(R.id.tvJournalCharCount)
        val btnCancel = sheetView.findViewById<TextView>(R.id.btnCancelJournal)
        val btnSave = sheetView.findViewById<TextView>(R.id.btnSaveJournal)

        val dateForJournal = selectedDate
        tvDate.text = MedicationUiHelper.formatDayHeader(
            selectedDateObj,
            isToday = dateForJournal == MedicationUiHelper.todayDateString()
        )

        val targetOptions = mutableListOf<Pair<String, String>>(
            FamilyJournal.TARGET_ALL to FamilyJournal.TARGET_ALL_NAME
        )
        if (members.isNotEmpty()) {
            members.forEach { member ->
                if (member.uid.isNotBlank()) {
                    targetOptions.add(member.uid to member.displayName.ifBlank { "Thành viên" })
                }
            }
        } else if (currentUid.isNotBlank()) {
            val selfName = sessionManager.getFullName()?.trim().orEmpty().ifBlank { "Tôi" }
            targetOptions.add(currentUid to selfName)
        }

        val activeFilter = if (isAdmin) selectedMemberFilterId else currentUid
        val initialOption = targetOptions.firstOrNull { it.first == activeFilter } ?: targetOptions.first()
        var selectedTargetId = initialOption.first
        var selectedTargetName = initialOption.second

        fun renderTargetChips() {
            targetContainer.removeAllViews()
            val chipMarginEnd = dpToPx(8)
            val padH = dpToPx(14)
            val padV = dpToPx(8)

            targetOptions.forEach { (id, name) ->
                val isSelected = id == selectedTargetId
                val chip = TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_FamilyCare_LabelMedium)
                    text = name
                    isClickable = true
                    isFocusable = true
                    setPadding(padH, padV, padH, padV)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = chipMarginEnd
                    }
                    if (isSelected) {
                        setBackgroundResource(R.drawable.bg_teal_pill)
                        setTextColor(ContextCompat.getColor(ctx, R.color.white))
                    } else {
                        setBackgroundResource(R.drawable.bg_btn_cancel_pill)
                        setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
                    }
                    setOnClickListener {
                        if (selectedTargetId != id) {
                            selectedTargetId = id
                            selectedTargetName = name
                            renderTargetChips()
                        }
                    }
                }
                targetContainer.addView(chip)
            }
        }
        renderTargetChips()

        tvCharCount.text = "0/${FamilyJournal.MAX_CONTENT_LENGTH}"
        etContent.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val len = s?.length ?: 0
                tvCharCount.text = "$len/${FamilyJournal.MAX_CONTENT_LENGTH}"
            }
        })

        btnClose.setOnClickListener { dialog.dismiss() }
        btnCancel.setOnClickListener { dialog.dismiss() }

        var isSaving = false
        btnSave.setOnClickListener {
            if (isSaving) return@setOnClickListener
            val content = etContent.text?.toString()?.trim().orEmpty()
            if (content.isBlank()) {
                etContent.error = "Vui lòng nhập nội dung nhật ký"
                etContent.requestFocus()
                return@setOnClickListener
            }

            isSaving = true
            btnSave.isEnabled = false
            btnCancel.isEnabled = false
            btnSave.text = "Đang lưu..."

            val journal = FamilyJournal(
                familyId = familyId,
                date = dateForJournal,
                targetMemberId = selectedTargetId,
                targetMemberName = selectedTargetName,
                authorUid = currentUid,
                authorName = sessionManager.getFullName()?.trim().orEmpty().ifBlank { "Thành viên" },
                authorAvatarKey = sessionManager.getAvatarKey()?.trim().orEmpty(),
                content = content,
                createdAtMillis = System.currentTimeMillis()
            )

            viewLifecycleOwner.lifecycleScope.launch {
                journalRepository.addJournal(familyId, journal)
                    .onSuccess {
                        if (dialog.isShowing) {
                            dialog.dismiss()
                        }
                        if (isAdded && view != null) {
                            Toast.makeText(requireContext(), "Đã lưu nhật ký.", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .onFailure { error ->
                        isSaving = false
                        if (dialog.isShowing) {
                            btnSave.isEnabled = true
                            btnCancel.isEnabled = true
                            btnSave.text = "Lưu nhật ký"
                        }
                        if (isAdded && view != null) {
                            Toast.makeText(
                                requireContext(),
                                error.localizedMessage ?: "Không thể lưu nhật ký.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }

        dialog.show()
    }

    private fun confirmDeleteJournal(journal: FamilyJournal) {
        if (!isAdded || view == null) return
        AlertDialog.Builder(requireContext())
            .setTitle("Xóa nhật ký")
            .setMessage("Bạn có chắc muốn xóa nhật ký này không?")
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Xóa") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    journalRepository.deleteJournal(familyId, journal.id)
                        .onSuccess {
                            if (!isAdded || view == null) return@onSuccess
                            Toast.makeText(requireContext(), "Đã xóa nhật ký.", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure { error ->
                            if (!isAdded || view == null) return@onFailure
                            Toast.makeText(
                                requireContext(),
                                error.localizedMessage ?: "Không thể xóa nhật ký.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                }
            }
            .show()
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

    private data class ScheduleDayItem(
        val dateStr: String,
        val dateObj: Date,
        val dayOfWeekLabel: String,
        val dayNumberText: String,
        val isToday: Boolean,
        val isSunday: Boolean
    )

    private inner class ScheduleDayAdapter(
        private var selectedDateStr: String,
        private val onDayClick: (ScheduleDayItem) -> Unit
    ) : RecyclerView.Adapter<ScheduleDayAdapter.DayViewHolder>() {

        private var items: List<ScheduleDayItem> = emptyList()

        fun submitList(newItems: List<ScheduleDayItem>, newSelectedDate: String) {
            items = newItems
            selectedDateStr = newSelectedDate
            notifyDataSetChanged()
        }

        fun updateSelectedDate(newSelectedDate: String) {
            if (selectedDateStr == newSelectedDate) return
            val oldIndex = items.indexOfFirst { it.dateStr == selectedDateStr }
            val newIndex = items.indexOfFirst { it.dateStr == newSelectedDate }
            selectedDateStr = newSelectedDate
            if (oldIndex >= 0) notifyItemChanged(oldIndex)
            if (newIndex >= 0) notifyItemChanged(newIndex)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DayViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_schedule_day, parent, false)
            val availableWidth = parent.width - parent.paddingStart - parent.paddingEnd
            val minWidthPx = (46 * parent.resources.displayMetrics.density).roundToInt()
            val targetWidth = if (availableWidth > 0) {
                (availableWidth / 7).coerceAtLeast(minWidthPx)
            } else {
                val fallbackScreenWidth = parent.resources.displayMetrics.widthPixels -
                    (parent.resources.getDimensionPixelSize(R.dimen.screen_margin_horizontal) * 2) -
                    (16 * parent.resources.displayMetrics.density).roundToInt()
                (fallbackScreenWidth / 7).coerceAtLeast(minWidthPx)
            }
            view.layoutParams = RecyclerView.LayoutParams(
                targetWidth,
                parent.resources.getDimensionPixelSize(R.dimen.schedule_week_item_height)
            )
            return DayViewHolder(view)
        }

        override fun onBindViewHolder(holder: DayViewHolder, position: Int) {
            val item = items[position]
            holder.bind(item, item.dateStr == selectedDateStr)
        }

        override fun getItemCount(): Int = items.size

        inner class DayViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val root: View = itemView.findViewById(R.id.itemDayRoot)
            private val tvDayOfWeek: TextView = itemView.findViewById(R.id.tvDayOfWeek)
            private val tvDayNumber: TextView = itemView.findViewById(R.id.tvDayNumber)
            private val viewTodayDot: View = itemView.findViewById(R.id.viewTodayDot)

            fun bind(item: ScheduleDayItem, isSelected: Boolean) {
                val ctx = itemView.context
                tvDayOfWeek.text = item.dayOfWeekLabel
                tvDayNumber.text = item.dayNumberText

                if (isSelected) {
                    root.setBackgroundResource(R.drawable.bg_teal_pill)
                    tvDayOfWeek.setTextColor(ContextCompat.getColor(ctx, R.color.white))
                    tvDayNumber.setTextColor(ContextCompat.getColor(ctx, R.color.white))
                    viewTodayDot.visibility = View.INVISIBLE
                } else {
                    root.background = null
                    tvDayOfWeek.setTextColor(
                        ContextCompat.getColor(
                            ctx,
                            when {
                                item.isToday -> R.color.primary
                                item.isSunday -> R.color.tertiary
                                else -> R.color.on_surface_variant
                            }
                        )
                    )
                    tvDayNumber.setTextColor(
                        ContextCompat.getColor(
                            ctx,
                            when {
                                item.isToday -> R.color.primary
                                item.isSunday -> R.color.tertiary
                                else -> R.color.on_surface
                            }
                        )
                    )
                    viewTodayDot.visibility = if (item.isToday) View.VISIBLE else View.INVISIBLE
                }

                root.setOnClickListener {
                    onDayClick(item)
                }
            }
        }
    }
}
