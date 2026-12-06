package com.familycare.ui.nutrition

import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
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
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.Date

class MemberMealFragment : Fragment() {

    private val mealRepository by lazy { MealRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvFamilyName: TextView
    private lateinit var tvDate: TextView
    private lateinit var tvNoteTitle: TextView
    private lateinit var tvNoteTime: TextView
    private lateinit var tvNoteBody: TextView

    private lateinit var tvBreakfastStatus: TextView
    private lateinit var tvBreakfastTitle: TextView
    private lateinit var tvBreakfastBadge: TextView

    private lateinit var tvLunchStatus: TextView
    private lateinit var lunchDishesContainer: LinearLayout
    private lateinit var btnConfirmLunch: MaterialButton
    private lateinit var btnAddMeal: MaterialButton

    private lateinit var tvDinnerStatus: TextView
    private lateinit var tvDinnerTitle: TextView
    private lateinit var tvDinnerDesc: TextView

    private val currentDate: String = MedicationUiHelper.todayDateString()
    private var isMutating: Boolean = false
    private var lunchConfirmed: Boolean = false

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
        setupActions()
        observeTodayMeals()
    }

    private fun bindViews(view: View) {
        tvFamilyName = view.findViewById(R.id.tvMemberMealFamilyName)
        tvDate = view.findViewById(R.id.tvMemberMealDate)
        tvNoteTitle = view.findViewById(R.id.tvMemberMealNoteTitle)
        tvNoteTime = view.findViewById(R.id.tvMemberMealNoteTime)
        tvNoteBody = view.findViewById(R.id.tvMemberMealNoteBody)

        tvBreakfastStatus = view.findViewById(R.id.tvMemberBreakfastStatus)
        tvBreakfastTitle = view.findViewById(R.id.tvMemberBreakfastTitle)
        tvBreakfastBadge = view.findViewById(R.id.tvMemberBreakfastBadge)

        tvLunchStatus = view.findViewById(R.id.tvMemberLunchStatus)
        lunchDishesContainer = view.findViewById(R.id.memberLunchDishesContainer)
        btnConfirmLunch = view.findViewById(R.id.btnMemberConfirmLunch)
        btnAddMeal = view.findViewById(R.id.btnMemberMealSuggestions)

        tvDinnerStatus = view.findViewById(R.id.tvMemberDinnerStatus)
        tvDinnerTitle = view.findViewById(R.id.tvMemberDinnerTitle)
        tvDinnerDesc = view.findViewById(R.id.tvMemberDinnerDesc)

        sessionManager.getFamilyName()?.takeIf { it.isNotBlank() }?.let {
            tvFamilyName.text = it
        }
        tvDate.text = MedicationUiHelper.formatDayHeader(Date(), isToday = true)
        btnAddMeal.text = "Thêm món ăn của tôi"
    }

    private fun setupActions() {
        btnConfirmLunch.setOnClickListener {
            lunchConfirmed = !lunchConfirmed
            if (lunchConfirmed) {
                tvLunchStatus.text = "ĐÃ ĂN TRƯA"
                btnConfirmLunch.text = "Đã xác nhận ăn trưa"
                Toast.makeText(requireContext(), "Đã ghi nhận hoàn thành bữa trưa!", Toast.LENGTH_SHORT).show()
            } else {
                tvLunchStatus.text = "SẮP ĐẾN GIỜ"
                btnConfirmLunch.text = "Xác nhận đã ăn trưa"
            }
        }

        btnAddMeal.setOnClickListener {
            showAddMealDialog()
        }
    }

    private fun observeTodayMeals() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            renderMeals(emptyList())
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
                        renderMeals(meals)
                    }
            }
        }
    }

    private fun renderMeals(meals: List<Meal>) {
        // Family note from latest meal with a note
        val noteMeal = meals.lastOrNull { it.note.isNotBlank() }
        if (noteMeal != null) {
            tvNoteTitle.text = "Ghi chú bữa ăn (${mealTypeLabel(noteMeal.mealType)})"
            tvNoteTime.text = MedicationUiHelper.formatTime(noteMeal.createdAt).ifBlank { "Hôm nay" }
            tvNoteBody.text = noteMeal.note
        } else {
            tvNoteTitle.text = "Ghi chú bữa ăn gia đình"
            tvNoteTime.text = "Hôm nay"
            tvNoteBody.text = "Chưa có ghi chú bữa ăn mới hôm nay."
        }

        // Breakfast
        val breakfasts = meals.filter { it.mealType == Meal.TYPE_BREAKFAST }
        if (breakfasts.isEmpty()) {
            tvBreakfastStatus.text = "Chưa có món"
            tvBreakfastTitle.text = "Chưa có thực đơn bữa sáng"
            tvBreakfastBadge.text = "0 kcal"
        } else {
            val totalCal = breakfasts.sumOf { it.calories }
            tvBreakfastStatus.text = "${breakfasts.size} món"
            tvBreakfastTitle.text = breakfasts.joinToString(" + ") { it.title }
            tvBreakfastBadge.text = "$totalCal kcal"
        }

        // Lunch
        val lunches = meals.filter { it.mealType == Meal.TYPE_LUNCH }
        lunchDishesContainer.removeAllViews()
        if (lunches.isEmpty()) {
            if (!lunchConfirmed) {
                tvLunchStatus.text = "CHƯA CÓ MÓN"
            }
            lunchDishesContainer.addView(buildEmptyLunchTile())
        } else {
            if (!lunchConfirmed) {
                tvLunchStatus.text = "${lunches.size} MÓN HÔM NAY"
            }
            lunches.forEach { meal ->
                lunchDishesContainer.addView(buildLunchDishTile(meal))
            }
        }

        // Dinner
        val dinners = meals.filter { it.mealType == Meal.TYPE_DINNER }
        if (dinners.isEmpty()) {
            tvDinnerStatus.text = "Dự kiến"
            tvDinnerTitle.text = "Chưa có thực đơn bữa tối"
            tvDinnerDesc.text = "Gia đình chưa cập nhật thực đơn bữa tối."
        } else {
            val totalCal = dinners.sumOf { it.calories }
            tvDinnerStatus.text = "${dinners.size} món • $totalCal kcal"
            tvDinnerTitle.text = dinners.joinToString(" + ") { it.title }
            val notes = dinners.mapNotNull { it.note.takeIf { n -> n.isNotBlank() } }
            tvDinnerDesc.text = notes.joinToString(" • ").ifBlank {
                dinners.flatMap { it.dishes }.distinct().joinToString(", ").ifBlank { "Thực đơn gia đình" }
            }
        }
    }

    private fun buildEmptyLunchTile(): View {
        val ctx = requireContext()
        return TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            setBackgroundResource(R.drawable.bg_member_meal_food_tile)
            val pad = resources.getDimensionPixelSize(R.dimen.card_gap)
            setPadding(pad, pad, pad, pad)
            text = "Chưa có món ăn bữa trưa nào được thêm hôm nay."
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
            onMealClicked(meal)
        }
        return tile
    }

    private fun onMealClicked(meal: Meal) {
        val currentUid = sessionManager.getUid().orEmpty()
        val isAdmin = sessionManager.getRole() == HomeActivity.ROLE_PARENT
        val canDelete = isAdmin || meal.createdBy == currentUid
        if (!canDelete) return

        AlertDialog.Builder(requireContext())
            .setTitle(meal.title)
            .setMessage("Bạn có muốn xóa món ăn này khỏi thực đơn?")
            .setPositiveButton("Xóa") { _, _ ->
                val familyId = sessionManager.getFamilyId().orEmpty()
                if (familyId.isBlank() || isMutating) return@setPositiveButton
                isMutating = true
                viewLifecycleOwner.lifecycleScope.launch {
                    val result = mealRepository.deleteMeal(familyId, meal.id)
                    isMutating = false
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
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun showAddMealDialog() {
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
        val spinnerType = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, mealTypeLabels)
            setSelection(1)
        }
        val etTitle = EditText(ctx).apply { hint = "Tên món ăn (VD: Cháo sườn mềm)" }
        val etCalories = EditText(ctx).apply {
            hint = "Năng lượng (kcal)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        val etNote = EditText(ctx).apply { hint = "Ghi chú thêm" }

        container.addView(spinnerType)
        container.addView(etTitle)
        container.addView(etCalories)
        container.addView(etNote)

        AlertDialog.Builder(ctx)
            .setTitle("Thêm món ăn hôm nay")
            .setView(container)
            .setPositiveButton("Lưu") { _, _ ->
                val title = etTitle.text.toString().trim()
                if (title.isEmpty()) {
                    Toast.makeText(ctx, "Vui lòng nhập tên món ăn.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val calories = etCalories.text.toString().trim().toIntOrNull() ?: 0
                val note = etNote.text.toString().trim()
                val mealType = mealTypeValues[spinnerType.selectedItemPosition]

                if (isMutating) return@setPositiveButton
                isMutating = true
                btnAddMeal.isEnabled = false
                viewLifecycleOwner.lifecycleScope.launch {
                    val result = mealRepository.addMeal(
                        familyId,
                        Meal(
                            date = currentDate,
                            mealType = mealType,
                            title = title,
                            calories = calories,
                            note = note,
                            createdBy = sessionManager.getUid().orEmpty()
                        )
                    )
                    isMutating = false
                    btnAddMeal.isEnabled = true
                    result.onSuccess {
                        Toast.makeText(ctx, "Đã thêm món ăn.", Toast.LENGTH_SHORT).show()
                    }.onFailure { error ->
                        Toast.makeText(
                            ctx,
                            error.localizedMessage ?: "Không thể lưu món ăn.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun mealTypeLabel(type: String): String = when (type) {
        Meal.TYPE_BREAKFAST -> "Bữa Sáng"
        Meal.TYPE_DINNER -> "Bữa Tối"
        else -> "Bữa Trưa"
    }
}
