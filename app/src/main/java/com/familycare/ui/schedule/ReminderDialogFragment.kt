package com.familycare.reminder

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.familycare.R
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.Medication
import com.familycare.data.model.User
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.MedicationRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ReminderDialogFragment : DialogFragment() {

    private val familyRepository by lazy { FamilyRepository() }
    private val medicationRepository by lazy { MedicationRepository() }
    private lateinit var sessionManager: SessionManager

    private var familyMembers: List<FamilyMember> = emptyList()
    private var selectedMember: FamilyMember? = null
    private var preselectedMemberId: String? = null
    private var selectedMemberId: String? = null
    private var hasUserChangedMember: Boolean = false

    private var selectedActivityType: String = ACTIVITY_MEDICINE
    private var doseCount: Int = 1
    private var selectedUnit: String = "Viên"
    private var selectedMealTiming: String = "Sau khi ăn"
    private var selectedHour: Int = 8
    private var selectedMinute: Int = 0
    private val selectedDays = mutableSetOf(0, 1, 2, 3, 4, 5, 6)
    private var isSingleDateMode: Boolean = false
    private var selectedSingleDate: String = MedicationUiHelper.todayDateString()
    private var isSaving: Boolean = false
    private var isCustomNameEntered: Boolean = false
    private var isProgrammaticNameUpdate: Boolean = false

    private lateinit var memberContainer: LinearLayout
    private lateinit var tvActivityNameLabel: TextView
    private lateinit var medicineNameInput: EditText
    private lateinit var medicineDoseRow: View
    private lateinit var medicineMealRow: View
    private lateinit var secondaryInputContainer: View
    private lateinit var tvSecondaryInputLabel: TextView
    private lateinit var secondaryInput: EditText
    private lateinit var tvSingleDateLabel: TextView
    private lateinit var reminderNoteInput: EditText
    private lateinit var tvDose: TextView
    private lateinit var reminderTimeText: TextView
    private lateinit var tvPastTimeWarning: TextView
    private lateinit var btnSaveReminder: MaterialButton
    private lateinit var suggestionChips: List<TextView>
    private var currentSuggestions: List<Pair<String, String>> = MEDICINE_SUGGESTIONS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_FamilyCare_ReminderDialog)
        preselectedMemberId = arguments?.getString(ARG_PRESELECTED_MEMBER_ID)
            ?.takeIf { it.isNotBlank() }
        if (savedInstanceState != null) {
            selectedMemberId = savedInstanceState.getString(STATE_SELECTED_MEMBER_ID)
                ?.takeIf { it.isNotBlank() }
            hasUserChangedMember = savedInstanceState.getBoolean(STATE_HAS_USER_CHANGED_MEMBER, false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SELECTED_MEMBER_ID, selectedMemberId ?: selectedMember?.uid)
        outState.putBoolean(STATE_HAS_USER_CHANGED_MEMBER, hasUserChangedMember)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(
            R.layout.dialog_create_reminder_screen,
            container,
            false
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        val initialLeft = view.paddingLeft
        val initialTop = view.paddingTop
        val initialRight = view.paddingRight
        val initialBottom = view.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(view) { rootView, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            rootView.setPadding(
                initialLeft + insets.left,
                initialTop + insets.top,
                initialRight + insets.right,
                initialBottom + insets.bottom
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(view)

        memberContainer = view.findViewById(R.id.reminderMemberContainer)
        tvActivityNameLabel = view.findViewById(R.id.tvActivityNameLabel)
        medicineNameInput = view.findViewById(R.id.medicineNameInput)
        medicineDoseRow = view.findViewById(R.id.medicineDoseRow)
        medicineMealRow = view.findViewById(R.id.medicineMealRow)
        secondaryInputContainer = view.findViewById(R.id.secondaryInputContainer)
        tvSecondaryInputLabel = view.findViewById(R.id.tvSecondaryInputLabel)
        secondaryInput = view.findViewById(R.id.secondaryInput)
        tvSingleDateLabel = view.findViewById(R.id.tvSingleDateLabel)
        reminderNoteInput = view.findViewById(R.id.reminderNoteInput)
        tvDose = view.findViewById(R.id.tvDose)
        reminderTimeText = view.findViewById(R.id.reminderTimeText)
        tvPastTimeWarning = view.findViewById(R.id.tvPastTimeWarning)
        btnSaveReminder = view.findViewById(R.id.btnSaveReminder)
        suggestionChips = listOf(
            view.findViewById(R.id.suggestionMetformin),
            view.findViewById(R.id.suggestionOmega),
            view.findViewById(R.id.suggestionPanadol)
        )

        medicineNameInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (!isProgrammaticNameUpdate) {
                    val text = s?.toString()?.trim().orEmpty()
                    isCustomNameEntered = text.isNotEmpty() && text !in ALL_SUGGESTION_AND_SAMPLE_TEXTS
                }
            }
        })

        view.findViewById<View>(R.id.btnReminderBack).setOnClickListener {
            dismiss()
        }
        view.findViewById<View>(R.id.btnClearMedicine).setOnClickListener {
            setMedicineNameProgrammatically("")
            medicineNameInput.error = null
            isCustomNameEntered = false
        }

        setupActivityTypeChips(view)
        setupSuggestionChips()
        setupDoseControls(view)
        setupUnitChips(view)
        setupMealTimingChips(view)
        setupTimePicker(view)
        setupDayChips(view)
        setupSaveButton()
        applyActivityTypeForm(ACTIVITY_MEDICINE)

        loadFamilyMembers()
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
            window.setWindowAnimations(R.style.FamilyCareDialogSlideAnimation)
            val surfaceColor = ContextCompat.getColor(requireContext(), R.color.surface)
            window.statusBarColor = surfaceColor
            window.navigationBarColor = surfaceColor
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
        view?.let { ViewCompat.requestApplyInsets(it) }
    }

    private fun loadFamilyMembers() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            Toast.makeText(requireContext(), "Chưa có thông tin gia đình.", Toast.LENGTH_SHORT).show()
            return
        }

        val currentUid = sessionManager.getUid().orEmpty()
        val isAdmin = SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN

        viewLifecycleOwner.lifecycleScope.launch {
            familyRepository.fetchFamilyMembers(familyId)
                .onSuccess { members ->
                    val filtered = if (isAdmin) {
                        members
                    } else {
                        members.filter { it.uid == currentUid }.ifEmpty {
                            listOf(
                                FamilyMember(
                                    uid = currentUid,
                                    displayName = sessionManager.getFullName().orEmpty().ifBlank { "Tôi" },
                                    role = User.ROLE_MEMBER
                                )
                            )
                        }
                    }
                    if (!isAdded) return@onSuccess
                    familyMembers = filtered
                    selectedMember = resolveTargetMember(filtered, currentUid)
                    selectedMemberId = selectedMember?.uid
                    renderMemberChips()
                }
                .onFailure { error ->
                    Toast.makeText(
                        requireContext(),
                        error.localizedMessage ?: "Không thể tải danh sách thành viên.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }
    }

    private fun resolveTargetMember(
        members: List<FamilyMember>,
        currentUid: String
    ): FamilyMember? {
        if (members.isEmpty()) return null

        // Preserve explicit user selection across async member list refreshes or recreation.
        if (hasUserChangedMember && !selectedMemberId.isNullOrBlank()) {
            members.firstOrNull { it.uid == selectedMemberId }?.let { return it }
        }

        // Priority: preselectedMemberId (if valid and present) -> currentUid -> first member.
        val targetId = preselectedMemberId
        if (!targetId.isNullOrBlank()) {
            members.firstOrNull { it.uid == targetId }?.let { return it }
        }

        return members.firstOrNull { it.uid == currentUid } ?: members.firstOrNull()
    }

    private fun renderMemberChips() {
        memberContainer.removeAllViews()
        val ctx = requireContext()
        val avatarSize = resources.getDimensionPixelSize(R.dimen.avatar_size_md)
        val itemPadding = resources.getDimensionPixelSize(R.dimen.space_xs)
        val itemMarginEnd = resources.getDimensionPixelSize(R.dimen.space_sm)
        val activeMemberId = selectedMember?.uid

        for (member in familyMembers) {
            val isSelected = activeMemberId != null && activeMemberId == member.uid
            val itemLayout = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(itemPadding, itemPadding, itemPadding, itemPadding)
                minimumWidth = (avatarSize * 1.5f).toInt()
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = itemMarginEnd
                }
                setOnClickListener {
                    hasUserChangedMember = true
                    selectedMemberId = member.uid
                    selectedMember = member
                    renderMemberChips()
                }
            }

            val avatar = ShapeableImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(MedicationUiHelper.resolveMemberAvatar(member))
                shapeAppearanceModel = ShapeAppearanceModel.builder()
                    .setAllCornerSizes(ShapeAppearanceModel.PILL)
                    .build()
                if (isSelected) {
                    strokeWidth = resources.getDimensionPixelSize(R.dimen.stroke_thick).toFloat()
                    strokeColor = ContextCompat.getColorStateList(ctx, R.color.primary)
                }
            }

            val nameView = TextView(ctx).apply {
                setTextAppearance(R.style.TextAppearance_FamilyCare_LabelSmall)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = itemPadding
                }
                text = if (isSelected) "● ${member.displayName}" else member.displayName
                setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (isSelected) R.color.primary else R.color.on_surface_variant
                    )
                )
            }

            itemLayout.addView(avatar)
            itemLayout.addView(nameView)
            memberContainer.addView(itemLayout)
        }
    }

    private fun setupActivityTypeChips(view: View) {
        val typeMedicine = view.findViewById<LinearLayout>(R.id.typeMedicine)
        val typeMedicineIcon = view.findViewById<ImageView>(R.id.typeMedicineIcon)
        val typeMedicineLabel = view.findViewById<TextView>(R.id.typeMedicineLabel)

        val typeVitals = view.findViewById<LinearLayout>(R.id.typeVitals)
        val typeVitalsIcon = view.findViewById<ImageView>(R.id.typeVitalsIcon)
        val typeVitalsLabel = view.findViewById<TextView>(R.id.typeVitalsLabel)

        val typeFollowUp = view.findViewById<LinearLayout>(R.id.typeFollowUp)
        val typeFollowUpIcon = view.findViewById<ImageView>(R.id.typeFollowUpIcon)
        val typeFollowUpLabel = view.findViewById<TextView>(R.id.typeFollowUpLabel)

        val entries = listOf(
            Triple(ACTIVITY_MEDICINE, typeMedicine, Pair(typeMedicineIcon, typeMedicineLabel)),
            Triple(ACTIVITY_VITALS, typeVitals, Pair(typeVitalsIcon, typeVitalsLabel)),
            Triple(ACTIVITY_FOLLOW_UP, typeFollowUp, Pair(typeFollowUpIcon, typeFollowUpLabel))
        )

        fun updateSelection(selected: String) {
            val previousType = selectedActivityType
            selectedActivityType = selected
            val ctx = requireContext()
            for ((key, container, iconAndLabel) in entries) {
                val active = key == selected
                container.setBackgroundResource(
                    if (active) R.drawable.bg_primary_button else R.drawable.bg_login_badge
                )
                iconAndLabel.first.setColorFilter(
                    ContextCompat.getColor(ctx, if (active) R.color.on_primary else R.color.primary)
                )
                iconAndLabel.second.setTextColor(
                    ContextCompat.getColor(ctx, if (active) R.color.on_primary else R.color.on_surface_variant)
                )
            }
            if (previousType != selected) {
                val currentText = medicineNameInput.text?.toString()?.trim().orEmpty()
                if (!isCustomNameEntered || currentText in ALL_SUGGESTION_AND_SAMPLE_TEXTS) {
                    setMedicineNameProgrammatically("")
                    isCustomNameEntered = false
                }
                medicineNameInput.error = null
                secondaryInput.text?.clear()
            }
            applyActivityTypeForm(selected)
        }

        entries.forEach { (key, container, _) ->
            container.setOnClickListener { updateSelection(key) }
        }
    }

    private fun setMedicineNameProgrammatically(value: String) {
        isProgrammaticNameUpdate = true
        medicineNameInput.setText(value)
        if (value.isNotEmpty()) {
            medicineNameInput.setSelection(value.length)
        }
        isProgrammaticNameUpdate = false
    }

    private fun applyActivityTypeForm(activityType: String) {
        when (activityType) {
            ACTIVITY_VITALS -> {
                tvActivityNameLabel.text = "Tên hoạt động sinh hoạt"
                medicineNameInput.hint = "VD: Đi bộ buổi sáng, Đo huyết áp..."
                currentSuggestions = VITALS_SUGGESTIONS
                medicineDoseRow.visibility = View.GONE
                medicineMealRow.visibility = View.GONE
                secondaryInputContainer.visibility = View.VISIBLE
                tvSecondaryInputLabel.text = "Thời lượng / Mục tiêu (tùy chọn)"
                secondaryInput.hint = "VD: 30 phút, Nhẹ nhàng..."
                tvSingleDateLabel.text = "Ngày thực hiện:"
                reminderNoteInput.hint = "Nhập ghi chú (vd: Đo khi nghỉ ngơi, mang giày thể thao)..."
            }
            ACTIVITY_FOLLOW_UP -> {
                tvActivityNameLabel.text = "Nội dung / Chuyên khoa tái khám"
                medicineNameInput.hint = "VD: Khám tim mạch, Xét nghiệm máu..."
                currentSuggestions = FOLLOW_UP_SUGGESTIONS
                medicineDoseRow.visibility = View.GONE
                medicineMealRow.visibility = View.GONE
                secondaryInputContainer.visibility = View.VISIBLE
                tvSecondaryInputLabel.text = "Bệnh viện / Bác sĩ (tùy chọn)"
                secondaryInput.hint = "VD: BV Đại học Y Dược - P.204"
                tvSingleDateLabel.text = "Ngày tái khám:"
                reminderNoteInput.hint = "Nhập ghi chú (vd: Nhịn ăn sáng trước khi xét nghiệm, mang sổ khám)..."
            }
            else -> {
                tvActivityNameLabel.text = "Tên thuốc & hàm lượng"
                medicineNameInput.hint = "VD: Amlodipine 5mg (Huyết áp)"
                currentSuggestions = MEDICINE_SUGGESTIONS
                medicineDoseRow.visibility = View.VISIBLE
                medicineMealRow.visibility = View.VISIBLE
                secondaryInputContainer.visibility = View.GONE
                tvSingleDateLabel.text = "Ngày uống:"
                reminderNoteInput.hint = "Nhập ghi chú (vd: Uống với nước ấm, sau bữa ăn 15 phút)..."
            }
        }
        renderSuggestionChips()
    }

    private fun renderSuggestionChips() {
        suggestionChips.forEachIndexed { index, chip ->
            val suggestion = currentSuggestions.getOrNull(index)
            if (suggestion == null) {
                chip.visibility = View.GONE
            } else {
                chip.visibility = View.VISIBLE
                chip.text = suggestion.first
            }
        }
    }

    private fun setupSuggestionChips() {
        suggestionChips.forEachIndexed { index, chip ->
            chip.setOnClickListener {
                val insertText = currentSuggestions.getOrNull(index)?.second ?: return@setOnClickListener
                setMedicineNameProgrammatically(insertText)
                medicineNameInput.error = null
                isCustomNameEntered = false
            }
        }
    }

    private fun setupDoseControls(view: View) {
        view.findViewById<View>(R.id.btnDecreaseDose).setOnClickListener {
            if (doseCount > 1) {
                doseCount--
                tvDose.text = doseCount.toString()
            }
        }
        view.findViewById<View>(R.id.btnIncreaseDose).setOnClickListener {
            if (doseCount < 20) {
                doseCount++
                tvDose.text = doseCount.toString()
            }
        }
    }

    private fun setupUnitChips(view: View) {
        val units = listOf(
            view.findViewById<TextView>(R.id.unitTablet) to "Viên",
            view.findViewById<TextView>(R.id.unitPacket) to "Gói",
            view.findViewById<TextView>(R.id.unitMl) to "ml"
        )
        fun updateUnits(selected: String) {
            selectedUnit = selected
            val ctx = requireContext()
            units.forEach { (tv, label) ->
                val active = label == selected
                tv.setBackgroundResource(
                    if (active) R.drawable.bg_primary_button else R.drawable.bg_login_badge
                )
                tv.setTextColor(
                    ContextCompat.getColor(ctx, if (active) R.color.on_primary else R.color.on_surface_variant)
                )
            }
        }
        units.forEach { (tv, label) ->
            tv.setOnClickListener { updateUnits(label) }
        }
    }

    private fun setupMealTimingChips(view: View) {
        val meals = listOf(
            view.findViewById<TextView>(R.id.mealBefore) to "Trước ăn",
            view.findViewById<TextView>(R.id.mealAfter) to "Sau khi ăn",
            view.findViewById<TextView>(R.id.mealDuring) to "Trong bữa ăn"
        )
        fun updateMeals(selected: String) {
            selectedMealTiming = selected
            val ctx = requireContext()
            meals.forEach { (tv, label) ->
                val active = label == selected
                tv.setBackgroundResource(
                    if (active) R.drawable.bg_primary_button else R.drawable.bg_login_badge
                )
                tv.setTextColor(
                    ContextCompat.getColor(ctx, if (active) R.color.on_primary else R.color.on_surface_variant)
                )
            }
        }
        meals.forEach { (tv, label) ->
            tv.setOnClickListener { updateMeals(label) }
        }
    }

    private fun setupTimePicker(view: View) {
        view.findViewById<View>(R.id.timePickerRow).setOnClickListener {
            TimePickerDialog(
                requireContext(),
                { _, hourOfDay, minute ->
                    selectedHour = hourOfDay
                    selectedMinute = minute
                    reminderTimeText.text = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    updatePastTimeWarningUi()
                },
                selectedHour,
                selectedMinute,
                true
            ).show()
        }
    }

    private fun setupDayChips(view: View) {
        val modeRepeatDays = view.findViewById<TextView>(R.id.modeRepeatDays)
        val modeSingleDate = view.findViewById<TextView>(R.id.modeSingleDate)
        val dayChipsRow = view.findViewById<View>(R.id.dayChipsRow)
        val tvRepeatDaysLabel = view.findViewById<TextView>(R.id.tvRepeatDaysLabel)
        val singleDatePickerRow = view.findViewById<View>(R.id.singleDatePickerRow)
        val tvSingleDateText = view.findViewById<TextView>(R.id.tvSingleDateText)

        val dayViews = listOf(
            R.id.dayMon, R.id.dayTue, R.id.dayWed, R.id.dayThu,
            R.id.dayFri, R.id.daySat, R.id.daySun
        ).map { view.findViewById<TextView>(it) }

        val displayDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.US)

        fun renderSingleDate() {
            val parsed = MedicationUiHelper.parseDate(selectedSingleDate)
            tvSingleDateText.text = if (parsed != null) displayDateFormat.format(parsed) else selectedSingleDate
        }

        fun renderDays() {
            val ctx = requireContext()
            tvRepeatDaysLabel.text = if (selectedDays.size == 7) "Hằng ngày:" else "Theo thứ:"
            dayViews.forEachIndexed { index, tv ->
                val active = selectedDays.contains(index)
                tv.setBackgroundResource(
                    if (active) R.drawable.bg_primary_button else R.drawable.bg_login_badge
                )
                tv.setTextColor(
                    ContextCompat.getColor(ctx, if (active) R.color.on_primary else R.color.on_surface_variant)
                )
            }
        }

        fun renderScheduleMode() {
            val ctx = requireContext()
            modeRepeatDays.setBackgroundResource(
                if (!isSingleDateMode) R.drawable.bg_primary_button else R.drawable.bg_login_badge
            )
            modeRepeatDays.setTextColor(
                ContextCompat.getColor(ctx, if (!isSingleDateMode) R.color.on_primary else R.color.on_surface_variant)
            )
            modeSingleDate.setBackgroundResource(
                if (isSingleDateMode) R.drawable.bg_primary_button else R.drawable.bg_login_badge
            )
            modeSingleDate.setTextColor(
                ContextCompat.getColor(ctx, if (isSingleDateMode) R.color.on_primary else R.color.on_surface_variant)
            )
            dayChipsRow.visibility = if (isSingleDateMode) View.GONE else View.VISIBLE
            singleDatePickerRow.visibility = if (isSingleDateMode) View.VISIBLE else View.GONE
        }

        modeRepeatDays.setOnClickListener {
            isSingleDateMode = false
            renderScheduleMode()
            updatePastTimeWarningUi()
        }
        modeSingleDate.setOnClickListener {
            isSingleDateMode = true
            renderSingleDate()
            renderScheduleMode()
            updatePastTimeWarningUi()
        }

        singleDatePickerRow.setOnClickListener {
            val cal = Calendar.getInstance()
            MedicationUiHelper.parseDate(selectedSingleDate)?.let { cal.time = it }
            DatePickerDialog(
                requireContext(),
                { _, year, month, dayOfMonth ->
                    val picked = Calendar.getInstance().apply {
                        set(year, month, dayOfMonth, 0, 0, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    selectedSingleDate = MedicationUiHelper.formatDate(picked.time)
                    renderSingleDate()
                    updatePastTimeWarningUi()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        renderSingleDate()
        renderDays()
        renderScheduleMode()
        updatePastTimeWarningUi()
        dayViews.forEachIndexed { index, tv ->
            tv.setOnClickListener {
                if (selectedDays.contains(index)) {
                    selectedDays.remove(index)
                } else {
                    selectedDays.add(index)
                }
                renderDays()
            }
        }
    }

    private fun hasPastTimeForToday(): Boolean {
        if (!isSingleDateMode) return false
        val todayStr = MedicationUiHelper.todayDateString()
        if (selectedSingleDate != todayStr) return false

        val now = Calendar.getInstance()
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val selectedTimes = listOf(reminderTimeText.text?.toString()?.trim().orEmpty())
            .map { MedicationRepository.normalizeTime(it) }
            .filter { it.isNotEmpty() }

        return selectedTimes.any { timeStr ->
            val parts = timeStr.split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: return@any false
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: return@any false
            hour * 60 + minute <= nowMinutes
        }
    }

    private fun updatePastTimeWarningUi() {
        if (!::tvPastTimeWarning.isInitialized) return
        tvPastTimeWarning.visibility = if (hasPastTimeForToday()) View.VISIBLE else View.GONE
    }

    private fun setupSaveButton() {
        btnSaveReminder.setOnClickListener {
            if (isSaving) return@setOnClickListener

            val familyId = sessionManager.getFamilyId().orEmpty()
            val member = selectedMember
            val medName = medicineNameInput.text?.toString()?.trim().orEmpty()
            val timeStr = reminderTimeText.text?.toString()?.trim().orEmpty()

            if (familyId.isBlank()) {
                Toast.makeText(requireContext(), "Không tìm thấy thông tin gia đình.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (member == null) {
                Toast.makeText(requireContext(), "Vui lòng chọn thành viên sử dụng.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (medName.isEmpty()) {
                medicineNameInput.error = when (selectedActivityType) {
                    ACTIVITY_VITALS -> "Vui lòng nhập tên hoạt động sinh hoạt"
                    ACTIVITY_FOLLOW_UP -> "Vui lòng nhập nội dung tái khám"
                    else -> "Vui lòng nhập tên thuốc"
                }
                medicineNameInput.requestFocus()
                return@setOnClickListener
            }
            if (!isSingleDateMode && selectedDays.isEmpty()) {
                Toast.makeText(
                    requireContext(),
                    "Vui lòng chọn ít nhất một ngày trong tuần.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            if (hasPastTimeForToday()) {
                AlertDialog.Builder(requireContext())
                    .setTitle("Khung giờ đã trôi qua")
                    .setMessage(
                        "Khung giờ bạn chọn đã trôi qua trong hôm nay nên thiết bị sẽ không đổ chuông nhắc. Bạn muốn chọn lại giờ hay vẫn lưu ghi nhận?"
                    )
                    .setNegativeButton("Chọn lại giờ", null)
                    .setPositiveButton("Vẫn lưu") { _, _ ->
                        performSaveMedication(familyId, member, medName, timeStr)
                    }
                    .show()
                return@setOnClickListener
            }

            performSaveMedication(familyId, member, medName, timeStr)
        }
    }

    private fun performSaveMedication(
        familyId: String,
        member: FamilyMember,
        medName: String,
        timeStr: String
    ) {
        if (isSaving) return
        setSavingState(true)

        val rawNote = reminderNoteInput.text?.toString()?.trim().orEmpty()
        val secondaryText = secondaryInput.text?.toString()?.trim().orEmpty()
        val dosageValue: String
        val mealTimingValue: String
        when (selectedActivityType) {
            ACTIVITY_VITALS -> {
                dosageValue = secondaryText.ifBlank { "Sinh hoạt hằng ngày" }
                mealTimingValue = ACTIVITY_VITALS
            }
            ACTIVITY_FOLLOW_UP -> {
                dosageValue = secondaryText.ifBlank { "Lịch hẹn khám" }
                mealTimingValue = ACTIVITY_FOLLOW_UP
            }
            else -> {
                dosageValue = "$doseCount $selectedUnit"
                mealTimingValue = selectedMealTiming
            }
        }

        val startDateValue: String
        val endDateValue: String
        val daysOfWeekValue: List<Int>
        if (isSingleDateMode) {
            startDateValue = selectedSingleDate
            endDateValue = selectedSingleDate
            daysOfWeekValue = MedicationUiHelper.dayOfWeekForDate(selectedSingleDate)
                ?.let { listOf(it) }
                ?: emptyList()
        } else {
            startDateValue = MedicationUiHelper.todayDateString()
            endDateValue = ""
            daysOfWeekValue = selectedDays
                .map { DAY_INDEX_TO_CALENDAR[it] }
                .distinct()
                .sorted()
        }

        val medication = Medication(
            memberId = member.uid,
            memberName = member.displayName,
            name = medName,
            dosage = dosageValue,
            mealTiming = mealTimingValue,
            times = listOf(timeStr),
            daysOfWeek = daysOfWeekValue,
            startDate = startDateValue,
            endDate = endDateValue,
            isActive = true,
            note = rawNote,
            createdBy = sessionManager.getUid().orEmpty()
        )

        viewLifecycleOwner.lifecycleScope.launch {
            medicationRepository.addMedication(familyId, medication)
                .onSuccess {
                    if (!isAdded) return@onSuccess
                    Toast.makeText(
                        requireContext(),
                        "Đã lưu lịch nhắc cho ${member.displayName}.",
                        Toast.LENGTH_SHORT
                    ).show()
                    dismiss()
                }
                .onFailure { error ->
                    if (!isAdded) return@onFailure
                    setSavingState(false)
                    if (error is MedicationRepository.DuplicateMedicationException) {
                        AlertDialog.Builder(requireContext())
                            .setTitle("Trùng lịch nhắc nhở")
                            .setMessage(
                                error.message
                                    ?: "Thành viên đã có lịch nhắc này vào khung giờ đã chọn."
                            )
                            .setPositiveButton("Đã hiểu", null)
                            .show()
                    } else {
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể lưu lịch nhắc nhở.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
        }
    }

    private fun setSavingState(saving: Boolean) {
        isSaving = saving
        btnSaveReminder.isEnabled = !saving
        btnSaveReminder.isClickable = !saving
        btnSaveReminder.alpha = if (saving) 0.65f else 1.0f
        btnSaveReminder.text = if (saving) "Đang lưu..." else "Lưu & Kích Hoạt Nhắc Nhở"
    }

    companion object {
        const val TAG = "ReminderDialogFragment"
        private const val ARG_PRESELECTED_MEMBER_ID = "arg_preselected_member_id"
        private const val STATE_SELECTED_MEMBER_ID = "state_selected_member_id"
        private const val STATE_HAS_USER_CHANGED_MEMBER = "state_has_user_changed_member"

        fun newInstance(preselectedMemberId: String? = null): ReminderDialogFragment {
            return ReminderDialogFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_PRESELECTED_MEMBER_ID, preselectedMemberId)
                }
            }
        }
        private const val ACTIVITY_MEDICINE = MedicationUiHelper.ACTIVITY_MEDICINE
        private const val ACTIVITY_VITALS = MedicationUiHelper.ACTIVITY_VITALS
        private const val ACTIVITY_FOLLOW_UP = MedicationUiHelper.ACTIVITY_FOLLOW_UP
        private val MEDICINE_SUGGESTIONS = listOf(
            "Metformin" to "Metformin 500mg",
            "Omega-3" to "Omega-3 1000mg",
            "Panadol" to "Panadol 500mg"
        )
        private val VITALS_SUGGESTIONS = listOf(
            "Đi bộ 30 phút" to "Đi bộ 30 phút",
            "Đo huyết áp" to "Đo huyết áp",
            "Uống 1 ly nước" to "Uống 1 ly nước"
        )
        private val FOLLOW_UP_SUGGESTIONS = listOf(
            "Khám tổng quát" to "Khám tổng quát",
            "Khám tim mạch" to "Khám tim mạch",
            "Xét nghiệm máu" to "Xét nghiệm máu"
        )
        private val ALL_SUGGESTION_AND_SAMPLE_TEXTS = (
            MEDICINE_SUGGESTIONS.flatMap { listOf(it.first, it.second) } +
                VITALS_SUGGESTIONS.flatMap { listOf(it.first, it.second) } +
                FOLLOW_UP_SUGGESTIONS.flatMap { listOf(it.first, it.second) } +
                listOf("Amlodipine 5mg (Huyết áp)")
            ).toSet()
        private val DAY_INDEX_TO_CALENDAR = intArrayOf(
            Calendar.MONDAY,
            Calendar.TUESDAY,
            Calendar.WEDNESDAY,
            Calendar.THURSDAY,
            Calendar.FRIDAY,
            Calendar.SATURDAY,
            Calendar.SUNDAY
        )
    }
}
