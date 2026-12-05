package com.familycare.ui.home

import android.graphics.Paint
import android.os.Bundle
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
import com.familycare.R
import com.familycare.data.model.MedicationLog
import com.familycare.data.repository.MedicationRepository
import com.familycare.util.MedicationDoseItem
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class HomeFragment : Fragment() {

    private val medicationRepository by lazy { MedicationRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var tvScheduleCount: TextView
    private lateinit var scheduleContainer: LinearLayout
    private lateinit var tvScheduleEmpty: TextView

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

        view.findViewById<View>(R.id.tvViewAllSchedule)?.setOnClickListener {
            activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)?.selectedItemId =
                R.id.nav_schedule
        }

        observeTodayMedications()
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
