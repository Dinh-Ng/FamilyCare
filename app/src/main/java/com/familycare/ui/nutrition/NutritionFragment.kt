package com.familycare.ui.nutrition

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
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
import com.familycare.data.ai.AiSuggestedDish
import com.familycare.data.ai.AiSuggestedMenu
import com.familycare.data.ai.NutritionAiAdvisor
import com.familycare.data.model.FamilyMember
import com.familycare.data.model.Meal
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.MealRepository
import com.familycare.util.SessionManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

class NutritionFragment : Fragment() {

    private val mealRepository by lazy { MealRepository() }
    private val familyRepository by lazy { FamilyRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvSubtitle: TextView
    private lateinit var btnPrevDate: ImageButton
    private lateinit var btnNextDate: ImageButton
    private lateinit var tvDateLabel: TextView
    private lateinit var chipYesterday: TextView
    private lateinit var chipToday: TextView
    private lateinit var chipTomorrow: TextView

    private lateinit var tabBreakfast: TextView
    private lateinit var tabLunchContainer: LinearLayout
    private lateinit var tabLunch: TextView
    private lateinit var tabDinner: TextView

    private lateinit var tvTargetEnergyRange: TextView
    private lateinit var tvTargetEnergyHint: TextView
    private lateinit var tvStatusBadge: TextView
    private lateinit var tvMealSummaryTitle: TextView
    private lateinit var tvMealDishCount: TextView
    private lateinit var tvMealTotalCalories: TextView
    private lateinit var tvMedicalBanner: TextView
    private lateinit var foodCardsContainer: LinearLayout
    private lateinit var btnChangeMenu: MaterialButton
    private lateinit var btnApplyMenu: MaterialButton

    private var selectedMealType: String = Meal.TYPE_LUNCH
    private var currentMeals: List<Meal> = emptyList()
    private var familyMembers: List<FamilyMember> = emptyList()
    private var isMutating: Boolean = false
    private var sampleSetCursor: Int = 0

    private val selectedCalendar: Calendar = Calendar.getInstance()
    private val selectedDateFlow = MutableStateFlow(formatDateKey(selectedCalendar))

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_nutrition_menu, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        bindViews(view)
        setupDateControls()
        setupTabs()
        setupActions()
        updateDateHeaderUi()
        updateTabAppearance()
        observeFamilyAndMeals()
    }

    private fun bindViews(view: View) {
        tvSubtitle = view.findViewById(R.id.tvNutritionSubtitle)
        btnPrevDate = view.findViewById(R.id.btnNutritionPrevDate)
        btnNextDate = view.findViewById(R.id.btnNutritionNextDate)
        tvDateLabel = view.findViewById(R.id.tvNutritionDateLabel)
        chipYesterday = view.findViewById(R.id.chipNutritionYesterday)
        chipToday = view.findViewById(R.id.chipNutritionToday)
        chipTomorrow = view.findViewById(R.id.chipNutritionTomorrow)

        tabBreakfast = view.findViewById(R.id.tabNutritionBreakfast)
        tabLunchContainer = view.findViewById(R.id.tabNutritionLunchContainer)
        tabLunch = view.findViewById(R.id.tabNutritionLunch)
        tabDinner = view.findViewById(R.id.tabNutritionDinner)

        tvTargetEnergyRange = view.findViewById(R.id.tvTargetEnergyRange)
        tvTargetEnergyHint = view.findViewById(R.id.tvTargetEnergyHint)
        tvStatusBadge = view.findViewById(R.id.tvNutritionStatusBadge)
        tvMealSummaryTitle = view.findViewById(R.id.tvMealSummaryTitle)
        tvMealDishCount = view.findViewById(R.id.tvMealDishCount)
        tvMealTotalCalories = view.findViewById(R.id.tvMealTotalCalories)
        tvMedicalBanner = view.findViewById(R.id.tvNutritionMedicalBanner)
        foodCardsContainer = view.findViewById(R.id.sectionFoodCards)
        btnChangeMenu = view.findViewById(R.id.btnChangeMenu)
        btnApplyMenu = view.findViewById(R.id.btnApplyMenu)
    }

    private fun setupDateControls() {
        btnPrevDate.setOnClickListener {
            selectedCalendar.add(Calendar.DAY_OF_YEAR, -1)
            onDateChanged()
        }
        btnNextDate.setOnClickListener {
            selectedCalendar.add(Calendar.DAY_OF_YEAR, 1)
            onDateChanged()
        }
        chipYesterday.setOnClickListener {
            setCalendarOffset(-1)
        }
        chipToday.setOnClickListener {
            setCalendarOffset(0)
        }
        chipTomorrow.setOnClickListener {
            setCalendarOffset(1)
        }
    }

    private fun setCalendarOffset(daysFromToday: Int) {
        val target = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, daysFromToday)
        }
        selectedCalendar.timeInMillis = target.timeInMillis
        onDateChanged()
    }

    private fun onDateChanged() {
        updateDateHeaderUi()
        selectedDateFlow.value = formatDateKey(selectedCalendar)
    }

    private fun updateDateHeaderUi() {
        val ctx = context ?: return
        val offset = daysOffsetFromToday(selectedCalendar)
        val formattedDay = formatDayAndDate(selectedCalendar)
        tvDateLabel.text = when (offset) {
            -1 -> "Hôm qua, $formattedDay"
            0 -> "Hôm nay, $formattedDay"
            1 -> "Ngày mai, $formattedDay"
            else -> formattedDay
        }

        val memberCount = familyMembers.size
        val familyName = sessionManager.getFamilyName()?.takeIf { it.isNotBlank() } ?: "gia đình"
        tvSubtitle.text = if (memberCount > 0) {
            "Thực đơn $familyName • $memberCount thành viên"
        } else {
            "Thực đơn $familyName"
        }

        val selectedColor = ContextCompat.getColor(ctx, R.color.primary)
        val unselectedColor = ContextCompat.getColor(ctx, R.color.on_surface_variant)

        listOf(
            chipYesterday to (offset == -1),
            chipToday to (offset == 0),
            chipTomorrow to (offset == 1)
        ).forEach { (chip, isSelected) ->
            chip.setBackgroundResource(if (isSelected) R.drawable.bg_badge_tag else R.drawable.bg_stat_box)
            chip.setTextColor(if (isSelected) selectedColor else unselectedColor)
        }
    }

    private fun setupTabs() {
        tabBreakfast.setOnClickListener {
            selectedMealType = Meal.TYPE_BREAKFAST
            updateTabAppearance()
            renderMealsForSelectedType()
        }
        tabLunchContainer.setOnClickListener {
            selectedMealType = Meal.TYPE_LUNCH
            updateTabAppearance()
            renderMealsForSelectedType()
        }
        tabDinner.setOnClickListener {
            selectedMealType = Meal.TYPE_DINNER
            updateTabAppearance()
            renderMealsForSelectedType()
        }
    }

    private fun setupActions() {
        btnApplyMenu.setOnClickListener {
            showAddOrEditMealDialog(existingMeal = null)
        }
        btnChangeMenu.setOnClickListener {
            showMealSuggestionConfigDialog()
        }
    }

    private fun updateTabAppearance() {
        val ctx = context ?: return
        val selectedColor = ContextCompat.getColor(ctx, R.color.primary)
        val unselectedColor = ContextCompat.getColor(ctx, R.color.on_surface_variant)

        tabBreakfast.background = null
        tabBreakfast.text = "Sáng"
        tabBreakfast.setTextColor(unselectedColor)

        tabLunchContainer.background = null
        tabLunch.text = "Trưa"
        tabLunch.setTextColor(unselectedColor)

        tabDinner.background = null
        tabDinner.text = "Tối"
        tabDinner.setTextColor(unselectedColor)

        when (selectedMealType) {
            Meal.TYPE_BREAKFAST -> {
                tabBreakfast.setBackgroundResource(R.drawable.bg_card_white)
                tabBreakfast.text = "• Sáng"
                tabBreakfast.setTextColor(selectedColor)
                tvMealSummaryTitle.text = "Thực đơn bữa sáng"
            }
            Meal.TYPE_DINNER -> {
                tabDinner.setBackgroundResource(R.drawable.bg_card_white)
                tabDinner.text = "• Tối"
                tabDinner.setTextColor(selectedColor)
                tvMealSummaryTitle.text = "Thực đơn bữa tối"
            }
            else -> {
                tabLunchContainer.setBackgroundResource(R.drawable.bg_card_white)
                tabLunch.text = "• Trưa"
                tabLunch.setTextColor(selectedColor)
                tvMealSummaryTitle.text = "Thực đơn bữa trưa"
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private fun observeFamilyAndMeals() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            currentMeals = emptyList()
            familyMembers = emptyList()
            updateMedicalBanner()
            renderMealsForSelectedType()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    familyRepository.observeFamilyMembers(familyId)
                        .catch {
                            // Keep fallback count = 1 if member stream errors
                        }
                        .collect { members ->
                            if (!isAdded || view == null) return@collect
                            familyMembers = members
                            updateDateHeaderUi()
                            updateMedicalBanner()
                            renderMealsForSelectedType()
                        }
                }

                launch {
                    var isInitialDateEmission = true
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
                            if (date.isBlank()) flowOf(emptyList())
                            else mealRepository.observeMealsByDate(familyId, date)
                        }
                        .catch { error ->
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
                            renderMealsForSelectedType()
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

        if (alerts.isEmpty()) {
            tvMedicalBanner.text =
                "Chưa có ghi nhận dị ứng hoặc bệnh nền. Cập nhật tại Hồ sơ sức khỏe để lọc thực đơn an toàn."
        } else {
            tvMedicalBanner.text = "Lưu ý gia đình: ${alerts.joinToString(" • ")}"
        }
    }

    private fun renderMealsForSelectedType() {
        if (!isAdded || view == null) return
        val filteredMeals = currentMeals.filter { it.mealType == selectedMealType }
        val totalKcal = filteredMeals.sumOf { it.calories }
        val memberCount = familyMembers.size.coerceAtLeast(1)
        val avgKcal = totalKcal / memberCount

        Log.d(
            "NutritionDebug",
            "mealType=$selectedMealType, count=${filteredMeals.size}, totalKcal=$totalKcal, memberCount=$memberCount, avgKcal=$avgKcal"
        )

        tvMealDishCount.text = "${filteredMeals.size} món"
        tvMealTotalCalories.text = "$totalKcal kcal"

        val (minTarget, maxTarget) = targetRangeForMealType(selectedMealType)
        tvTargetEnergyRange.text = "Bình quân: $avgKcal kcal/người ($memberCount thành viên)"
        tvTargetEnergyHint.text = "Mục tiêu: $minTarget - $maxTarget kcal/người • Tổng $totalKcal kcal"

        updateCalorieStatusBadge(
            hasMeals = filteredMeals.isNotEmpty() && totalKcal > 0,
            avgPerPerson = avgKcal,
            minTarget = minTarget,
            maxTarget = maxTarget
        )

        foodCardsContainer.removeAllViews()
        if (filteredMeals.isEmpty()) {
            foodCardsContainer.addView(buildEmptyStateCard())
            return
        }

        filteredMeals.forEachIndexed { index, meal ->
            foodCardsContainer.addView(buildMealCard(meal, index))
        }
    }

    private fun updateCalorieStatusBadge(
        hasMeals: Boolean,
        avgPerPerson: Int,
        minTarget: Int,
        maxTarget: Int
    ) {
        val (label, bgHex, textHex) = classifyCalorieStatus(
            hasMeals = hasMeals,
            avgPerPerson = avgPerPerson,
            minTarget = minTarget,
            maxTarget = maxTarget
        )

        tvStatusBadge.text = label
        tvStatusBadge.setTextColor(Color.parseColor(textHex))
        val radiusPx = resources.getDimension(R.dimen.radius_lg)
        tvStatusBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(Color.parseColor(bgHex))
        }
    }

    private fun classifyCalorieStatus(
        hasMeals: Boolean,
        avgPerPerson: Int,
        minTarget: Int,
        maxTarget: Int
    ): Triple<String, String, String> = when {
        !hasMeals -> Triple("Chưa có món", "#EEF2F0", "#5A6560")
        avgPerPerson < minTarget -> Triple("Hơi ít năng lượng", "#FEF3C7", "#92400E")
        avgPerPerson <= maxTarget -> Triple("Cân đối", "#D1FAE5", "#065F46")
        else -> Triple("Năng lượng cao", "#FEE2E2", "#991B1B")
    }

    private fun targetRangeForMealType(mealType: String): Pair<Int, Int> = when (mealType) {
        Meal.TYPE_BREAKFAST -> 250 to 550
        else -> 400 to 800
    }

    private fun buildEmptyStateCard(): View {
        val ctx = requireContext()
        val card = MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = resources.getDimensionPixelSize(R.dimen.card_gap)
            }
            radius = resources.getDimension(R.dimen.radius_lg)
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface_container_lowest))
            cardElevation = resources.getDimension(R.dimen.card_elevation)
            strokeWidth = 0
        }

        val text = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_BodyMedium)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            gravity = Gravity.CENTER
            val pad = resources.getDimensionPixelSize(R.dimen.space_xl)
            setPadding(pad, pad, pad, pad)
            text = "Chưa có món ăn nào cho bữa này.\nNhấn \"Thêm món ăn mới\" hoặc tạo gợi ý mâm cơm mẫu."
        }
        card.addView(text)
        return card
    }

    private fun buildMealCard(meal: Meal, index: Int): View {
        val ctx = requireContext()
        val padMd = resources.getDimensionPixelSize(R.dimen.space_md)
        val padSm = resources.getDimensionPixelSize(R.dimen.space_sm)
        val padXs = resources.getDimensionPixelSize(R.dimen.space_xs)

        val card = MaterialCardView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = resources.getDimensionPixelSize(R.dimen.card_gap)
            }
            radius = resources.getDimension(R.dimen.radius_lg)
            setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface_container_lowest))
            cardElevation = resources.getDimension(R.dimen.card_elevation)
            strokeWidth = 0
            isClickable = true
            isFocusable = true
        }

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padMd, padMd, padMd, padMd)
        }

        val iconSize = resources.getDimensionPixelSize(R.dimen.avatar_size_lg)
        val iconFrame = android.widget.FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                marginEnd = padMd
            }
            setBackgroundResource(R.drawable.bg_circle_icon)
        }
        val iconRes = when (index % 4) {
            0 -> R.drawable.ic_soup_ladle
            1 -> R.drawable.ic_cooking_pot
            2 -> R.drawable.ic_leaf_nutrition
            else -> R.drawable.ic_rice_bowl
        }
        val iconInnerSize = resources.getDimensionPixelSize(R.dimen.icon_size_lg)
        val iconView = ImageView(ctx).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(iconInnerSize, iconInnerSize, Gravity.CENTER)
            setImageResource(iconRes)
        }
        iconFrame.addView(iconView)
        row.addView(iconFrame)

        val content = LinearLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            orientation = LinearLayout.VERTICAL
        }

        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tvTitle = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_TitleMedium)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            text = meal.title
        }
        val tvCal = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_TitleSmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.primary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = padSm
            }
            text = "${meal.calories} kcal"
        }
        titleRow.addView(tvTitle)
        titleRow.addView(tvCal)
        content.addView(titleRow)

        val descText = meal.note.ifBlank {
            if (meal.dishes.isNotEmpty()) {
                "Thành phần: ${meal.dishes.joinToString(", ")}"
            } else {
                "Món ăn gia đình"
            }
        }
        val tvDesc = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = padXs
            }
            text = descText
        }
        content.addView(tvDesc)

        if (meal.dishes.isNotEmpty()) {
            val tagsRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = padSm
                }
            }
            val displayDishes = meal.dishes.take(3)
            displayDishes.forEach { dish ->
                val tag = TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_FamilyCare_LabelSmall)
                    setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                    setBackgroundResource(R.drawable.bg_stat_box)
                    setPadding(padSm, padXs, padSm, padXs)
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = padSm
                    }
                    text = dish
                }
                tagsRow.addView(tag)
            }
            if (meal.dishes.size > 3) {
                val moreTag = TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_FamilyCare_LabelSmall)
                    setTextColor(ContextCompat.getColor(ctx, R.color.primary))
                    setBackgroundResource(R.drawable.bg_badge_tag)
                    setPadding(padSm, padXs, padSm, padXs)
                    text = "+${meal.dishes.size - 3}"
                }
                tagsRow.addView(moreTag)
            }
            content.addView(tagsRow)
        }

        row.addView(content)
        card.addView(row)

        card.setOnClickListener {
            showMealDetailBottomSheet(meal)
        }
        return card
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

        var chosenType = existingMeal?.mealType ?: selectedMealType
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
                val isSelected = chosenType == type
                pill.setBackgroundResource(
                    if (isSelected) R.drawable.bg_btn_primary_teal else R.drawable.bg_btn_cancel_pill
                )
                pill.setTextColor(if (isSelected) selectedTextColor else unselectedTextColor)
            }
        }

        updateMealTypePills()
        btnBreakfast.setOnClickListener {
            chosenType = Meal.TYPE_BREAKFAST
            updateMealTypePills()
            updateEstimatedCaloriesUi()
        }
        btnLunch.setOnClickListener {
            chosenType = Meal.TYPE_LUNCH
            updateMealTypePills()
            updateEstimatedCaloriesUi()
        }
        btnDinner.setOnClickListener {
            chosenType = Meal.TYPE_DINNER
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

            verifyDishSafetyAndSave(
                dialog = dialog,
                btnSave = btnSave,
                title = title,
                dishes = dishes,
                note = note,
                familyMembers = familyMembers,
                caller = "NutritionFragment",
                familyId = familyId,
                currentUid = sessionManager.getUid().orEmpty(),
                familyRepository = familyRepository
            ) {
                saveMeal(familyId, existingMeal, chosenType, title, calories, dishes, note)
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
                selectedMealType = mealType
                updateTabAppearance()
                Toast.makeText(
                    requireContext(),
                    if (existingMeal == null) "Đã thêm món ăn vào thực đơn." else "Đã cập nhật món ăn.",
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

    private fun confirmDeleteMeal(meal: Meal) {
        val ctx = context ?: return
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank() || isMutating) return

        AlertDialog.Builder(ctx)
            .setTitle("Xóa món ăn")
            .setMessage("Bạn có chắc muốn xóa \"${meal.title}\" khỏi thực đơn?")
            .setPositiveButton("Xóa") { _, _ ->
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

    private fun showMealSuggestionConfigDialog() {
        val ctx = context ?: return
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            Toast.makeText(ctx, "Bạn chưa tham gia gia đình nào.", Toast.LENGTH_SHORT).show()
            return
        }
        if (isMutating) return

        val dialog = BottomSheetDialog(ctx)
        val sheetView = LayoutInflater.from(ctx).inflate(R.layout.dialog_meal_suggestion_config, null)
        dialog.setContentView(sheetView)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED

        val tvSubtitle = sheetView.findViewById<TextView>(R.id.tvSuggestConfigSubtitle)
        val btnClose = sheetView.findViewById<ImageView>(R.id.btnCloseSuggestConfig)
        val btnBreakfast = sheetView.findViewById<TextView>(R.id.btnSuggestTypeBreakfast)
        val btnLunch = sheetView.findViewById<TextView>(R.id.btnSuggestTypeLunch)
        val btnDinner = sheetView.findViewById<TextView>(R.id.btnSuggestTypeDinner)
        val btnDecrease = sheetView.findViewById<TextView>(R.id.btnSuggestDecreaseServing)
        val tvServingCount = sheetView.findViewById<TextView>(R.id.tvSuggestServingCount)
        val btnIncrease = sheetView.findViewById<TextView>(R.id.btnSuggestIncreaseServing)
        val btnQuickOne = sheetView.findViewById<TextView>(R.id.btnSuggestQuickOne)
        val btnQuickFamily = sheetView.findViewById<TextView>(R.id.btnSuggestQuickFamily)
        val tvHealthSummary = sheetView.findViewById<TextView>(R.id.tvSuggestHealthSummary)
        val btnCancel = sheetView.findViewById<TextView>(R.id.btnCancelSuggestConfig)
        val btnConfirm = sheetView.findViewById<TextView>(R.id.btnConfirmGenerateSuggestion)

        tvSubtitle.text = "Cho ngày ${formatSubtitleDate(selectedDateFlow.value)}"
        tvHealthSummary.text = buildFamilyHealthSummaryText()

        var chosenMealType = selectedMealType
        val familySize = familyMembers.size.coerceAtLeast(1)
        val maxServings = maxOf(familySize, 20)
        var chosenServingCount = familySize

        val selectedTextColor = ContextCompat.getColor(ctx, R.color.on_primary)
        val unselectedTextColor = ContextCompat.getColor(ctx, R.color.on_surface_variant)

        if (familySize > 1) {
            btnQuickFamily.visibility = View.VISIBLE
            btnQuickFamily.text = "Cả nhà ($familySize người)"
        } else {
            btnQuickFamily.visibility = View.GONE
        }

        fun updateMealTypePills() {
            listOf(
                btnBreakfast to Meal.TYPE_BREAKFAST,
                btnLunch to Meal.TYPE_LUNCH,
                btnDinner to Meal.TYPE_DINNER
            ).forEach { (pill, type) ->
                val isSelected = chosenMealType == type
                pill.setBackgroundResource(
                    if (isSelected) R.drawable.bg_btn_primary_teal else R.drawable.bg_btn_cancel_pill
                )
                pill.setTextColor(if (isSelected) selectedTextColor else unselectedTextColor)
            }
        }

        fun updateServingUi() {
            tvServingCount.text = "$chosenServingCount người"
            btnDecrease.isEnabled = chosenServingCount > 1
            btnDecrease.alpha = if (chosenServingCount > 1) 1f else 0.4f
            btnIncrease.isEnabled = chosenServingCount < maxServings
            btnIncrease.alpha = if (chosenServingCount < maxServings) 1f else 0.4f

            val isOneSelected = chosenServingCount == 1
            btnQuickOne.setBackgroundResource(
                if (isOneSelected) R.drawable.bg_btn_primary_teal else R.drawable.bg_btn_cancel_pill
            )
            btnQuickOne.setTextColor(if (isOneSelected) selectedTextColor else unselectedTextColor)

            if (familySize > 1) {
                val isFamilySelected = chosenServingCount == familySize
                btnQuickFamily.setBackgroundResource(
                    if (isFamilySelected) R.drawable.bg_btn_primary_teal else R.drawable.bg_btn_cancel_pill
                )
                btnQuickFamily.setTextColor(
                    if (isFamilySelected) selectedTextColor else unselectedTextColor
                )
            }
        }

        updateMealTypePills()
        updateServingUi()

        btnBreakfast.setOnClickListener {
            chosenMealType = Meal.TYPE_BREAKFAST
            updateMealTypePills()
        }
        btnLunch.setOnClickListener {
            chosenMealType = Meal.TYPE_LUNCH
            updateMealTypePills()
        }
        btnDinner.setOnClickListener {
            chosenMealType = Meal.TYPE_DINNER
            updateMealTypePills()
        }

        btnDecrease.setOnClickListener {
            if (chosenServingCount > 1) {
                chosenServingCount -= 1
                updateServingUi()
            }
        }
        btnIncrease.setOnClickListener {
            if (chosenServingCount < maxServings) {
                chosenServingCount += 1
                updateServingUi()
            }
        }
        btnQuickOne.setOnClickListener {
            chosenServingCount = 1
            updateServingUi()
        }
        btnQuickFamily.setOnClickListener {
            chosenServingCount = familySize
            updateServingUi()
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        btnCancel.setOnClickListener { dialog.dismiss() }
        btnConfirm.setOnClickListener {
            dialog.dismiss()
            showMealSuggestionPickerDialog(chosenMealType, chosenServingCount)
        }

        dialog.show()
    }

    private fun buildFamilyHealthSummaryText(): String {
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
        return if (alerts.isEmpty()) {
            "Chưa có ghi nhận dị ứng hoặc bệnh nền. Hệ thống sẽ gợi ý thực đơn cân đối cho gia đình."
        } else {
            "Tự động né tránh & điều chỉnh theo: ${alerts.joinToString(" • ")}"
        }
    }

    private fun showMealSuggestionPickerDialog(chosenMealType: String, chosenServingCount: Int) {
        val ctx = context ?: return
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) return

        val dialog = BottomSheetDialog(ctx)
        val sheetView = LayoutInflater.from(ctx).inflate(R.layout.dialog_meal_suggestion_picker, null)
        dialog.setContentView(sheetView)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED

        val tvMealTitle = sheetView.findViewById<TextView>(R.id.tvPickerMealTitle)
        val tvMealSubtitle = sheetView.findViewById<TextView>(R.id.tvPickerMealSubtitle)
        val btnClose = sheetView.findViewById<ImageView>(R.id.btnCloseSuggestionPicker)
        val layoutReasonBanner = sheetView.findViewById<LinearLayout>(R.id.layoutPickerReasonBanner)
        val tvReasonText = sheetView.findViewById<TextView>(R.id.tvPickerReasonText)
        val layoutLoading = sheetView.findViewById<LinearLayout>(R.id.layoutPickerLoading)
        val layoutToolbar = sheetView.findViewById<LinearLayout>(R.id.layoutPickerToolbar)
        val btnToggleSelectAll = sheetView.findViewById<TextView>(R.id.btnToggleSelectAllDishes)
        val tvSelectedCount = sheetView.findViewById<TextView>(R.id.tvSelectedDishCount)
        val scrollDishes = sheetView.findViewById<View>(R.id.scrollPickerDishes)
        val dishesContainer = sheetView.findViewById<LinearLayout>(R.id.suggestedDishesContainer)
        val tvCalorieSummary = sheetView.findViewById<TextView>(R.id.tvPickerCalorieSummary)
        val btnRegenerate = sheetView.findViewById<TextView>(R.id.btnRegenerateSuggestions)
        val btnAddSelected = sheetView.findViewById<TextView>(R.id.btnAddSelectedSuggestions)

        val dateDisplay = formatSubtitleDate(selectedDateFlow.value)
        tvMealTitle.text = "Gợi ý ${mealTypeLabel(chosenMealType)}"
        tvMealSubtitle.text = "Khẩu phần $chosenServingCount người • Ngày $dateDisplay"

        val primaryColor = ContextCompat.getColor(ctx, R.color.primary)
        val unselectedStrokeColor = Color.parseColor("#DDE5E1")
        val numberFormat = NumberFormat.getNumberInstance(Locale("vi", "VN"))

        var currentDishes: List<AiSuggestedDish> = emptyList()
        var selectedStates = BooleanArray(0)
        var isFetching = false
        var isSaving = false
        val previouslyShownTitles = mutableListOf<String>()

        fun updateSelectionSummary() {
            val total = currentDishes.size
            val selectedCount = selectedStates.count { it }
            tvSelectedCount.text = "Đã chọn $selectedCount/$total món"
            btnToggleSelectAll.text = if (total > 0 && selectedCount == total) {
                "Bỏ chọn tất cả"
            } else {
                "Chọn tất cả"
            }
            btnAddSelected.text = "Thêm $selectedCount món đã chọn"

            val existingMealCalories = currentMeals
                .filter { it.mealType == chosenMealType }
                .sumOf { it.calories }
            val selectedCalories = currentDishes.filterIndexed { index, _ ->
                index < selectedStates.size && selectedStates[index]
            }.sumOf { it.perPersonCalories * chosenServingCount }
            val projectedTotal = existingMealCalories + selectedCalories
            val safeServing = chosenServingCount.coerceAtLeast(1)
            val projectedAvg = projectedTotal / safeServing
            val (minTarget, maxTarget) = targetRangeForMealType(chosenMealType)
            val (projectedStatus, _, textHex) = classifyCalorieStatus(
                hasMeals = projectedTotal > 0,
                avgPerPerson = projectedAvg,
                minTarget = minTarget,
                maxTarget = maxTarget
            )
            tvCalorieSummary.text =
                "Đã có: $existingMealCalories kcal + Chọn thêm: $selectedCalories kcal = $projectedTotal kcal (~$projectedAvg kcal/người • $projectedStatus)"
            tvCalorieSummary.setTextColor(Color.parseColor(textHex))
        }

        fun setPickerLoading(loading: Boolean) {
            isFetching = loading
            layoutLoading.visibility = if (loading) View.VISIBLE else View.GONE
            layoutReasonBanner.visibility = if (loading) View.GONE else View.VISIBLE
            layoutToolbar.visibility = if (loading) View.GONE else View.VISIBLE
            scrollDishes.visibility = if (loading) View.GONE else View.VISIBLE
            tvCalorieSummary.visibility = if (loading) View.GONE else View.VISIBLE
            btnRegenerate.isEnabled = !loading && !isSaving
            btnAddSelected.isEnabled = !loading && !isSaving
            btnRegenerate.alpha = if (loading || isSaving) 0.5f else 1f
            btnAddSelected.alpha = if (loading || isSaving) 0.5f else 1f
        }

        fun renderSuggestedDishes(menu: AiSuggestedMenu) {
            currentDishes = menu.dishes
            selectedStates = BooleanArray(currentDishes.size) { true }
            tvReasonText.text = menu.summaryReason.ifBlank {
                "Thực đơn mẫu đã lọc an toàn theo dị ứng gia đình"
            }

            dishesContainer.removeAllViews()
            val inflater = LayoutInflater.from(ctx)
            val checkBoxes = mutableListOf<CheckBox>()
            val cards = mutableListOf<MaterialCardView>()

            currentDishes.forEachIndexed { index, dish ->
                val itemView = inflater.inflate(R.layout.item_suggested_meal_choice, dishesContainer, false)
                val card = itemView.findViewById<MaterialCardView>(R.id.cardSuggestedDish)
                val cbSelected = itemView.findViewById<CheckBox>(R.id.cbDishSelected)
                val tvDishTitle = itemView.findViewById<TextView>(R.id.tvSuggestedDishTitle)
                val tvDishCalories = itemView.findViewById<TextView>(R.id.tvSuggestedDishCalories)
                val tvDishPerPerson = itemView.findViewById<TextView>(R.id.tvSuggestedDishPerPerson)
                val tvDishIngredients = itemView.findViewById<TextView>(R.id.tvSuggestedDishIngredients)
                val tvDishNote = itemView.findViewById<TextView>(R.id.tvSuggestedDishNote)

                val totalCalories = dish.perPersonCalories * chosenServingCount
                tvDishTitle.text = dish.title
                tvDishCalories.text = "${numberFormat.format(totalCalories)} kcal"
                tvDishPerPerson.text =
                    "${numberFormat.format(dish.perPersonCalories)} kcal/người × $chosenServingCount người"
                tvDishIngredients.text = if (dish.ingredients.isNotEmpty()) {
                    "Nguyên liệu: ${dish.ingredients.joinToString(", ")}"
                } else {
                    "Nguyên liệu: Theo khẩu phần gia đình"
                }
                if (dish.note.isNotBlank()) {
                    tvDishNote.visibility = View.VISIBLE
                    tvDishNote.text = dish.note
                } else {
                    tvDishNote.visibility = View.GONE
                }

                fun applyCardVisual(checked: Boolean) {
                    card.strokeColor = if (checked) primaryColor else unselectedStrokeColor
                }

                cbSelected.isChecked = true
                applyCardVisual(true)

                cbSelected.setOnCheckedChangeListener { _, isChecked ->
                    selectedStates[index] = isChecked
                    applyCardVisual(isChecked)
                    updateSelectionSummary()
                }
                card.setOnClickListener {
                    cbSelected.isChecked = !cbSelected.isChecked
                }

                checkBoxes.add(cbSelected)
                cards.add(card)
                dishesContainer.addView(itemView)
            }

            btnToggleSelectAll.setOnClickListener {
                val selectAll = selectedStates.count { it } < currentDishes.size
                checkBoxes.forEachIndexed { idx, cb ->
                    if (cb.isChecked != selectAll) {
                        cb.isChecked = selectAll
                    } else {
                        selectedStates[idx] = selectAll
                        cards[idx].strokeColor = if (selectAll) primaryColor else unselectedStrokeColor
                    }
                }
                updateSelectionSummary()
            }

            updateSelectionSummary()
            setPickerLoading(false)
        }

        fun loadSuggestions() {
            if (isFetching || isSaving) return
            setPickerLoading(true)

            val locale = Locale.getDefault()
            val existingMealsForTargetType = currentMeals.filter { it.mealType == chosenMealType }
            val existingMealCalories = existingMealsForTargetType.sumOf { it.calories }
            val otherMealsSameDay = currentMeals
                .filter { it.mealType != chosenMealType }
                .map { it.title.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            val normalizedExistingNames = (
                existingMealsForTargetType.flatMap { meal -> listOf(meal.title) + meal.dishes } +
                    previouslyShownTitles
                )
                .map { it.trim().lowercase(locale) }
                .filter { it.isNotEmpty() }
                .toSet()

            viewLifecycleOwner.lifecycleScope.launch {
                val aiResult = NutritionAiAdvisor.suggestMenuForFamily(
                    mealType = chosenMealType,
                    members = familyMembers,
                    existingMeals = existingMealsForTargetType,
                    existingCalories = existingMealCalories,
                    servingCount = chosenServingCount,
                    otherDayMealTitles = otherMealsSameDay,
                    previouslyShownTitles = previouslyShownTitles
                )
                if (!isAdded || view == null || !dialog.isShowing) return@launch

                val aiMenu = aiResult.getOrNull()
                if (aiMenu != null && aiMenu.dishes.isNotEmpty()) {
                    renderSuggestedDishes(aiMenu)
                    return@launch
                }

                val fallbackMenu = buildFallbackSuggestedMenu(
                    mealType = chosenMealType,
                    existingMeals = existingMealsForTargetType,
                    existingCalories = existingMealCalories,
                    servingCount = chosenServingCount,
                    normalizedExistingNames = normalizedExistingNames,
                    otherDayMealTitles = otherMealsSameDay
                )
                if (fallbackMenu == null || fallbackMenu.dishes.isEmpty()) {
                    setPickerLoading(false)
                    layoutReasonBanner.visibility = View.GONE
                    layoutToolbar.visibility = View.GONE
                    tvCalorieSummary.visibility = View.GONE
                    Toast.makeText(
                        requireContext(),
                        "Không tìm thấy mâm cơm mẫu phù hợp với toàn bộ dị ứng của gia đình. Vui lòng thêm món thủ công.",
                        Toast.LENGTH_LONG
                    ).show()
                    dialog.dismiss()
                    return@launch
                }

                renderSuggestedDishes(fallbackMenu)
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }

        btnRegenerate.setOnClickListener {
            if (isFetching || isSaving) return@setOnClickListener
            currentDishes.forEach { dish ->
                val title = dish.title.trim()
                if (title.isNotEmpty() && title !in previouslyShownTitles) {
                    previouslyShownTitles.add(title)
                }
            }
            loadSuggestions()
        }

        btnAddSelected.setOnClickListener {
            if (isFetching || isSaving) return@setOnClickListener
            val pickedDishes = currentDishes.filterIndexed { index, _ ->
                index < selectedStates.size && selectedStates[index]
            }
            if (pickedDishes.isEmpty()) {
                Toast.makeText(ctx, "Vui lòng chọn ít nhất 1 món.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            isSaving = true
            btnAddSelected.isEnabled = false
            btnRegenerate.isEnabled = false
            btnAddSelected.alpha = 0.6f
            btnRegenerate.alpha = 0.6f
            btnAddSelected.text = "Đang thêm..."

            val dateKey = selectedDateFlow.value
            val uid = sessionManager.getUid().orEmpty()

            viewLifecycleOwner.lifecycleScope.launch {
                var successCount = 0
                var lastError: Throwable? = null

                for (dish in pickedDishes) {
                    val noteParts = buildList {
                        if (dish.note.isNotBlank()) add(dish.note)
                        add("Khẩu phần $chosenServingCount người")
                    }
                    val meal = Meal(
                        date = dateKey,
                        mealType = chosenMealType,
                        title = dish.title,
                        calories = dish.perPersonCalories * chosenServingCount,
                        dishes = dish.ingredients,
                        note = noteParts.joinToString(" • "),
                        createdBy = uid
                    )
                    mealRepository.addMeal(familyId, meal)
                        .onSuccess { successCount++ }
                        .onFailure { lastError = it }
                }

                if (!isAdded || view == null) return@launch

                if (successCount > 0) {
                    if (chosenMealType != selectedMealType) {
                        selectedMealType = chosenMealType
                        updateTabAppearance()
                        renderMealsForSelectedType()
                    }
                    if (dialog.isShowing) {
                        dialog.dismiss()
                    }
                    Toast.makeText(
                        requireContext(),
                        "Đã thêm $successCount món vào thực đơn",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    isSaving = false
                    btnAddSelected.isEnabled = true
                    btnRegenerate.isEnabled = true
                    btnAddSelected.alpha = 1f
                    btnRegenerate.alpha = 1f
                    updateSelectionSummary()
                    Toast.makeText(
                        requireContext(),
                        lastError?.localizedMessage ?: "Không thể lưu thực đơn gợi ý.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        dialog.show()
        loadSuggestions()
    }

    private fun buildFallbackSuggestedMenu(
        mealType: String,
        existingMeals: List<Meal>,
        existingCalories: Int,
        servingCount: Int,
        normalizedExistingNames: Set<String>,
        otherDayMealTitles: List<String>
    ): AiSuggestedMenu? {
        val setsForType = SAMPLE_MENU_BANK[mealType].orEmpty()
        val allergyKeywords = collectExpandedAllergyKeywords()

        val safeSets = if (allergyKeywords.isEmpty()) {
            setsForType
        } else {
            setsForType.filterNot { set -> setMatchesAllergies(set, allergyKeywords) }
        }
        if (safeSets.isEmpty()) return null

        val locale = Locale.getDefault()
        val allSafeItems = safeSets
            .flatMap { it.items }
            .distinctBy { it.title.trim().lowercase(locale) }
        if (allSafeItems.isEmpty()) return null

        fun matchesAnyName(item: SampleMealItem, names: Set<String>): Boolean {
            if (names.isEmpty()) return false
            if (item.title.trim().lowercase(locale) in names) return true
            return item.dishes.any { it.trim().lowercase(locale) in names }
        }

        val strictExistingNames = existingMeals
            .flatMap { meal -> listOf(meal.title) + meal.dishes }
            .map { it.trim().lowercase(locale) }
            .filter { it.isNotEmpty() }
            .toSet()

        val nonDuplicateItems = allSafeItems
            .filterNot { matchesAnyName(it, normalizedExistingNames) }
            .ifEmpty { allSafeItems.filterNot { matchesAnyName(it, strictExistingNames) } }
        if (nonDuplicateItems.isEmpty()) return null

        val otherDayNormalized = otherDayMealTitles
            .map { it.trim().lowercase(locale) }
            .filter { it.isNotEmpty() }
            .toSet()
        val preferredItems = nonDuplicateItems
            .filterNot { matchesAnyName(it, otherDayNormalized) }
            .ifEmpty { nonDuplicateItems }

        val offset = sampleSetCursor % preferredItems.size
        sampleSetCursor++
        val rotatedItems = preferredItems.drop(offset) + preferredItems.take(offset)

        val safeServingCount = servingCount.coerceAtLeast(1)
        val (minTarget, maxTarget) = targetRangeForMealType(mealType)
        val midTargetPerPerson = (minTarget + maxTarget) / 2
        val targetTotalKcal = midTargetPerPerson * safeServingCount
        val remainingKcal = (targetTotalKcal - existingCalories).coerceAtLeast(0)

        val pickedItems = if (existingMeals.isEmpty()) {
            rotatedItems.take(3)
        } else if (remainingKcal == 0) {
            listOf(rotatedItems.minByOrNull { it.calories } ?: rotatedItems.first())
        } else {
            val selected = mutableListOf<SampleMealItem>()
            var accumulatedKcal = 0
            for (item in rotatedItems) {
                if (selected.size >= 3) break
                val itemTotalKcal = item.calories * safeServingCount
                if (selected.isEmpty() || accumulatedKcal + itemTotalKcal <= remainingKcal) {
                    selected.add(item)
                    accumulatedKcal += itemTotalKcal
                }
            }
            selected
        }

        val summaryReason = when {
            existingMeals.isEmpty() ->
                "Thực đơn mẫu đã lọc an toàn theo dị ứng gia đình"
            existingCalories >= minTarget * safeServingCount ->
                "Bữa ăn hiện đã có $existingCalories kcal (đủ năng lượng). Gợi ý thêm món mẫu nhẹ, không trùng và an toàn dị ứng gia đình."
            else ->
                "Bữa ăn đã có $existingCalories kcal. Gợi ý thêm món mẫu bổ sung để cân đối năng lượng và an toàn dị ứng gia đình."
        }

        return AiSuggestedMenu(
            summaryReason = summaryReason,
            dishes = pickedItems.map { item ->
                AiSuggestedDish(
                    title = item.title,
                    perPersonCalories = item.calories,
                    ingredients = item.dishes,
                    note = item.note
                )
            }
        )
    }

    private fun collectExpandedAllergyKeywords(): Set<String> {
        val raw = familyMembers
            .flatMap { it.healthProfile.allergies }
            .map { it.trim().lowercase(Locale.getDefault()) }
            .filter { it.isNotEmpty() }
        return NutritionAiAdvisor.expandAllergyTerms(raw)
    }

    private fun setMatchesAllergies(set: SampleMealSet, allergyKeywords: Set<String>): Boolean {
        val combinedText = NutritionAiAdvisor.normalizeForMatch(
            buildString {
                append(set.allergens.joinToString(" "))
                append(' ')
                set.items.forEach { item ->
                    append(item.title).append(' ')
                    append(item.dishes.joinToString(" ")).append(' ')
                    append(item.note).append(' ')
                }
            }
        )

        return allergyKeywords.any { keyword -> NutritionAiAdvisor.containsWholeTerm(combinedText, keyword) }
    }

    private fun setLoading(loading: Boolean) {
        isMutating = loading
        btnApplyMenu.isEnabled = !loading
        btnChangeMenu.isEnabled = !loading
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

    private data class SampleMealItem(
        val title: String,
        val calories: Int,
        val dishes: List<String>,
        val note: String
    )

    private data class SampleMealSet(
        val allergens: Set<String>,
        val items: List<SampleMealItem>
    )

    companion object {
        private val SAMPLE_MENU_BANK: Map<String, List<SampleMealSet>> = mapOf(
            Meal.TYPE_BREAKFAST to listOf(
                SampleMealSet(
                    allergens = setOf("thịt bò", "đậu nành"),
                    items = listOf(
                        SampleMealItem(
                            title = "Phở bò tái chín ít béo",
                            calories = 280,
                            dishes = listOf("Bánh phở", "Thịt bò thăn", "Hành lá, gừng"),
                            note = "Nước dùng ninh xương trong, ít muối, ấm bụng buổi sáng."
                        ),
                        SampleMealItem(
                            title = "Sữa đậu nành ấm ít đường",
                            calories = 80,
                            dishes = listOf("Đậu nành nguyên chất", "Đường phèn nhẹ"),
                            note = "Bổ sung đạm thực vật nhẹ nhàng."
                        ),
                        SampleMealItem(
                            title = "Chuối tiêu chín tráng miệng",
                            calories = 60,
                            dishes = listOf("Chuối chín", "Kali", "Chất xơ"),
                            note = "Hỗ trợ tiêu hóa và ổn định huyết áp buổi sáng."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("thịt heo", "hạt"),
                    items = listOf(
                        SampleMealItem(
                            title = "Cháo thịt bằm cà rốt hạt sen",
                            calories = 250,
                            dishes = listOf("Gạo tẻ", "Thịt nạc băm", "Cà rốt", "Hạt sen"),
                            note = "Nấu mềm nhừ, dễ tiêu hóa cho người lớn tuổi và trẻ nhỏ."
                        ),
                        SampleMealItem(
                            title = "Sữa hạt óc chó hạnh nhân",
                            calories = 95,
                            dishes = listOf("Óc chó", "Hạnh nhân", "Sữa hạt"),
                            note = "Không lactose, giàu Omega-3 thực vật."
                        ),
                        SampleMealItem(
                            title = "Táo đỏ cắt lát",
                            calories = 55,
                            dishes = listOf("Táo tươi", "Vitamin C", "Chất xơ"),
                            note = "Thanh mát, bổ sung vitamin tự nhiên."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("hải sản", "cua", "tôm"),
                    items = listOf(
                        SampleMealItem(
                            title = "Bún riêu cua đồng đậu hũ",
                            calories = 290,
                            dishes = listOf("Bún tươi", "Cua đồng", "Đậu phụ", "Cà chua"),
                            note = "Giàu canxi tự nhiên từ cua đồng, ăn kèm rau sống."
                        ),
                        SampleMealItem(
                            title = "Trà hoa cúc táo đỏ ấm",
                            calories = 30,
                            dishes = listOf("Hoa cúc", "Táo đỏ"),
                            note = "Thanh nhiệt, thư giãn tinh thần."
                        ),
                        SampleMealItem(
                            title = "Đu đủ chín",
                            calories = 60,
                            dishes = listOf("Đu đủ", "Beta-carotene"),
                            note = "Giúp tiêu hóa tốt sau bữa sáng."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("trứng", "sữa"),
                    items = listOf(
                        SampleMealItem(
                            title = "Bánh mì nguyên cám trứng ốp la",
                            calories = 260,
                            dishes = listOf("Bánh mì nguyên cám", "Trứng gà", "Xà lách, cà chua"),
                            note = "Cung cấp tinh bột chậm và đạm dễ hấp thu."
                        ),
                        SampleMealItem(
                            title = "Sữa chua không đường hạt chia",
                            calories = 90,
                            dishes = listOf("Sữa chua", "Hạt chia"),
                            note = "Tốt cho hệ vi sinh đường ruột."
                        ),
                        SampleMealItem(
                            title = "Ổi giòn ít hạt",
                            calories = 50,
                            dishes = listOf("Ổi tươi", "Vitamin C"),
                            note = "Giàu chất xơ, ít đường."
                        )
                    )
                )
            ),
            Meal.TYPE_LUNCH to listOf(
                SampleMealSet(
                    allergens = setOf("thịt heo", "trứng"),
                    items = listOf(
                        SampleMealItem(
                            title = "Thịt heo kho trứng cút mềm",
                            calories = 320,
                            dishes = listOf("Thịt nạc vai", "Trứng cút", "Nước dừa tươi"),
                            note = "Kho nhừ giảm mặn, phù hợp mọi lứa tuổi."
                        ),
                        SampleMealItem(
                            title = "Canh bí đỏ nấu thịt bằm",
                            calories = 165,
                            dishes = listOf("Bí đỏ", "Thịt nạc băm", "Hành ngò"),
                            note = "Ngọt tự nhiên, giàu vitamin A tốt cho mắt."
                        ),
                        SampleMealItem(
                            title = "Cải thìa luộc chấm nước tương tỏi",
                            calories = 85,
                            dishes = listOf("Cải thìa", "Tỏi băm", "Nước tương nhạt"),
                            note = "Thanh đạm, bổ sung chất xơ hòa tan."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("hải sản", "cá"),
                    items = listOf(
                        SampleMealItem(
                            title = "Cá lóc kho tộ ít muối",
                            calories = 290,
                            dishes = listOf("Cá lóc đồng", "Hành tím", "Tiêu xanh"),
                            note = "Giàu đạm dễ tiêu, ít chất béo bão hòa."
                        ),
                        SampleMealItem(
                            title = "Canh chua cá lóc bông điên điển",
                            calories = 180,
                            dishes = listOf("Cá lóc", "Cà chua", "Dứa, giá đỗ"),
                            note = "Chua thanh kích thích vị giác bữa trưa."
                        ),
                        SampleMealItem(
                            title = "Rau muống xào tỏi ít dầu",
                            calories = 110,
                            dishes = listOf("Rau muống", "Tỏi", "Dầu ô liu"),
                            note = "Xào nhanh giữ độ giòn và vitamin."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("thịt gà"),
                    items = listOf(
                        SampleMealItem(
                            title = "Ức gà áp chảo sốt gừng mật ong",
                            calories = 285,
                            dishes = listOf("Ức gà", "Gừng tươi", "Mật ong"),
                            note = "Giàu đạm nạc, ít mỡ, tốt cho người kiểm soát cân nặng."
                        ),
                        SampleMealItem(
                            title = "Canh rau ngót nấu thịt bằm",
                            calories = 140,
                            dishes = listOf("Rau ngót", "Thịt nạc băm"),
                            note = "Mát gan, thanh nhiệt cơ thể."
                        ),
                        SampleMealItem(
                            title = "Đậu que xào nấm đông cô",
                            calories = 120,
                            dishes = listOf("Đậu que", "Nấm đông cô", "Cà rốt"),
                            note = "Giàu chất xơ và khoáng chất thực vật."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("hải sản", "tôm", "thịt heo"),
                    items = listOf(
                        SampleMealItem(
                            title = "Tôm rim thịt ba chỉ ít đường",
                            calories = 340,
                            dishes = listOf("Tôm sú", "Thịt ba chỉ", "Hành lá"),
                            note = "Đậm đà đưa cơm, giàu canxi và đạm."
                        ),
                        SampleMealItem(
                            title = "Canh bầu nấu tôm tươi",
                            calories = 145,
                            dishes = listOf("Bầu non", "Tôm băm", "Ngò rí"),
                            note = "Thanh mát, dễ nuốt cho người cao tuổi."
                        ),
                        SampleMealItem(
                            title = "Cải ngọt luộc gừng",
                            calories = 75,
                            dishes = listOf("Cải ngọt", "Gừng lát"),
                            note = "Giảm dầu mỡ, hỗ trợ tiêu hóa."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("đậu nành"),
                    items = listOf(
                        SampleMealItem(
                            title = "Đậu phụ nhồi thịt sốt cà chua",
                            calories = 295,
                            dishes = listOf("Đậu phụ non", "Thịt nạc", "Cà chua, mộc nhĩ"),
                            note = "Mềm mịn, kết hợp đạm động vật và thực vật."
                        ),
                        SampleMealItem(
                            title = "Canh mướp hương nấu nấm rơm",
                            calories = 115,
                            dishes = listOf("Mướp hương", "Nấm rơm", "Hành ngò"),
                            note = "Ngọt thanh tự nhiên, không dầu mỡ."
                        ),
                        SampleMealItem(
                            title = "Bông cải xanh luộc",
                            calories = 90,
                            dishes = listOf("Bông cải xanh", "Cà rốt"),
                            note = "Giàu vitamin C và chất chống oxy hóa."
                        )
                    )
                )
            ),
            Meal.TYPE_DINNER to listOf(
                SampleMealSet(
                    allergens = setOf("thịt bò"),
                    items = listOf(
                        SampleMealItem(
                            title = "Thịt bò xào bông cải xanh",
                            calories = 275,
                            dishes = listOf("Thịt bò thăn", "Bông cải xanh", "Tỏi"),
                            note = "Giàu sắt và vitamin C giúp hấp thu tốt."
                        ),
                        SampleMealItem(
                            title = "Canh sườn hầm củ sen",
                            calories = 210,
                            dishes = listOf("Sườn non", "Củ sen", "Cà rốt"),
                            note = "Nấu nhạt thanh đạm, tốt cho giấc ngủ."
                        ),
                        SampleMealItem(
                            title = "Rau lang luộc chấm mè",
                            calories = 95,
                            dishes = listOf("Rau lang", "Mè rang"),
                            note = "Nhuận tràng, nhẹ bụng buổi tối."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("hải sản", "cá", "rong biển"),
                    items = listOf(
                        SampleMealItem(
                            title = "Cá hồi áp chảo sốt chanh dây",
                            calories = 310,
                            dishes = listOf("Phi lê cá hồi", "Chanh dây", "Măng tây"),
                            note = "Giàu Omega-3 tốt cho tim mạch và trí não."
                        ),
                        SampleMealItem(
                            title = "Canh rong biển đậu phụ non",
                            calories = 135,
                            dishes = listOf("Rong biển", "Đậu phụ non", "Gừng"),
                            note = "Nhẹ bụng, giàu khoáng chất."
                        ),
                        SampleMealItem(
                            title = "Salad dưa leo cà chua bi",
                            calories = 80,
                            dishes = listOf("Dưa leo", "Cà chua bi", "Dầu giấm nhẹ"),
                            note = "Tươi mát, ít calo cho bữa tối."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("trứng", "thịt heo"),
                    items = listOf(
                        SampleMealItem(
                            title = "Trứng hấp thịt bằm nấm hương",
                            calories = 250,
                            dishes = listOf("Trứng gà", "Thịt nạc băm", "Nấm hương"),
                            note = "Mềm mịn, ít dầu mỡ, dễ tiêu hóa buổi tối."
                        ),
                        SampleMealItem(
                            title = "Canh cải thảo cuộn thịt",
                            calories = 175,
                            dishes = listOf("Cải thảo", "Thịt băm", "Hành lá"),
                            note = "Thanh ngọt, không gây nặng bụng trước khi ngủ."
                        ),
                        SampleMealItem(
                            title = "Đậu bắp luộc",
                            calories = 75,
                            dishes = listOf("Đậu bắp", "Chất xơ hòa tan"),
                            note = "Hỗ trợ kiểm soát đường huyết."
                        )
                    )
                ),
                SampleMealSet(
                    allergens = setOf("thịt gà", "trứng"),
                    items = listOf(
                        SampleMealItem(
                            title = "Gà hấp lá chanh bỏ da",
                            calories = 265,
                            dishes = listOf("Thịt gà ta", "Lá chanh", "Gừng"),
                            note = "Ít béo, giữ trọn vị ngọt tự nhiên."
                        ),
                        SampleMealItem(
                            title = "Canh bí đao nấu gừng",
                            calories = 110,
                            dishes = listOf("Bí đao", "Gừng thái sợi", "Ngò rí"),
                            note = "Thanh mát, giảm tích nước."
                        ),
                        SampleMealItem(
                            title = "Mướp đắng xào trứng",
                            calories = 145,
                            dishes = listOf("Mướp đắng", "Trứng gà"),
                            note = "Hỗ trợ thanh nhiệt và ổn định đường huyết."
                        )
                    )
                )
            )
        )
    }
}

internal fun Fragment.verifyDishSafetyAndSave(
    dialog: BottomSheetDialog,
    btnSave: TextView,
    title: String,
    dishes: List<String>,
    note: String,
    familyMembers: List<FamilyMember>,
    caller: String = "Unknown",
    familyId: String = "",
    currentUid: String = "",
    familyRepository: FamilyRepository? = null,
    onConfirmSave: () -> Unit
) {
    val originalSaveText = btnSave.text
    btnSave.isEnabled = false
    btnSave.text = "Đang kiểm tra sức khỏe..."

    viewLifecycleOwner.lifecycleScope.launch {
        val needsFallbackFetch = familyMembers.isEmpty() ||
            (currentUid.isNotBlank() && familyMembers.none { it.uid == currentUid })

        val effectiveMembers = if (needsFallbackFetch && familyId.isNotBlank() && familyRepository != null) {
            try {
                val fetched = familyRepository.fetchFamilyMembers(familyId).getOrNull().orEmpty()
                if (fetched.isNotEmpty()) {
                    Log.d(
                        "NutritionAiDebug",
                        "caller=$caller fallbackFetch success: fetchedCount=${fetched.size}"
                    )
                    fetched
                } else {
                    familyMembers
                }
            } catch (e: Exception) {
                Log.w(
                    "NutritionAiDebug",
                    "caller=$caller fallbackFetch failed: ${e.message}",
                    e
                )
                familyMembers
            }
        } else {
            familyMembers
        }

        val assessment = NutritionAiAdvisor.checkDishHealthSafety(
            dishTitle = title,
            ingredients = dishes,
            note = note,
            members = effectiveMembers,
            caller = caller
        ).getOrElse {
            NutritionAiAdvisor.buildLocalAllergyFallback(
                dishTitle = title,
                ingredients = dishes,
                note = note,
                members = effectiveMembers
            )
        }

        Log.d(
            "NutritionAiDebug",
            "caller=$caller verifyDishSafetyAndSave result: membersCount=${effectiveMembers.size}, isSafe=${assessment.isSafe}, affected=${assessment.affectedMembers.size}"
        )

        if (!isAdded || view == null || !dialog.isShowing) return@launch

        btnSave.isEnabled = true
        btnSave.text = originalSaveText

        if (assessment.isSafe) {
            dialog.dismiss()
            onConfirmSave()
            return@launch
        }

        val ctx = context ?: return@launch
        val details = buildString {
            append("Món \"$title\" có thể không phù hợp với một số thành viên:\n\n")
            if (assessment.affectedMembers.isNotEmpty()) {
                assessment.affectedMembers.forEach { affected ->
                    val issueTag = if (affected.issueType == NutritionAiAdvisor.ISSUE_ALLERGY) {
                        "[Dị ứng]"
                    } else {
                        "[Bệnh nền]"
                    }
                    append("• ${affected.memberName} $issueTag: ${affected.reason}\n")
                }
            }
            if (assessment.advice.isNotBlank()) {
                append("\nGợi ý điều chỉnh: ${assessment.advice}\n")
            }
            append("\nLưu ý: Thông tin chỉ mang tính tham khảo dinh dưỡng, không thay thế chỉ định của bác sĩ.")
        }

        AlertDialog.Builder(ctx)
            .setTitle("Cảnh báo sức khỏe gia đình")
            .setMessage(details)
            .setPositiveButton("Vẫn lưu món") { _, _ ->
                dialog.dismiss()
                onConfirmSave()
            }
            .setNegativeButton("Quay lại sửa", null)
            .show()
    }
}
