package com.familycare.reminder

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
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

    private lateinit var memberContainer: LinearLayout
    private lateinit var medicineNameInput: EditText
    private lateinit var reminderNoteInput: EditText
    private lateinit var tvDose: TextView
    private lateinit var reminderTimeText: TextView
    private lateinit var btnSaveReminder: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_FamilyCare_ReminderDialog)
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
        medicineNameInput = view.findViewById(R.id.medicineNameInput)
        reminderNoteInput = view.findViewById(R.id.reminderNoteInput)
        tvDose = view.findViewById(R.id.tvDose)
        reminderTimeText = view.findViewById(R.id.reminderTimeText)
        btnSaveReminder = view.findViewById(R.id.btnSaveReminder)

        view.findViewById<View>(R.id.btnReminderBack).setOnClickListener {
            dismiss()
        }
        view.findViewById<View>(R.id.btnClearMedicine).setOnClickListener {
            medicineNameInput.text?.clear()
        }

        setupActivityTypeChips(view)
        setupSuggestionChips(view)
        setupDoseControls(view)
        setupUnitChips(view)
        setupMealTimingChips(view)
        setupTimePicker(view)
        setupDayChips(view)
        setupSaveButton()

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
                    familyMembers = filtered
                    if (selectedMember == null && filtered.isNotEmpty()) {
                        selectedMember = filtered.firstOrNull { it.uid == currentUid } ?: filtered.first()
                    }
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

    private fun renderMemberChips() {
        memberContainer.removeAllViews()
        val ctx = requireContext()
        val avatarSize = resources.getDimensionPixelSize(R.dimen.avatar_size_md)
        val itemPadding = resources.getDimensionPixelSize(R.dimen.space_xs)
        val itemMarginEnd = resources.getDimensionPixelSize(R.dimen.space_sm)

        for (member in familyMembers) {
            val isSelected = selectedMember?.uid == member.uid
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
        }

        entries.forEach { (key, container, _) ->
            container.setOnClickListener { updateSelection(key) }
        }
    }

    private fun setupSuggestionChips(view: View) {
        val suggestions = listOf(
            R.id.suggestionMetformin to "Metformin 500mg",
            R.id.suggestionOmega to "Omega-3 1000mg",
            R.id.suggestionPanadol to "Panadol 500mg"
        )
        suggestions.forEach { (id, text) ->
            view.findViewById<TextView>(id).setOnClickListener {
                medicineNameInput.setText(text)
                medicineNameInput.setSelection(text.length)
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
        }
        modeSingleDate.setOnClickListener {
            isSingleDateMode = true
            renderSingleDate()
            renderScheduleMode()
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
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        renderSingleDate()
        renderDays()
        renderScheduleMode()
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

    private fun setupSaveButton() {
        btnSaveReminder.setOnClickListener {
            if (isSaving) return@setOnClickListener
            setSavingState(true)

            val familyId = sessionManager.getFamilyId().orEmpty()
            val member = selectedMember
            val medName = medicineNameInput.text?.toString()?.trim().orEmpty()
            val timeStr = reminderTimeText.text?.toString()?.trim().orEmpty()

            if (familyId.isBlank()) {
                setSavingState(false)
                Toast.makeText(requireContext(), "Không tìm thấy thông tin gia đình.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (member == null) {
                setSavingState(false)
                Toast.makeText(requireContext(), "Vui lòng chọn thành viên sử dụng.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (medName.isEmpty()) {
                setSavingState(false)
                medicineNameInput.error = "Vui lòng nhập tên thuốc hoặc hoạt động"
                medicineNameInput.requestFocus()
                return@setOnClickListener
            }
            if (!isSingleDateMode && selectedDays.isEmpty()) {
                setSavingState(false)
                Toast.makeText(
                    requireContext(),
                    "Vui lòng chọn ít nhất một ngày trong tuần.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            val rawNote = reminderNoteInput.text?.toString()?.trim().orEmpty()
            val noteWithType = if (selectedActivityType == ACTIVITY_MEDICINE) {
                rawNote
            } else {
                listOf(selectedActivityType, rawNote).filter { it.isNotBlank() }.joinToString(" • ")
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
                dosage = "$doseCount $selectedUnit",
                mealTiming = selectedMealTiming,
                times = listOf(timeStr),
                daysOfWeek = daysOfWeekValue,
                startDate = startDateValue,
                endDate = endDateValue,
                isActive = true,
                note = noteWithType,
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
                                .setTitle("Trùng lịch uống thuốc")
                                .setMessage(
                                    error.message
                                        ?: "Thành viên đã có lịch uống thuốc này vào khung giờ đã chọn."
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
        private const val ACTIVITY_MEDICINE = "Uống thuốc"
        private const val ACTIVITY_VITALS = "Sinh hoạt"
        private const val ACTIVITY_FOLLOW_UP = "Tái khám"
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
