package com.familycare.ui.nutrition

import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.Meal
import com.familycare.data.repository.MealRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.Date

class NutritionFragment : Fragment() {

    private val mealRepository by lazy { MealRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvSubtitle: TextView
    private lateinit var tabBreakfast: TextView
    private lateinit var tabLunchContainer: LinearLayout
    private lateinit var tabLunch: TextView
    private lateinit var tabDinner: TextView
    private lateinit var tabSnack: TextView

    private lateinit var tvTargetEnergyRange: TextView
    private lateinit var tvMealSummaryTitle: TextView
    private lateinit var tvMealDishCount: TextView
    private lateinit var tvMealTotalCalories: TextView
    private lateinit var foodCardsContainer: LinearLayout
    private lateinit var btnChangeMenu: MaterialButton
    private lateinit var btnApplyMenu: MaterialButton

    private var selectedMealType: String = Meal.TYPE_LUNCH
    private var todayMeals: List<Meal> = emptyList()
    private val currentDate: String = MedicationUiHelper.todayDateString()
    private var isMutating: Boolean = false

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
        setupTabs()
        setupActions()
        updateTabAppearance()
        observeTodayMeals()
    }

    private fun bindViews(view: View) {
        tvSubtitle = view.findViewById(R.id.tvNutritionSubtitle)
        tabBreakfast = view.findViewById(R.id.tabNutritionBreakfast)
        tabLunchContainer = view.findViewById(R.id.tabNutritionLunchContainer)
        tabLunch = view.findViewById(R.id.tabNutritionLunch)
        tabDinner = view.findViewById(R.id.tabNutritionDinner)
        tabSnack = view.findViewById(R.id.tabNutritionSnack)

        tvTargetEnergyRange = view.findViewById(R.id.tvTargetEnergyRange)
        tvMealSummaryTitle = view.findViewById(R.id.tvMealSummaryTitle)
        tvMealDishCount = view.findViewById(R.id.tvMealDishCount)
        tvMealTotalCalories = view.findViewById(R.id.tvMealTotalCalories)
        foodCardsContainer = view.findViewById(R.id.foodCardsContainer)
        btnChangeMenu = view.findViewById(R.id.btnChangeMenu)
        btnApplyMenu = view.findViewById(R.id.btnApplyMenu)

        val dateHeader = MedicationUiHelper.formatDayHeader(Date(), isToday = true)
        tvSubtitle.text = "Thực đơn gia đình • $dateHeader"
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
        tabSnack.setOnClickListener {
            Toast.makeText(
                requireContext(),
                "Hiện hỗ trợ 3 bữa chính: Sáng, Trưa, Tối.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun setupActions() {
        btnApplyMenu.setOnClickListener {
            showAddOrEditMealDialog(existingMeal = null)
        }
        btnChangeMenu.setOnClickListener {
            addSuggestedSampleMeal()
        }
    }

    private fun updateTabAppearance() {
        val ctx = requireContext()
        val selectedColor = ContextCompat.getColor(ctx, R.color.primary)
        val unselectedColor = ContextCompat.getColor(ctx, R.color.on_surface_variant)

        // Reset all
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
                tvTargetEnergyRange.text = "350 – 450"
                tvMealSummaryTitle.text = "Thực đơn bữa sáng"
            }
            Meal.TYPE_DINNER -> {
                tabDinner.setBackgroundResource(R.drawable.bg_card_white)
                tabDinner.text = "• Tối"
                tabDinner.setTextColor(selectedColor)
                tvTargetEnergyRange.text = "500 – 600"
                tvMealSummaryTitle.text = "Thực đơn bữa tối"
            }
            else -> {
                tabLunchContainer.setBackgroundResource(R.drawable.bg_card_white)
                tabLunch.text = "• Trưa"
                tabLunch.setTextColor(selectedColor)
                tvTargetEnergyRange.text = "650 – 750"
                tvMealSummaryTitle.text = "Thực đơn bữa trưa"
            }
        }
    }

    private fun observeTodayMeals() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            todayMeals = emptyList()
            renderMealsForSelectedType()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                mealRepository.observeMealsByDate(familyId, currentDate)
                    .catch { error ->
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải thực đơn hôm nay.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { meals ->
                        todayMeals = meals
                        renderMealsForSelectedType()
                    }
            }
        }
    }

    private fun renderMealsForSelectedType() {
        val filtered = todayMeals.filter { it.mealType == selectedMealType }
        val totalCalories = filtered.sumOf { it.calories }

        tvMealDishCount.text = "${filtered.size} món"
        tvMealTotalCalories.text = "$totalCalories kcal"

        foodCardsContainer.removeAllViews()
        if (filtered.isEmpty()) {
            foodCardsContainer.addView(buildEmptyStateCard())
            return
        }

        filtered.forEachIndexed { index, meal ->
            foodCardsContainer.addView(buildMealCard(meal, index))
        }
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
            text = "Chưa có món ăn nào cho bữa này hôm nay.\nNhấn \"+ Thêm món ăn mới\" hoặc tạo gợi ý mẫu."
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
            text = "${meal.calories} kcal"
        }
        titleRow.addView(tvTitle)
        titleRow.addView(tvCal)
        content.addView(titleRow)

        val descText = meal.note.ifBlank {
            if (meal.dishes.isNotEmpty()) meal.dishes.joinToString(" • ") else "Món ăn gia đình"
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
            meal.dishes.take(3).forEach { dish ->
                val tag = TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_FamilyCare_LabelSmall)
                    setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                    setBackgroundResource(R.drawable.bg_stat_box)
                    setPadding(padSm, padXs, padSm, padXs)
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
            content.addView(tagsRow)
        }

        row.addView(content)
        card.addView(row)

        card.setOnClickListener {
            onMealCardClicked(meal)
        }
        return card
    }

    private fun onMealCardClicked(meal: Meal) {
        val currentUid = sessionManager.getUid().orEmpty()
        val isAdmin = sessionManager.getRole() == HomeActivity.ROLE_PARENT
        val canModify = isAdmin || meal.createdBy == currentUid

        if (!canModify) {
            AlertDialog.Builder(requireContext())
                .setTitle(meal.title)
                .setMessage(
                    "Năng lượng: ${meal.calories} kcal\n" +
                        "Thành phần: ${meal.dishes.joinToString(", ").ifBlank { "Không có" }}\n" +
                        "Ghi chú: ${meal.note.ifBlank { "Không có" }}\n\n" +
                        "(Chỉ Quản trị viên hoặc người tạo mới có quyền sửa/xóa)"
                )
                .setPositiveButton("Đóng", null)
                .show()
            return
        }

        val options = arrayOf("Chỉnh sửa món ăn", "Xóa món ăn")
        AlertDialog.Builder(requireContext())
            .setTitle(meal.title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showAddOrEditMealDialog(meal)
                    1 -> confirmDeleteMeal(meal)
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun showAddOrEditMealDialog(existingMeal: Meal?) {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            Toast.makeText(requireContext(), "Bạn chưa tham gia gia đình nào.", Toast.LENGTH_SHORT).show()
            return
        }

        val ctx = requireContext()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = resources.getDimensionPixelSize(R.dimen.space_lg)
            setPadding(pad, pad / 2, pad, 0)
        }

        val mealTypeLabels = arrayOf("Bữa Sáng", "Bữa Trưa", "Bữa Tối")
        val mealTypeValues = arrayOf(Meal.TYPE_BREAKFAST, Meal.TYPE_LUNCH, Meal.TYPE_DINNER)
        val spinnerMealType = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, mealTypeLabels)
            val initialType = existingMeal?.mealType ?: selectedMealType
            setSelection(mealTypeValues.indexOf(initialType).coerceAtLeast(0))
        }

        val etTitle = EditText(ctx).apply {
            hint = "Tên món ăn (VD: Canh bầu nấu tôm)"
            setText(existingMeal?.title.orEmpty())
        }
        val etCalories = EditText(ctx).apply {
            hint = "Năng lượng (kcal, VD: 250)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            if (existingMeal != null && existingMeal.calories > 0) {
                setText(existingMeal.calories.toString())
            }
        }
        val etDishes = EditText(ctx).apply {
            hint = "Thành phần/Nhóm chất (cách nhau dấu phẩy)"
            setText(existingMeal?.dishes?.joinToString(", ").orEmpty())
        }
        val etNote = EditText(ctx).apply {
            hint = "Ghi chú chế biến / dị ứng"
            setText(existingMeal?.note.orEmpty())
        }

        container.addView(spinnerMealType)
        container.addView(etTitle)
        container.addView(etCalories)
        container.addView(etDishes)
        container.addView(etNote)

        AlertDialog.Builder(ctx)
            .setTitle(if (existingMeal == null) "Thêm món ăn hôm nay" else "Cập nhật món ăn")
            .setView(container)
            .setPositiveButton(if (existingMeal == null) "Thêm" else "Lưu") { _, _ ->
                val title = etTitle.text.toString().trim()
                val calories = etCalories.text.toString().trim().toIntOrNull() ?: 0
                val dishes = etDishes.text.toString()
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                val note = etNote.text.toString().trim()
                val chosenType = mealTypeValues[spinnerMealType.selectedItemPosition]

                if (title.isEmpty()) {
                    Toast.makeText(ctx, "Vui lòng nhập tên món ăn.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                saveMeal(
                    familyId = familyId,
                    existingMeal = existingMeal,
                    mealType = chosenType,
                    title = title,
                    calories = calories,
                    dishes = dishes,
                    note = note
                )
            }
            .setNegativeButton("Hủy", null)
            .show()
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
        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val result = if (existingMeal == null) {
                mealRepository.addMeal(
                    familyId,
                    Meal(
                        date = currentDate,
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
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank() || isMutating) return

        AlertDialog.Builder(requireContext())
            .setTitle("Xóa món ăn")
            .setMessage("Bạn có chắc muốn xóa \"${meal.title}\" khỏi thực đơn hôm nay?")
            .setPositiveButton("Xóa") { _, _ ->
                setLoading(true)
                viewLifecycleOwner.lifecycleScope.launch {
                    val result = mealRepository.deleteMeal(familyId, meal.id)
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

    private fun addSuggestedSampleMeal() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            Toast.makeText(requireContext(), "Bạn chưa tham gia gia đình nào.", Toast.LENGTH_SHORT).show()
            return
        }
        if (isMutating) return

        val sample = when (selectedMealType) {
            Meal.TYPE_BREAKFAST -> Meal(
                date = currentDate,
                mealType = Meal.TYPE_BREAKFAST,
                title = "Cháo thịt bằm cà rốt & sữa hạt",
                calories = 380,
                dishes = listOf("Tinh bột", "Đạm nhẹ", "Chất xơ"),
                note = "Mềm ấm, dễ tiêu hóa cho cả gia đình.",
                createdBy = sessionManager.getUid().orEmpty()
            )
            Meal.TYPE_DINNER -> Meal(
                date = currentDate,
                mealType = Meal.TYPE_DINNER,
                title = "Canh sườn hầm củ sen & đậu phụ sốt cà",
                calories = 520,
                dishes = listOf("Đạm", "Vitamin", "Ít Natri"),
                note = "Nấu nhạt thanh đạm, tốt cho giấc ngủ.",
                createdBy = sessionManager.getUid().orEmpty()
            )
            else -> Meal(
                date = currentDate,
                mealType = Meal.TYPE_LUNCH,
                title = "Canh bầu nấu tôm & cá lóc hấp gừng",
                calories = 640,
                dishes = listOf("Canxi", "Đạm cao", "Chất xơ"),
                note = "Đã loại trừ hải sản vỏ cứng, giảm mặn.",
                createdBy = sessionManager.getUid().orEmpty()
            )
        }

        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val result = mealRepository.addMeal(familyId, sample)
            setLoading(false)
            result.onSuccess {
                Toast.makeText(requireContext(), "Đã thêm gợi ý vào thực đơn.", Toast.LENGTH_SHORT).show()
            }.onFailure { error ->
                Toast.makeText(
                    requireContext(),
                    error.localizedMessage ?: "Không thể thêm gợi ý thực đơn.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        isMutating = loading
        btnApplyMenu.isEnabled = !loading
        btnChangeMenu.isEnabled = !loading
    }
}
