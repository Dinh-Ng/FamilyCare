package com.familycare.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Paint
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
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
import com.familycare.data.model.HealthMetric
import com.familycare.data.model.Meal
import com.familycare.data.model.MedicationLog
import com.familycare.data.model.User
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.HealthMetricRepository
import com.familycare.data.repository.MealRepository
import com.familycare.data.repository.MedicationRepository
import com.familycare.util.MedicationDoseItem
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

class HomeFragment : Fragment() {

    private val medicationRepository by lazy { MedicationRepository() }
    private val familyRepository by lazy { FamilyRepository() }
    private val healthMetricRepository by lazy { HealthMetricRepository() }
    private val mealRepository by lazy { MealRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvScheduleCount: TextView
    private lateinit var scheduleContainer: LinearLayout
    private lateinit var tvScheduleEmpty: TextView

    private lateinit var tvGreetingTitle: TextView
    private lateinit var tvGreetingSub: TextView
    private lateinit var layoutFamilyCodeBadge: View
    private lateinit var tvFamilyCodeBadge: TextView
    private lateinit var tvHealthCardTitle: TextView
    private lateinit var tvWeightValue: TextView
    private lateinit var tvHeightValue: TextView
    private lateinit var tvBmiValue: TextView
    private lateinit var tvBloodPressureValue: TextView

    private lateinit var badgeMealType: TextView
    private lateinit var tvMealTitle: TextView
    private lateinit var tvMealCalories: TextView
    private lateinit var tvAllergyNote: TextView
    private lateinit var tvMealDesc: TextView
    private lateinit var tvNutritionGroup: TextView

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_home, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        tvScheduleCount = view.findViewById(R.id.tvHomeScheduleCount)
        scheduleContainer = view.findViewById(R.id.homeScheduleContainer)
        tvScheduleEmpty = view.findViewById(R.id.tvHomeScheduleEmpty)

        tvGreetingTitle = view.findViewById(R.id.tvGreetingTitle)
        tvGreetingSub = view.findViewById(R.id.tvGreetingSub)
        layoutFamilyCodeBadge = view.findViewById(R.id.layoutFamilyCodeBadge)
        tvFamilyCodeBadge = view.findViewById(R.id.tvFamilyCodeBadge)
        tvHealthCardTitle = view.findViewById(R.id.tvHealthCardTitle)
        tvWeightValue = view.findViewById(R.id.tvWeightValue)
        tvHeightValue = view.findViewById(R.id.tvHeightValue)
        tvBmiValue = view.findViewById(R.id.tvBmiValue)
        tvBloodPressureValue = view.findViewById(R.id.tvBloodPressureValue)

        badgeMealType = view.findViewById(R.id.badgeMealType)
        tvMealTitle = view.findViewById(R.id.tvMealTitle)
        tvMealCalories = view.findViewById(R.id.tvMealCalories)
        tvAllergyNote = view.findViewById(R.id.tvAllergyNote)
        tvMealDesc = view.findViewById(R.id.tvMealDesc)
        tvNutritionGroup = view.findViewById(R.id.tvNutritionGroup)

        sessionManager.getFullName()?.takeIf { it.isNotBlank() }?.let { name ->
            tvGreetingTitle.text = "Chào $name"
        }

        view.findViewById<View>(R.id.ivHomeProfile)?.setOnClickListener {
            (activity as? HomeActivity)?.showLogoutConfirmDialog()
        }
        view.findViewById<View>(R.id.tvViewAllSchedule)?.setOnClickListener {
            activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId =
                R.id.nav_schedule
        }
        view.findViewById<View>(R.id.btnViewHealthDetails)?.setOnClickListener {
            activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId =
                R.id.nav_health
        }
        view.findViewById<View>(R.id.btnViewRecipe)?.setOnClickListener {
            activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId =
                R.id.nav_nutrition
        }

        loadFamilyInviteCode()
        observeTodayMedications()
        observeHealthAndNutrition()
    }

    private fun loadFamilyInviteCode() {
        val isAdmin = SessionManager.toFirestoreRole(sessionManager.getRole()) == User.ROLE_ADMIN
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (!isAdmin || familyId.isBlank()) {
            layoutFamilyCodeBadge.visibility = View.GONE
            return
        }

        layoutFamilyCodeBadge.visibility = View.GONE
        viewLifecycleOwner.lifecycleScope.launch {
            familyRepository.fetchFamily(familyId).onSuccess { family ->
                val inviteCode = family?.inviteCode?.trim().orEmpty()
                if (inviteCode.isNotEmpty() && isAdded) {
                    tvFamilyCodeBadge.text = "# $inviteCode"
                    layoutFamilyCodeBadge.visibility = View.VISIBLE
                    layoutFamilyCodeBadge.setOnClickListener {
                        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Family Invite Code", inviteCode))
                        Toast.makeText(
                            requireContext(),
                            "Đã sao chép mã mời: $inviteCode",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun observeHealthAndNutrition() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            renderHealthSummary(emptyList(), emptyList())
            renderNutritionSummary(emptyList(), emptyList())
            return
        }

        val today = MedicationUiHelper.todayDateString()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    familyRepository.observeFamilyMembers(familyId),
                    healthMetricRepository.observeHealthMetrics(familyId),
                    mealRepository.observeMealsByDate(familyId, today)
                ) { members, metrics, meals ->
                    Triple(members, metrics, meals)
                }
                    .catch { error ->
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải dữ liệu sức khỏe & dinh dưỡng.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { (members, metrics, meals) ->
                        renderHealthSummary(members, metrics)
                        renderNutritionSummary(members, meals)
                    }
            }
        }
    }

    private fun renderHealthSummary(members: List<FamilyMember>, metrics: List<HealthMetric>) {
        val familyName = sessionManager.getFamilyName()?.takeIf { it.isNotBlank() } ?: "Gia đình"
        tvGreetingSub.text = "$familyName (${members.size} thành viên)"

        val currentUid = sessionManager.getUid()
        val focusMember = members.firstOrNull { it.uid == currentUid } ?: members.firstOrNull()
        if (focusMember == null) {
            tvHealthCardTitle.text = "Chỉ số sức khỏe"
            tvWeightValue.text = "--"
            tvHeightValue.text = "--"
            tvBmiValue.text = "--"
            tvBloodPressureValue.text = "--/--"
            return
        }

        tvHealthCardTitle.text = "Chỉ số sức khỏe: ${focusMember.displayName}"
        val memberMetrics = metrics.filter { it.memberId == focusMember.uid }
        val latestWeight = memberMetrics.firstOrNull { it.type == HealthMetric.TYPE_WEIGHT }
        val latestBp = memberMetrics.firstOrNull { it.type == HealthMetric.TYPE_BLOOD_PRESSURE }
        val rawHeight = focusMember.healthProfile.heightCm
        val heightCm = if (rawHeight > 0.0 && rawHeight < 3.0) rawHeight * 100.0 else rawHeight

        tvHeightValue.text = if (heightCm > 0.0) heightCm.roundToInt().toString() else "--"
        tvWeightValue.text = if (latestWeight != null) {
            String.format(Locale.US, "%.1f", latestWeight.value1)
        } else {
            "--"
        }

        if (heightCm > 0.0 && latestWeight != null && latestWeight.value1 > 0.0) {
            val heightM = heightCm / 100.0
            val rawBmi = latestWeight.value1 / (heightM * heightM)
            val bmi = (rawBmi * 10.0).roundToInt() / 10.0
            Log.d(
                "HealthDebug",
                "HomeFragment BMI -> memberId=${focusMember.uid}, heightCm=$heightCm, weightKg=${latestWeight.value1}, bmiResult=$bmi"
            )
            tvBmiValue.text = String.format(Locale.US, "%.1f", bmi)
        } else {
            Log.d(
                "HealthDebug",
                "HomeFragment BMI skipped -> memberId=${focusMember.uid}, heightCm=$heightCm, weightKg=${latestWeight?.value1}, bmiResult=null"
            )
            tvBmiValue.text = "--"
        }

        tvBloodPressureValue.text = if (latestBp != null) {
            "${latestBp.value1.roundToInt()}/${(latestBp.value2 ?: 80.0).roundToInt()}"
        } else {
            "--/--"
        }
    }

    private fun renderNutritionSummary(members: List<FamilyMember>, meals: List<Meal>) {
        val allergies = members.flatMap { it.healthProfile.allergies }.distinct()
        tvAllergyNote.text = if (allergies.isEmpty()) {
            "Chưa ghi nhận dị ứng thực phẩm trong gia đình."
        } else {
            "Lưu ý dị ứng: ${allergies.joinToString(", ")}"
        }

        if (meals.isEmpty()) {
            badgeMealType.text = "Thực đơn hôm nay"
            tvMealTitle.text = "Chưa có thực đơn"
            tvMealCalories.text = "0\nkcal"
            tvMealDesc.text = "Nhấn nút bên dưới để thêm món ăn cho gia đình."
            tvNutritionGroup.text = "Chưa cập nhật"
            return
        }

        val preferredMeals = meals.filter { it.mealType == Meal.TYPE_LUNCH }.ifEmpty { meals }
        val mealTypeLabel = when (preferredMeals.first().mealType) {
            Meal.TYPE_BREAKFAST -> "Bữa sáng gia đình"
            Meal.TYPE_DINNER -> "Bữa tối gia đình"
            else -> "Bữa trưa gia đình"
        }
        val totalCal = preferredMeals.sumOf { it.calories }
        val dishesSummary = preferredMeals.flatMap { it.dishes }.distinct()

        badgeMealType.text = mealTypeLabel
        tvMealTitle.text = preferredMeals.joinToString(" & ") { it.title }
        tvMealCalories.text = "~$totalCal\nkcal"
        tvMealDesc.text = preferredMeals.mapNotNull { it.note.takeIf { n -> n.isNotBlank() } }
            .joinToString(" • ")
            .ifBlank { dishesSummary.joinToString(" • ").ifBlank { "Thực đơn dinh dưỡng gia đình" } }
        tvNutritionGroup.text = "${preferredMeals.size} món\nhôm nay"
    }

    private fun observeTodayMedications() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        if (familyId.isBlank()) {
            renderDoseList("", emptyList())
            return
        }

        val today = MedicationUiHelper.todayDateString()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    medicationRepository.observeActiveMedications(familyId),
                    medicationRepository.observeMedicationLogsByDate(familyId, today)
                ) { meds, logs ->
                    MedicationUiHelper.buildDoseItems(meds, logs, today)
                }
                    .catch { error ->
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải lịch thuốc hôm nay.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { items ->
                        renderDoseList(familyId, items)
                    }
            }
        }
    }

    private fun renderDoseList(familyId: String, items: List<MedicationDoseItem>) {
        tvScheduleCount.text = items.size.toString()
        scheduleContainer.removeAllViews()

        if (items.isEmpty()) {
            tvScheduleEmpty.visibility = View.VISIBLE
            return
        }
        tvScheduleEmpty.visibility = View.GONE

        val inflater = LayoutInflater.from(requireContext())
        val ctx = requireContext()

        items.forEach { item ->
            val card = inflater.inflate(R.layout.item_home_dose_card, scheduleContainer, false)
            val root = card.findViewById<View>(R.id.cardHomeDoseRoot)
            val iconBg = card.findViewById<FrameLayout>(R.id.flHomeDoseIconBg)
            val icon = card.findViewById<ImageView>(R.id.ivHomeDoseIcon)
            val tvTitle = card.findViewById<TextView>(R.id.tvHomeDoseTitle)
            val tvMember = card.findViewById<TextView>(R.id.tvHomeDoseMemberBadge)
            val tvSubtitle = card.findViewById<TextView>(R.id.tvHomeDoseSubtitle)

            val med = item.medication
            tvTitle.text = med.name
            tvMember.text = med.memberName.ifBlank { "Thành viên" }

            when (item.status) {
                MedicationLog.STATUS_TAKEN -> {
                    root.setBackgroundResource(R.drawable.bg_stat_box)
                    iconBg.setBackgroundResource(R.drawable.bg_teal_circle)
                    icon.setImageResource(R.drawable.ic_white_check)
                    tvTitle.setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                    tvTitle.paintFlags = tvTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    val takenTime = MedicationUiHelper.formatTime(item.log?.takenAt)
                    tvSubtitle.text = if (takenTime.isNotBlank()) {
                        "${item.scheduledTime} • Đã uống lúc $takenTime"
                    } else {
                        "${item.scheduledTime} • Đã hoàn thành"
                    }
                }
                MedicationLog.STATUS_SKIPPED -> {
                    root.setBackgroundResource(R.drawable.bg_stat_box)
                    iconBg.setBackgroundResource(R.drawable.bg_gray_badge)
                    icon.setImageResource(R.drawable.ic_member_minus_circle)
                    tvTitle.setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
                    tvTitle.paintFlags = tvTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                    tvSubtitle.text = "${item.scheduledTime} • Đã bỏ qua"
                }
                else -> {
                    root.setBackgroundResource(R.drawable.bg_card_white)
                    iconBg.setBackgroundResource(R.drawable.bg_coral_circle)
                    icon.setImageResource(R.drawable.ic_white_clock)
                    tvTitle.setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
                    tvTitle.paintFlags = tvTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                    tvSubtitle.text = listOf(item.scheduledTime, med.dosage, med.mealTiming)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                }
            }

            root.setOnClickListener {
                MedicationDetailBottomSheet.newInstance(familyId, item)
                    .show(parentFragmentManager, MedicationDetailBottomSheet.TAG)
            }

            scheduleContainer.addView(card)
        }
    }
}
