package com.familycare.ui.nutrition

import android.app.AlertDialog
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.Meal
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.MealRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

class MemberMealFragment : Fragment() {

    private val mealRepository by lazy { MealRepository() }
    private val familyRepository by lazy { FamilyRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvFamilyName: TextView
    private lateinit var tvHeading: TextView
    private lateinit var btnPrevDate: ImageButton
    private lateinit var btnNextDate: ImageButton
    private lateinit var tvDate: TextView
    private lateinit var tvNoteTitle: TextView
    private lateinit var tvNoteTime: TextView
    private lateinit var tvNoteBody: TextView
    private lateinit var tvMedicalBanner: TextView

    private lateinit var tvBreakfastStatus: TextView
    private lateinit var tvBreakfastTitle: TextView
    private lateinit var tvBreakfastBadge: TextView
    private lateinit var btnConfirmBreakfast: MaterialButton

    private lateinit var tvLunchStatus: TextView
    private lateinit var lunchDishesContainer: LinearLayout
    private lateinit var btnConfirmLunch: MaterialButton
    private lateinit var btnAddMeal: MaterialButton

    private lateinit var tvDinnerStatus: TextView
    private lateinit var tvDinnerTitle: TextView
    private lateinit var tvDinnerDesc: TextView
    private lateinit var btnConfirmDinner: MaterialButton

    private val selectedCalendar: Calendar = Calendar.getInstance()
    private val selectedDateFlow = MutableStateFlow(formatDateKey(selectedCalendar))
    private val mealConfirmPrefs by lazy {
        requireContext().getSharedPreferences(PREFS_MEAL_CONFIRM, android.content.Context.MODE_PRIVATE)
    }

    private var currentMeals: List<Meal> = emptyList()
    private var familyMembers: List<FamilyMember> = emptyList()
    private var isMutating: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_member_meal, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        bindViews(view)
        setupDateControls()
        setupActions()
        updateDateHeaderUi()
        updateConfirmButtonsVisibility()
        observeFamilyAndMeals()
    }

    override fun onResume() {
        super.onResume()
        updateDateHeaderUi()
        updateConfirmButtonsVisibility()
    }

    private fun bindViews(view: View) {
        tvFamilyName = view.findViewById(R.id.tvMemberMealFamilyName)
        tvHeading = view.findViewById(R.id.tvMemberMealHeading)
        btnPrevDate = view.findViewById(R.id.btnMemberMealPrevDate)
        btnNextDate = view.findViewById(R.id.btnMemberMealNextDate)
        tvDate = view.findViewById(R.id.tvMemberMealDate)
        tvNoteTitle = view.findViewById(R.id.tvMemberMealNoteTitle)
        tvNoteTime = view.findViewById(R.id.tvMemberMealNoteTime)
        tvNoteBody = view.findViewById(R.id.tvMemberMealNoteBody)
        tvMedicalBanner = view.findViewById(R.id.tvMemberMealMedicalBanner)

        tvBreakfastStatus = view.findViewById(R.id.tvMemberBreakfastStatus)
        tvBreakfastTitle = view.findViewById(R.id.tvMemberBreakfastTitle)
        tvBreakfastBadge = view.findViewById(R.id.tvMemberBreakfastBadge)
        btnConfirmBreakfast = view.findViewById(R.id.btnConfirmBreakfast)

        tvLunchStatus = view.findViewById(R.id.tvMemberLunchStatus)
        lunchDishesContainer = view.findViewById(R.id.memberLunchDishes)
        btnConfirmLunch = view.findViewById(R.id.btnConfirmLunch)
        btnAddMeal = view.findViewById(R.id.btnMemberMealAddFloating)

        tvDinnerStatus = view.findViewById(R.id.tvMemberDinnerStatus)
        tvDinnerTitle = view.findViewById(R.id.tvMemberDinnerTitle)
        tvDinnerDesc = view.findViewById(R.id.tvMemberDinnerDesc)
        btnConfirmDinner = view.findViewById(R.id.btnConfirmDinner)

        sessionManager.getFamilyName()?.takeIf { it.isNotBlank() }?.let {
            tvFamilyName.text = it
        }
        btnAddMeal.visibility = View.VISIBLE
    }

    private fun setupDateControls() {
        btnPrevDate.setOnClickListener {
            selectedCalendar.add(Calendar.DAY_OF_YEAR, -1)
            updateDateHeaderUi()
            selectedDateFlow.value = formatDateKey(selectedCalendar)
            updateConfirmButtonsVisibility()
        }
        btnNextDate.setOnClickListener {
            selectedCalendar.add(Calendar.DAY_OF_YEAR, 1)
            updateDateHeaderUi()
            selectedDateFlow.value = formatDateKey(selectedCalendar)
            updateConfirmButtonsVisibility()
        }
    }

    private fun updateDateHeaderUi() {
        if (!isAdded || view == null) return
        val offset = daysOffsetFromToday(selectedCalendar)
        val formattedDay = formatDayAndDate(selectedCalendar)
        tvHeading.text = when (offset) {
            -1 -> "Bữa ăn hôm qua"
            0 -> "Bữa ăn hôm nay"
            1 -> "Bữa ăn ngày mai"
            else -> "Bữa ăn trong ngày"
        }
        tvDate.text = when (offset) {
            -1 -> "Hôm qua, $formattedDay"
            0 -> "Hôm nay, $formattedDay"
            1 -> "Ngày mai, $formattedDay"
            else -> formattedDay
        }
    }

    private fun setupActions() {
        btnConfirmBreakfast.setOnClickListener {
            toggleMealConfirmation(Meal.TYPE_BREAKFAST)
        }
        btnConfirmLunch.setOnClickListener {
            toggleMealConfirmation(Meal.TYPE_LUNCH)
        }
        btnConfirmDinner.setOnClickListener {
            toggleMealConfirmation(Meal.TYPE_DINNER)
        }

        btnAddMeal.setOnClickListener {
            showAddOrEditMealDialog(existingMeal = null)
        }

        tvBreakfastTitle.setOnClickListener {
            val breakfasts = currentMeals.filter { it.mealType == Meal.TYPE_BREAKFAST }
            onMealGroupClicked(breakfasts, "Bữa Sáng")
        }

        tvDinnerTitle.setOnClickListener {
            val dinners = currentMeals.filter { it.mealType == Meal.TYPE_DINNER }
            onMealGroupClicked(dinners, "Bữa Tối")
        }
    }

    private fun onMealGroupClicked(meals: List<Meal>, label: String) {
        if (meals.isEmpty()) return
        if (meals.size == 1) {
            showMealDetailBottomSheet(meals.first())
            return
        }
        val ctx = context ?: return
        val titles = meals.map { "${it.title} (${it.calories} kcal)" }.toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle("Chọn món $label")
            .setItems(titles) { _, which ->
                showMealDetailBottomSheet(meals[which])
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeFamilyAndMeals() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            currentMeals = emptyList()
            familyMembers = emptyList()
            updateMedicalBanner()
            renderMeals(emptyList())
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    familyRepository.observeFamilyMembers(familyId)
                        .catch { error ->
                            if (isPermissionDenied(error)) {
                                Log.w("MemberMealFragment", "Member stream PERMISSION_DENIED", error)
                                (activity as? HomeActivity)?.handleMemberRemovedFromFamily()
                            }
                            // Keep UI working even if member stream fails
                        }
                        .collect { members ->
                            if (!isAdded || view == null) return@collect
                            familyMembers = members
                            updateMedicalBanner()
                        }
                }

                launch {
                    selectedDateFlow
                        .flatMapLatest { date ->
                            if (date.isBlank()) flowOf(emptyList())
                            else mealRepository.observeMealsByDate(familyId, date)
                        }
                        .catch { error ->
                            if (isPermissionDenied(error)) {
                                Log.w("MemberMealFragment", "Meal stream PERMISSION_DENIED", error)
                                (activity as? HomeActivity)?.handleMemberRemovedFromFamily()
                                return@catch
                            }
                            if (!isAdded || view == null) return@catch
                            Toast.makeText(
                                requireContext(),
                                error.localizedMessage ?: "Không thể tải thực đơn.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        .collect { meals ->
                            if (!isAdded || view == null) return@collect
                            currentMeals = meals
                            renderMeals(meals)
                        }
                }
            }
        }
    }

    private fun updateMedicalBanner() {
        if (!isAdded || view == null) return
        val alerts = familyMembers.mapNotNull { member ->
            val allergies = member.healthProfile.allergies.map { it.trim() }.filter { it.isNotEmpty() }
            val diseases = member.healthProfile.chronicDiseases.map { it.trim() }.filter { it.isNotEmpty() }
            if (allergies.isEmpty() && diseases.isEmpty()) {
                null
            } else {
                val details = buildList {
                    if (allergies.isNotEmpty()) add("Dị ứng: ${allergies.joinToString(", ")}")
                    if (diseases.isNotEmpty()) add("Bệnh nền: ${diseases.joinToString(", ")}")
                }
                val name = member.displayName.ifBlank { member.relation.ifBlank { "Thành viên" } }
                "$name (${details.joinToString("; ")})"
            }
        }

        tvMedicalBanner.text = if (alerts.isEmpty()) {
            "Chưa có ghi nhận dị ứng hoặc bệnh nền. Cập nhật tại Hồ sơ sức khỏe để nhận cảnh báo khi thêm món."
        } else {
            "Lưu ý gia đình: ${alerts.joinToString(" • ")}"
        }
    }

    private fun renderMeals(meals: List<Meal>) {
        if (!isAdded || view == null) return

        val noteMeal = meals.lastOrNull { it.note.isNotBlank() }
        if (noteMeal != null) {
            tvNoteTitle.text = "Ghi chú bữa ăn (${mealTypeLabel(noteMeal.mealType)})"
            tvNoteTime.text = MedicationUiHelper.formatTime(noteMeal.createdAt).ifBlank { tvDate.text }
            tvNoteBody.text = noteMeal.note
        } else {
            tvNoteTitle.text = "Ghi chú bữa ăn gia đình"
            tvNoteTime.text = tvDate.text
            tvNoteBody.text = "Chưa có ghi chú bữa ăn mới."
        }

        val dateKey = selectedDateFlow.value
        val breakfasts = meals.filter { it.mealType == Meal.TYPE_BREAKFAST }
        if (breakfasts.isEmpty()) {
            tvBreakfastStatus.text = "Chưa có món"
            tvBreakfastTitle.text = "Chưa có thực đơn bữa sáng"
            tvBreakfastBadge.text = "0 kcal"
        } else {
            val totalCal = breakfasts.sumOf { it.calories }
            tvBreakfastStatus.text = if (isMealConfirmed(dateKey, Meal.TYPE_BREAKFAST)) {
                "Đã ăn sáng"
            } else {
                "${breakfasts.size} món"
            }
            tvBreakfastTitle.text = breakfasts.joinToString(" + ") { it.title }
            tvBreakfastBadge.text = "$totalCal kcal"
        }

        val lunches = meals.filter { it.mealType == Meal.TYPE_LUNCH }
        lunchDishesContainer.removeAllViews()
        if (lunches.isEmpty()) {
            tvLunchStatus.text = "CHƯA CÓ MÓN"
            lunchDishesContainer.addView(buildEmptyLunchTile())
        } else {
            tvLunchStatus.text = if (isMealConfirmed(dateKey, Meal.TYPE_LUNCH)) {
                "ĐÃ ĂN TRƯA"
            } else {
                "${lunches.size} MÓN"
            }
            lunches.forEach { meal ->
                lunchDishesContainer.addView(buildLunchDishTile(meal))
            }
        }

        val dinners = meals.filter { it.mealType == Meal.TYPE_DINNER }
        if (dinners.isEmpty()) {
            tvDinnerStatus.text = "Dự kiến"
            tvDinnerTitle.text = "Chưa có thực đơn bữa tối"
            tvDinnerDesc.text = "Gia đình chưa cập nhật thực đơn bữa tối."
        } else {
            val totalCal = dinners.sumOf { it.calories }
            tvDinnerStatus.text = if (isMealConfirmed(dateKey, Meal.TYPE_DINNER)) {
                "Đã ăn tối"
            } else {
                "${dinners.size} món • $totalCal kcal"
            }
            tvDinnerTitle.text = dinners.joinToString(" + ") { it.title }
            val notes = dinners.mapNotNull { it.note.takeIf { n -> n.isNotBlank() } }
            tvDinnerDesc.text = notes.joinToString(" • ").ifBlank {
                dinners.flatMap { it.dishes }.distinct().joinToString(", ").ifBlank { "Thực đơn gia đình" }
            }
        }

        updateConfirmButtonsVisibility()
    }

    private fun toggleMealConfirmation(mealType: String) {
        if (!isAdded || view == null) return
        val dateKey = selectedDateFlow.value
        val nextConfirmed = !isMealConfirmed(dateKey, mealType)
        setMealConfirmed(dateKey, mealType, nextConfirmed)
        if (nextConfirmed) {
            val message = when (mealType) {
                Meal.TYPE_BREAKFAST -> "Đã ghi nhận hoàn thành bữa sáng!"
                Meal.TYPE_DINNER -> "Đã ghi nhận hoàn thành bữa tối!"
                else -> "Đã ghi nhận hoàn thành bữa trưa!"
            }
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
        }
        renderMeals(currentMeals)
    }

    private fun updateConfirmButtonsVisibility() {
        if (!isAdded || view == null) return

        val now = Calendar.getInstance()
        val todayKey = formatDateKey(now)
        val selectedKey = selectedDateFlow.value
        val isToday = selectedKey == todayKey
        val activeMealType = if (isToday) resolveActiveMealTypeByCurrentTime(now) else null
        val mealsForSelectedDate = currentMeals.filter { it.date == selectedKey }

        val configs = listOf(
            Triple(btnConfirmBreakfast, Meal.TYPE_BREAKFAST, "Xác nhận đã ăn sáng" to "Đã xác nhận ăn sáng"),
            Triple(btnConfirmLunch, Meal.TYPE_LUNCH, "Xác nhận đã ăn trưa" to "Đã xác nhận ăn trưa"),
            Triple(btnConfirmDinner, Meal.TYPE_DINNER, "Xác nhận đã ăn tối" to "Đã xác nhận ăn tối")
        )

        configs.forEach { (button, mealType, labels) ->
            val hasDishes = mealsForSelectedDate.any { it.mealType == mealType }
            val shouldShow = isToday && activeMealType == mealType && hasDishes
            button.visibility = if (shouldShow) View.VISIBLE else View.GONE
            if (shouldShow) {
                val confirmed = isMealConfirmed(selectedKey, mealType)
                button.text = if (confirmed) labels.second else labels.first
            }
        }
    }

    private fun resolveActiveMealTypeByCurrentTime(now: Calendar = Calendar.getInstance()): String? {
        val minutesOfDay = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return when (minutesOfDay) {
            in 300..629 -> Meal.TYPE_BREAKFAST // 05:00 - 10:29
            in 630..959 -> Meal.TYPE_LUNCH     // 10:30 - 15:59
            in 960..1439 -> Meal.TYPE_DINNER   // 16:00 - 23:59
            else -> null                       // 00:00 - 04:59
        }
    }

    private fun mealConfirmKey(dateKey: String, mealType: String): String {
        val familyId = sessionManager.getFamilyId().orEmpty()
        val uid = sessionManager.getUid().orEmpty()
        return "confirmed_${familyId}_${uid}_${dateKey}_${mealType}"
    }

    private fun isMealConfirmed(dateKey: String, mealType: String): Boolean {
        return mealConfirmPrefs.getBoolean(mealConfirmKey(dateKey, mealType), false)
    }

    private fun setMealConfirmed(dateKey: String, mealType: String, confirmed: Boolean) {
        mealConfirmPrefs.edit().putBoolean(mealConfirmKey(dateKey, mealType), confirmed).apply()
    }

    private fun buildEmptyLunchTile(): View {
        val ctx = requireContext()
        return TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            setBackgroundResource(R.drawable.bg_member_meal_food_tile)
            val pad = resources.getDimensionPixelSize(R.dimen.card_gap)
            setPadding(pad, pad, pad, pad)
            text = "Chưa có món ăn bữa trưa nào được thêm."
        }
    }

    private fun buildLunchDishTile(meal: Meal): View {
        val ctx = requireContext()
        val pad = resources.getDimensionPixelSize(R.dimen.card_gap)
        val padSm = resources.getDimensionPixelSize(R.dimen.space_sm)
        val imgSize = resources.getDimensionPixelSize(R.dimen.container_size_40dp)

        val tile = LinearLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = padSm
            }
            setBackgroundResource(R.drawable.bg_member_meal_food_tile)
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, pad, pad, pad)
            isClickable = true
            isFocusable = true
        }

        val image = ShapeableImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(imgSize, imgSize)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            setImageResource(R.drawable.buacom)
            shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                .setAllCorners(CornerFamily.ROUNDED, imgSize / 2f)
                .build()
        }
        tile.addView(image)

        val textCol = LinearLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = padSm
            }
            orientation = LinearLayout.VERTICAL
        }

        val tvTitle = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_TitleSmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
            text = "${meal.title} (${meal.calories} kcal)"
        }
        val tvSub = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = resources.getDimensionPixelSize(R.dimen.space_xs)
            }
            text = meal.note.ifBlank {
                meal.dishes.joinToString(", ").ifBlank { "Món ăn gia đình" }
            }
        }
        textCol.addView(tvTitle)
        textCol.addView(tvSub)
        tile.addView(textCol)

        tile.setOnClickListener {
            showMealDetailBottomSheet(meal)
        }
        return tile
    }

    private fun showMealDetailBottomSheet(meal: Meal) {
        val ctx = context ?: return
        val dialog = BottomSheetDialog(ctx)
        val sheetView = LayoutInflater.from(ctx).inflate(R.layout.dialog_meal_detail, null)
        dialog.setContentView(sheetView)

        val tvTypeBadge = sheetView.findViewById<TextView>(R.id.tvMealDetailTypeBadge)
        val tvCalories = sheetView.findViewById<TextView>(R.id.tvMealDetailCalories)
        val tvTitle = sheetView.findViewById<TextView>(R.id.tvMealDetailTitle)
        val tvCreator = sheetView.findViewById<TextView>(R.id.tvMealDetailCreator)
        val tvDishes = sheetView.findViewById<TextView>(R.id.tvMealDetailDishes)
        val tvNote = sheetView.findViewById<TextView>(R.id.tvMealDetailNote)
        val tvPermissionHint = sheetView.findViewById<TextView>(R.id.tvMealDetailPermissionHint)
        val layoutActions = sheetView.findViewById<LinearLayout>(R.id.layoutMealDetailActions)
        val btnEdit = sheetView.findViewById<MaterialButton>(R.id.btnMealDetailEdit)
        val btnDelete = sheetView.findViewById<MaterialButton>(R.id.btnMealDetailDelete)
        val btnClose = sheetView.findViewById<MaterialButton>(R.id.btnMealDetailClose)

        tvTypeBadge.text = mealTypeLabel(meal.mealType)
        tvCalories.text = "${meal.calories} kcal"
        tvTitle.text = meal.title
        tvCreator.text = "Người tạo: ${resolveCreatorName(meal.createdBy)}"
        tvDishes.text = meal.dishes.joinToString(", ").ifBlank { "Chưa cập nhật thành phần" }
        tvNote.text = meal.note.ifBlank { "Không có ghi chú" }

        val currentUid = sessionManager.getUid().orEmpty()
        val isAdmin = sessionManager.getRole() == HomeActivity.ROLE_PARENT
        val canModify = isAdmin || meal.createdBy == currentUid

        if (canModify) {
            layoutActions.visibility = View.VISIBLE
            tvPermissionHint.visibility = View.GONE
            btnEdit.setOnClickListener {
                dialog.dismiss()
                showAddOrEditMealDialog(meal)
            }
            btnDelete.setOnClickListener {
                dialog.dismiss()
                confirmDeleteMeal(meal)
            }
        } else {
            layoutActions.visibility = View.GONE
            tvPermissionHint.visibility = View.VISIBLE
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun resolveCreatorName(createdBy: String): String {
        val currentUid = sessionManager.getUid().orEmpty()
        if (createdBy.isNotBlank() && createdBy == currentUid) {
            return sessionManager.getFullName()?.takeIf { it.isNotBlank() } ?: "Bạn"
        }
        val member = familyMembers.firstOrNull { it.uid == createdBy }
        return member?.displayName?.takeIf { it.isNotBlank() } ?: "Thành viên gia đình"
    }

    private fun confirmDeleteMeal(meal: Meal) {
        val ctx = context ?: return
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank() || isMutating) return

        AlertDialog.Builder(ctx)
            .setTitle("Xóa món ăn")
            .setMessage("Bạn có chắc muốn xóa \"${meal.title}\" khỏi thực đơn?")
            .setPositiveButton("Xóa") { _, _ ->
                if (isMutating) return@setPositiveButton
                setLoading(true)
                viewLifecycleOwner.lifecycleScope.launch {
                    val result = mealRepository.deleteMeal(familyId, meal.id)
                    if (!isAdded || view == null) return@launch
                    setLoading(false)
                    result.onSuccess {
                        Toast.makeText(requireContext(), "Đã xóa món ăn.", Toast.LENGTH_SHORT).show()
                    }.onFailure { error ->
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể xóa món ăn.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun showAddOrEditMealDialog(existingMeal: Meal?) {
        val ctx = context ?: return
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            Toast.makeText(ctx, "Bạn chưa tham gia gia đình nào.", Toast.LENGTH_SHORT).show()
            return
        }

        val dialog = BottomSheetDialog(ctx)
        val sheetView = LayoutInflater.from(ctx).inflate(R.layout.dialog_add_edit_meal, null)
        dialog.setContentView(sheetView)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED

        val tvTitle = sheetView.findViewById<TextView>(R.id.tvMealDialogTitle)
        val tvSubtitle = sheetView.findViewById<TextView>(R.id.tvMealDialogSubtitle)
        val btnClose = sheetView.findViewById<ImageView>(R.id.btnMealDialogClose)
        val btnBreakfast = sheetView.findViewById<TextView>(R.id.btnMealTypeBreakfast)
        val btnLunch = sheetView.findViewById<TextView>(R.id.btnMealTypeLunch)
        val btnDinner = sheetView.findViewById<TextView>(R.id.btnMealTypeDinner)
        val etTitle = sheetView.findViewById<EditText>(R.id.etMealTitle)
        val btnDecreaseServings = sheetView.findViewById<TextView>(R.id.btnDecreaseServings)
        val tvServingCount = sheetView.findViewById<TextView>(R.id.tvServingCount)
        val btnIncreaseServings = sheetView.findViewById<TextView>(R.id.btnIncreaseServings)
        val btnQuickServingOne = sheetView.findViewById<TextView>(R.id.btnQuickServingOne)
        val btnQuickServingFamily = sheetView.findViewById<TextView>(R.id.btnQuickServingFamily)
        val etCalories = sheetView.findViewById<EditText>(R.id.etMealCalories)
        val tvEstimatedTotalCalories = sheetView.findViewById<TextView>(R.id.tvEstimatedTotalCalories)
        val etDishes = sheetView.findViewById<EditText>(R.id.etMealDishes)
        val etNote = sheetView.findViewById<EditText>(R.id.etMealNote)
        val btnCancel = sheetView.findViewById<TextView>(R.id.btnMealCancel)
        val btnSave = sheetView.findViewById<TextView>(R.id.btnMealSave)

        val isEditing = existingMeal != null
        tvTitle.text = if (isEditing) "Chỉnh sửa món ăn" else "Thêm món ăn mới"
        btnSave.text = if (isEditing) "Lưu thay đổi" else "Thêm món"
        tvSubtitle.text = "Cho thực đơn ngày ${formatSubtitleDate(existingMeal?.date)}"

        var mealType = existingMeal?.mealType ?: (resolveActiveMealTypeByCurrentTime() ?: Meal.TYPE_LUNCH)
        val selectedTextColor = ContextCompat.getColor(ctx, R.color.on_primary)
        val unselectedTextColor = ContextCompat.getColor(ctx, R.color.on_surface_variant)

        val familySize = familyMembers.size.coerceAtLeast(1)
        val maxServings = maxOf(familySize, 20)
        var selectedServingCount = familySize
        var hasModifiedCaloriesOrServings = false

        if (familySize > 1) {
            btnQuickServingFamily.visibility = View.VISIBLE
            btnQuickServingFamily.text = "Cả nhà ($familySize người)"
        } else {
            btnQuickServingFamily.visibility = View.GONE
        }

        fun updateServingUi() {
            tvServingCount.text = "$selectedServingCount người"
            btnDecreaseServings.isEnabled = selectedServingCount > 1
            btnDecreaseServings.alpha = if (selectedServingCount > 1) 1f else 0.4f
            btnIncreaseServings.isEnabled = selectedServingCount < maxServings
            btnIncreaseServings.alpha = if (selectedServingCount < maxServings) 1f else 0.4f

            val isOneSelected = selectedServingCount == 1
            btnQuickServingOne.setBackgroundResource(
                if (isOneSelected) R.drawable.bg_btn_primary_teal else R.drawable.bg_btn_cancel_pill
            )
            btnQuickServingOne.setTextColor(if (isOneSelected) selectedTextColor else unselectedTextColor)

            if (familySize > 1) {
                val isFamilySelected = selectedServingCount == familySize
                btnQuickServingFamily.setBackgroundResource(
                    if (isFamilySelected) R.drawable.bg_btn_primary_teal else R.drawable.bg_btn_cancel_pill
                )
                btnQuickServingFamily.setTextColor(
                    if (isFamilySelected) selectedTextColor else unselectedTextColor
                )
            }
        }

        fun updateEstimatedCaloriesUi() {
            val perPersonKcal = etCalories.text.toString().trim().toIntOrNull()?.takeIf { it > 0 } ?: 0
            val estimatedTotalKcal = perPersonKcal * selectedServingCount
            tvEstimatedTotalCalories.text = if (perPersonKcal > 0) {
                "Tổng ước lượng cả bữa: $estimatedTotalKcal kcal ($perPersonKcal kcal × $selectedServingCount người)"
            } else {
                "Tổng ước lượng cả bữa: 0 kcal (nhập calo 1 phần để tự tính)"
            }
        }

        fun updateMealTypePills() {
            listOf(
                btnBreakfast to Meal.TYPE_BREAKFAST,
                btnLunch to Meal.TYPE_LUNCH,
                btnDinner to Meal.TYPE_DINNER
            ).forEach { (pill, type) ->
                val isSelected = mealType == type
                pill.setBackgroundResource(
                    if (isSelected) R.drawable.bg_btn_primary_teal else R.drawable.bg_btn_cancel_pill
                )
                pill.setTextColor(if (isSelected) selectedTextColor else unselectedTextColor)
            }
        }

        updateMealTypePills()
        btnBreakfast.setOnClickListener {
            mealType = Meal.TYPE_BREAKFAST
            updateMealTypePills()
            updateEstimatedCaloriesUi()
        }
        btnLunch.setOnClickListener {
            mealType = Meal.TYPE_LUNCH
            updateMealTypePills()
            updateEstimatedCaloriesUi()
        }
        btnDinner.setOnClickListener {
            mealType = Meal.TYPE_DINNER
            updateMealTypePills()
            updateEstimatedCaloriesUi()
        }

        etTitle.setText(existingMeal?.title.orEmpty())
        if (existingMeal != null && existingMeal.calories > 0) {
            val initialPerPerson = (existingMeal.calories.toDouble() / familySize).roundToInt()
            if (initialPerPerson > 0) {
                etCalories.setText(initialPerPerson.toString())
            }
        }
        etDishes.setText(existingMeal?.dishes?.joinToString(", ").orEmpty())
        etNote.setText(existingMeal?.note.orEmpty())

        updateServingUi()
        updateEstimatedCaloriesUi()

        etCalories.doAfterTextChanged {
            hasModifiedCaloriesOrServings = true
            updateEstimatedCaloriesUi()
        }
        btnDecreaseServings.setOnClickListener {
            if (selectedServingCount > 1) {
                selectedServingCount -= 1
                hasModifiedCaloriesOrServings = true
                updateServingUi()
                updateEstimatedCaloriesUi()
            }
        }
        btnIncreaseServings.setOnClickListener {
            if (selectedServingCount < maxServings) {
                selectedServingCount += 1
                hasModifiedCaloriesOrServings = true
                updateServingUi()
                updateEstimatedCaloriesUi()
            }
        }
        btnQuickServingOne.setOnClickListener {
            if (selectedServingCount != 1) {
                selectedServingCount = 1
                hasModifiedCaloriesOrServings = true
                updateServingUi()
                updateEstimatedCaloriesUi()
            }
        }
        btnQuickServingFamily.setOnClickListener {
            if (selectedServingCount != familySize) {
                selectedServingCount = familySize
                hasModifiedCaloriesOrServings = true
                updateServingUi()
                updateEstimatedCaloriesUi()
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val title = etTitle.text.toString().trim()
            if (title.isEmpty()) {
                etTitle.error = "Vui lòng nhập tên món ăn"
                etTitle.requestFocus()
                Toast.makeText(ctx, "Vui lòng nhập tên món ăn.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val rawCalories = etCalories.text.toString().trim()
            val perPersonCalories = if (rawCalories.isEmpty()) {
                0
            } else {
                val parsed = rawCalories.toIntOrNull()
                if (parsed == null || parsed < 0) {
                    etCalories.error = "Calo phải là số >= 0"
                    etCalories.requestFocus()
                    Toast.makeText(ctx, "Vui lòng nhập số calo hợp lệ (>= 0).", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                parsed
            }
            val calories = if (existingMeal != null && !hasModifiedCaloriesOrServings) {
                existingMeal.calories
            } else {
                perPersonCalories * selectedServingCount
            }

            val dishes = etDishes.text.toString()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val rawNote = etNote.text.toString().trim()
            val note = if (existingMeal == null && rawNote.isEmpty() && perPersonCalories > 0) {
                "Khẩu phần $selectedServingCount người (~$perPersonCalories kcal/người)"
            } else {
                rawNote
            }

            val allergyWarnings = findAllergyConflicts(title, dishes)
            if (allergyWarnings.isNotEmpty()) {
                AlertDialog.Builder(ctx)
                    .setTitle("Cảnh báo dị ứng gia đình")
                    .setMessage(
                        "Món \"$title\" có thể chứa thành phần gây dị ứng:\n" +
                            allergyWarnings.joinToString("\n") { "• $it" } +
                            "\n\nBạn vẫn muốn lưu món này?"
                    )
                    .setPositiveButton("Vẫn lưu") { _, _ ->
                        dialog.dismiss()
                        saveMeal(familyId, existingMeal, mealType, title, calories, dishes, note)
                    }
                    .setNegativeButton("Kiểm tra lại", null)
                    .show()
            } else {
                dialog.dismiss()
                saveMeal(familyId, existingMeal, mealType, title, calories, dishes, note)
            }
        }

        dialog.show()
    }

    private fun formatSubtitleDate(dateKey: String?): String {
        val targetDate = if (!dateKey.isNullOrBlank()) {
            runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateKey)
            }.getOrNull()
        } else {
            null
        }
        return SimpleDateFormat("dd/MM", Locale.US).format(targetDate ?: selectedCalendar.time)
    }

    private fun saveMeal(
        familyId: String,
        existingMeal: Meal?,
        mealType: String,
        title: String,
        calories: Int,
        dishes: List<String>,
        note: String
    ) {
        if (isMutating) return
        val targetDate = existingMeal?.date?.ifBlank { selectedDateFlow.value } ?: selectedDateFlow.value
        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val result = if (existingMeal == null) {
                mealRepository.addMeal(
                    familyId,
                    Meal(
                        date = targetDate,
                        mealType = mealType,
                        title = title,
                        calories = calories,
                        dishes = dishes,
                        note = note,
                        createdBy = sessionManager.getUid().orEmpty()
                    )
                ).map { }
            } else {
                mealRepository.updateMeal(
                    familyId,
                    existingMeal.copy(
                        mealType = mealType,
                        title = title,
                        calories = calories,
                        dishes = dishes,
                        note = note
                    )
                )
            }
            if (!isAdded || view == null) return@launch
            setLoading(false)
            result.onSuccess {
                Toast.makeText(
                    requireContext(),
                    if (existingMeal == null) "Đã thêm món ăn." else "Đã cập nhật món ăn.",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure { error ->
                Toast.makeText(
                    requireContext(),
                    error.localizedMessage ?: "Không thể lưu món ăn.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun findAllergyConflicts(title: String, dishes: List<String>): List<String> {
        val haystack = (listOf(title) + dishes).joinToString(" ").lowercase(Locale.getDefault())
        if (haystack.isBlank()) return emptyList()

        val conflicts = mutableListOf<String>()
        for (member in familyMembers) {
            val memberName = member.displayName.ifBlank { member.relation.ifBlank { "Thành viên" } }
            val allergies = member.healthProfile.allergies.map { it.trim() }.filter { it.isNotEmpty() }
            for (allergy in allergies) {
                val expanded = expandAllergyTerms(allergy.lowercase(Locale.getDefault()))
                if (expanded.any { keyword -> haystack.contains(keyword) }) {
                    conflicts.add("$memberName (Dị ứng: $allergy)")
                }
            }
        }
        return conflicts.distinct()
    }

    private fun expandAllergyTerms(term: String): Set<String> {
        val expanded = mutableSetOf(term)
        when {
            term.contains("hải sản") || term.contains("hai san") -> {
                expanded.addAll(
                    listOf("hải sản", "tôm", "cua", "cá", "mực", "ngao", "hàu", "ghẹ", "ốc", "sò", "tép", "rong biển")
                )
            }
            term.contains("đậu phộng") || term.contains("lạc") -> expanded.addAll(listOf("đậu phộng", "lạc"))
            term.contains("sữa") -> expanded.add("sữa")
            term.contains("trứng") -> expanded.add("trứng")
            term.contains("thịt bò") || term == "bò" -> expanded.add("bò")
            term.contains("thịt gà") || term == "gà" -> expanded.add("gà")
        }
        return expanded
    }

    private fun setLoading(loading: Boolean) {
        isMutating = loading
        btnAddMeal.isEnabled = !loading
    }

    private fun mealTypeLabel(type: String): String = when (type) {
        Meal.TYPE_BREAKFAST -> "Bữa Sáng"
        Meal.TYPE_DINNER -> "Bữa Tối"
        else -> "Bữa Trưa"
    }

    private fun formatDateKey(cal: Calendar): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

    private fun formatDayAndDate(cal: Calendar): String {
        val dayLabel = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "Th 2"
            Calendar.TUESDAY -> "Th 3"
            Calendar.WEDNESDAY -> "Th 4"
            Calendar.THURSDAY -> "Th 5"
            Calendar.FRIDAY -> "Th 6"
            Calendar.SATURDAY -> "Th 7"
            else -> "CN"
        }
        val dm = SimpleDateFormat("dd/MM", Locale.US).format(cal.time)
        return "$dayLabel, $dm"
    }

    private fun daysOffsetFromToday(cal: Calendar): Int {
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val target = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffMillis = target.timeInMillis - today.timeInMillis
        return (diffMillis / (24L * 60L * 60L * 1000L)).toInt()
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

    companion object {
        private const val PREFS_MEAL_CONFIRM = "member_meal_confirmations"
    }
}
