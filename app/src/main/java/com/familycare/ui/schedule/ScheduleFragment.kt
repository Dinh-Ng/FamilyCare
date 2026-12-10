package com.familycare.ui.schedule

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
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
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.Medication
import com.familycare.data.model.MedicationLog
import com.familycare.data.model.User
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.MedicationRepository
import com.familycare.reminder.ReminderDialogFragment
import com.familycare.ui.home.MedicationDetailBottomSheet
import com.familycare.util.MedicationDoseItem
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ScheduleFragment : Fragment() {

    private val familyRepository by lazy { FamilyRepository() }
    private val medicationRepository by lazy { MedicationRepository() }
    private lateinit var sessionManager: SessionManager

    private var selectedDateObj: Date = Date()
    private var selectedDate: String = MedicationUiHelper.todayDateString()
    private var selectedMemberFilterId: String? = null
    private var isAdmin: Boolean = false
    private var currentUid: String = ""
    private var familyId: String = ""

    private var members: List<FamilyMember> = emptyList()
    private var scheduleObserveJob: Job? = null
    private var progressAnimator: ValueAnimator? = null

    private lateinit var tvMonthYear: TextView
    private lateinit var tvDayHeader: TextView
    private lateinit var weekStripContainer: LinearLayout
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

        tvMonthYear = view.findViewById(R.id.tvScheduleMonthYear)
        tvDayHeader = view.findViewById(R.id.tvScheduleDayHeader)
        weekStripContainer = view.findViewById(R.id.scheduleWeekStripContainer)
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

        view.findViewById<View>(R.id.btnAddReminder).setOnClickListener {
            ReminderDialogFragment().show(parentFragmentManager, ReminderDialogFragment.TAG)
        }

        if (!isAdmin) {
            memberFilterScroll.visibility = View.GONE
        }

        renderDateHeaderAndStrip()
        observeMembersIfAdmin()
        restartScheduleObserver()
    }

    override fun onDestroyView() {
        progressAnimator?.cancel()
        progressAnimator = null
        super.onDestroyView()
    }

    private fun renderDateHeaderAndStrip() {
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

        val weekDates = MedicationUiHelper.currentWeekDates()
        val dayLabels = listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
        val dayNumberFormat = SimpleDateFormat("d", Locale.US)
        val ctx = requireContext()

        weekStripContainer.removeAllViews()
        weekDates.forEachIndexed { index, dateObj ->
            val dateStr = MedicationUiHelper.formatDate(dateObj)
            val isSelected = dateStr == selectedDate
            val isSunday = index == 6

            val horizontalMargin = resources.getDimensionPixelSize(R.dimen.space_2dp)
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    resources.getDimensionPixelSize(R.dimen.schedule_week_item_height),
                    1f
                ).apply {
                    marginStart = horizontalMargin
                    marginEnd = horizontalMargin
                }
                if (isSelected) {
                    setBackgroundResource(R.drawable.bg_teal_pill)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (selectedDate != dateStr) {
                        selectedDate = dateStr
                        selectedDateObj = dateObj
                        renderDateHeaderAndStrip()
                        restartScheduleObserver()
                    }
                }
            }

            val dayLabelView = TextView(ctx).apply {
                setTextAppearance(R.style.TextAppearance_FamilyCare_LabelSmall)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                text = dayLabels[index]
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        when {
                            isSelected -> R.color.primary_fixed_dim
                            isSunday -> R.color.tertiary
                            else -> R.color.on_surface_variant
                        }
                    )
                )
            }

            val dayNumView = TextView(ctx).apply {
                setTextAppearance(R.style.TextAppearance_FamilyCare_TitleMedium)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                text = dayNumberFormat.format(dateObj)
                textSize = 18f
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        when {
                            isSelected -> R.color.white
                            isSunday -> R.color.tertiary
                            else -> R.color.on_surface
                        }
                    )
                )
            }

            cell.addView(dayLabelView)
            cell.addView(dayNumView)
            weekStripContainer.addView(cell)
        }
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
        val ctx = requireContext()
        memberFilterContainer.removeAllViews()

        val avatarSize = resources.getDimensionPixelSize(R.dimen.avatar_size_64dp)
        val innerSize = resources.getDimensionPixelSize(R.dimen.container_size_52dp)
        val iconSize = resources.getDimensionPixelSize(R.dimen.icon_size_28dp)
        val marginEnd = resources.getDimensionPixelSize(R.dimen.space_18dp)
        val topMargin = resources.getDimensionPixelSize(R.dimen.space_6dp)

        fun addFilterChip(label: String, isSelected: Boolean, avatarRes: Int?, onClick: () -> Unit) {
            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    this.marginEnd = marginEnd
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
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    this.topMargin = topMargin
                }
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
            avatarRes = null
        ) {
            if (selectedMemberFilterId != null) {
                selectedMemberFilterId = null
                renderMemberFilterBar()
                restartScheduleObserver()
            }
        }

        members.forEach { member ->
            addFilterChip(
                label = member.displayName,
                isSelected = selectedMemberFilterId == member.uid,
                avatarRes = MedicationUiHelper.resolveMemberAvatar(member)
            ) {
                if (selectedMemberFilterId != member.uid) {
                    selectedMemberFilterId = member.uid
                    renderMemberFilterBar()
                    restartScheduleObserver()
                }
            }
        }
    }

    private fun restartScheduleObserver() {
        scheduleObserveJob?.cancel()
        if (familyId.isBlank()) {
            renderDoseItems(emptyList())
            return
        }

        val memberFilter = if (isAdmin) selectedMemberFilterId else currentUid
        scheduleObserveJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    medicationRepository.observeActiveMedications(familyId, memberFilter),
                    medicationRepository.observeMedicationLogsByDate(familyId, selectedDate, memberFilter)
                ) { meds, logs ->
                    MedicationUiHelper.buildDoseItems(meds, logs, selectedDate)
                }
                    .catch { error ->
                        if (isPermissionDenied(error)) {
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
            ).onFailure { error ->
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
                            Toast.makeText(requireContext(), "Đã xóa lịch thuốc.", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure { error ->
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
