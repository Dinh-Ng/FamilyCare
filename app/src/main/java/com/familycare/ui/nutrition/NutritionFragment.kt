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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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
            addSuggestedSampleMealSet()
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

    @OptIn(ExperimentalCoroutinesApi::class)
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
                    selectedDateFlow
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
        val (label, bgHex, textHex) = when {
            !hasMeals -> Triple("Chưa có món", "#EEF2F0", "#5A6560")
            avgPerPerson < minTarget -> Triple("Hơi ít năng lượng", "#FEF3C7", "#92400E")
            avgPerPerson <= maxTarget -> Triple("Cân đối", "#D1FAE5", "#065F46")
            else -> Triple("Năng lượng cao", "#FEE2E2", "#991B1B")
        }

        tvStatusBadge.text = label
        tvStatusBadge.setTextColor(Color.parseColor(textHex))
        val radiusPx = resources.getDimension(R.dimen.radius_lg)
        tvStatusBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(Color.parseColor(bgHex))
        }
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
                familyMembers = familyMembers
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

    private fun addSuggestedSampleMealSet() {
        val ctx = context ?: return
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            Toast.makeText(ctx, "Bạn chưa tham gia gia đình nào.", Toast.LENGTH_SHORT).show()
            return
        }
        if (isMutating) return

        val existingDayTitles = currentMeals
            .map { it.title.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val dateKey = selectedDateFlow.value
        val uid = sessionManager.getUid().orEmpty()
        val memberCount = familyMembers.size.coerceAtLeast(1)
        val originalButtonText = btnChangeMenu.text

        setLoading(true)
        btnChangeMenu.text = "AI đang gợi ý thực đơn..."

        viewLifecycleOwner.lifecycleScope.launch {
            val aiResult = NutritionAiAdvisor.suggestMenuForFamily(
                mealType = selectedMealType,
                members = familyMembers,
                existingTitles = existingDayTitles
            )

            if (!isAdded || view == null) return@launch

            val aiMenu = aiResult.getOrNull()
            if (aiMenu != null && aiMenu.dishes.isNotEmpty()) {
                var successCount = 0
                var lastError: Throwable? = null

                for (dish in aiMenu.dishes) {
                    val noteParts = buildList {
                        if (dish.note.isNotBlank()) add(dish.note)
                        if (aiMenu.summaryReason.isNotBlank()) add(aiMenu.summaryReason)
                        add("Gợi ý tham khảo dinh dưỡng")
                    }
                    val meal = Meal(
                        date = dateKey,
                        mealType = selectedMealType,
                        title = dish.title,
                        calories = dish.perPersonCalories * memberCount,
                        dishes = dish.ingredients,
                        note = noteParts.joinToString(" • "),
                        createdBy = uid
                    )
                    mealRepository.addMeal(familyId, meal)
                        .onSuccess { successCount++ }
                        .onFailure { lastError = it }
                }

                if (!isAdded || view == null) return@launch
                setLoading(false)
                btnChangeMenu.text = originalButtonText

                if (successCount > 0) {
                    Toast.makeText(
                        requireContext(),
                        "AI đã gợi ý $successCount món cho ${mealTypeLabel(selectedMealType).lowercase()}.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        requireContext(),
                        lastError?.localizedMessage ?: "Không thể lưu thực đơn gợi ý.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return@launch
            }

            // Fallback về SAMPLE_MENU_BANK + bộ lọc từ khóa dị ứng hiện có
            addFallbackSampleMealSet(familyId, originalButtonText)
        }
    }

    private suspend fun addFallbackSampleMealSet(familyId: String, originalButtonText: CharSequence) {
        val setsForType = SAMPLE_MENU_BANK[selectedMealType].orEmpty()
        val allergyKeywords = collectExpandedAllergyKeywords()

        val safeSets = if (allergyKeywords.isEmpty()) {
            setsForType
        } else {
            setsForType.filterNot { set -> setMatchesAllergies(set, allergyKeywords) }
        }

        if (safeSets.isEmpty()) {
            setLoading(false)
            btnChangeMenu.text = originalButtonText
            Toast.makeText(
                requireContext(),
                "Không tìm thấy mâm cơm mẫu phù hợp với toàn bộ dị ứng của gia đình. Vui lòng thêm món thủ công.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val existingTitles = currentMeals
            .filter { it.mealType == selectedMealType }
            .map { it.title.lowercase(Locale.getDefault()) }
            .toSet()

        val nonDuplicateSets = safeSets.filter { set ->
            set.items.none { it.title.lowercase(Locale.getDefault()) in existingTitles }
        }
        val pool = nonDuplicateSets.ifEmpty { safeSets }
        val chosenSet = pool[sampleSetCursor % pool.size]
        sampleSetCursor++

        val dateKey = selectedDateFlow.value
        val uid = sessionManager.getUid().orEmpty()
        val memberCount = familyMembers.size.coerceAtLeast(1)
        val hasAllergies = familyMembers.any { it.healthProfile.allergies.any { a -> a.isNotBlank() } }

        var successCount = 0
        var lastError: Throwable? = null

        for (item in chosenSet.items) {
            val finalNote = if (hasAllergies) {
                "${item.note} • Đã lọc an toàn theo dị ứng gia đình"
            } else {
                item.note
            }
            val meal = Meal(
                date = dateKey,
                mealType = selectedMealType,
                title = item.title,
                calories = item.calories * memberCount,
                dishes = item.dishes,
                note = finalNote,
                createdBy = uid
            )
            mealRepository.addMeal(familyId, meal)
                .onSuccess { successCount++ }
                .onFailure { lastError = it }
        }

        if (!isAdded || view == null) return
        setLoading(false)
        btnChangeMenu.text = originalButtonText

        if (successCount > 0) {
            val suffix = if (hasAllergies) " (đã lọc an toàn dị ứng)" else ""
            Toast.makeText(
                requireContext(),
                "Đã dùng thực đơn mẫu dự phòng ($successCount món) cho ${mealTypeLabel(selectedMealType).lowercase()}$suffix.",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            Toast.makeText(
                requireContext(),
                lastError?.localizedMessage ?: "Không thể thêm gợi ý thực đơn.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun collectExpandedAllergyKeywords(): Set<String> {
        val raw = familyMembers
            .flatMap { it.healthProfile.allergies }
            .map { it.trim().lowercase(Locale.getDefault()) }
            .filter { it.isNotEmpty() }
        return NutritionAiAdvisor.expandAllergyTerms(raw)
    }

    private fun setMatchesAllergies(set: SampleMealSet, allergyKeywords: Set<String>): Boolean {
        val combinedText = buildString {
            append(set.allergens.joinToString(" "))
            append(' ')
            set.items.forEach { item ->
                append(item.title).append(' ')
                append(item.dishes.joinToString(" ")).append(' ')
                append(item.note).append(' ')
            }
        }.lowercase(Locale.getDefault())

        return allergyKeywords.any { keyword -> combinedText.contains(keyword) }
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
    onConfirmSave: () -> Unit
) {
    val originalSaveText = btnSave.text
    btnSave.isEnabled = false
    btnSave.text = "Đang kiểm tra sức khỏe..."

    viewLifecycleOwner.lifecycleScope.launch {
        val assessment = NutritionAiAdvisor.checkDishHealthSafety(
            dishTitle = title,
            ingredients = dishes,
            note = note,
            members = familyMembers
        ).getOrElse {
            NutritionAiAdvisor.buildLocalAllergyFallback(
                dishTitle = title,
                ingredients = dishes,
                members = familyMembers
            )
        }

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
