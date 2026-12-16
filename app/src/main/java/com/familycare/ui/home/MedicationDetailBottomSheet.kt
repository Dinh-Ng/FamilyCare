package com.familycare.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import com.familycare.R
import com.familycare.data.model.MedicationLog
import com.familycare.data.repository.MedicationRepository
import com.familycare.notification.MedicationAlarmScheduler
import com.familycare.util.MedicationDoseItem
import com.familycare.util.MedicationUiHelper
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class MedicationDetailBottomSheet : BottomSheetDialogFragment() {

    private val medicationRepository by lazy { MedicationRepository() }

    private var activityType: String = MedicationUiHelper.ACTIVITY_MEDICINE
    private lateinit var btnSkipDose: View
    private lateinit var btnDoneDose: View
    private lateinit var tvSkipDoseLabel: TextView
    private lateinit var tvDoneDoseLabel: TextView

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.bottom_sheet_medication_detail, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val args = arguments
        val familyId = args?.getString(ARG_FAMILY_ID).orEmpty()
        val medId = args?.getString(ARG_MED_ID).orEmpty()
        val medName = args?.getString(ARG_MED_NAME).orEmpty().ifBlank { "Thuốc" }
        val dosage = args?.getString(ARG_DOSAGE).orEmpty()
        val memberId = args?.getString(ARG_MEMBER_ID).orEmpty()
        val date = args?.getString(ARG_DATE).orEmpty().ifBlank { MedicationUiHelper.todayDateString() }
        val scheduledTime = args?.getString(ARG_SCHEDULED_TIME).orEmpty().ifBlank { "08:00" }
        val mealTiming = args?.getString(ARG_MEAL_TIMING).orEmpty()
        val note = args?.getString(ARG_NOTE).orEmpty()
        val status = args?.getString(ARG_STATUS).orEmpty().ifBlank { MedicationLog.STATUS_PENDING }

        val periodLabel = MedicationUiHelper.timePeriodLabel(scheduledTime)
        val timeDisplay = "$periodLabel ($scheduledTime)"
        activityType = MedicationUiHelper.resolveActivityType(mealTiming, note)
        val cleanNote = MedicationUiHelper.cleanNoteForDisplay(note, mealTiming)

        view.findViewById<TextView>(R.id.tvSheetMedTitle)?.text = medName
        view.findViewById<TextView>(R.id.tvSheetMedSubtitle)?.text = timeDisplay
        view.findViewById<TextView>(R.id.tvSheetWhatToDo)?.text =
            listOf(medName, dosage).map { it.trim() }.filter { it.isNotBlank() }.joinToString(" - ")
        view.findViewById<TextView>(R.id.tvSheetWhenToDo)?.text =
            listOf(timeDisplay, mealTiming).map { it.trim() }.filter { it.isNotBlank() }.joinToString(" • ")

        val tvNote = view.findViewById<TextView>(R.id.tvSheetNote)
        tvNote?.text = if (cleanNote.isNotBlank()) {
            "\"$cleanNote\""
        } else {
            when (activityType) {
                MedicationUiHelper.ACTIVITY_VITALS -> "\"Thực hiện đều đặn theo lịch sinh hoạt.\""
                MedicationUiHelper.ACTIVITY_FOLLOW_UP -> "\"Chuẩn bị đầy đủ giấy tờ và đến đúng giờ hẹn.\""
                else -> "\"Uống đúng giờ và đủ liều theo hướng dẫn.\""
            }
        }

        val statusContainer = view.findViewById<LinearLayout>(R.id.sheetStatusContainer)
        val tvStatusBadge = view.findViewById<TextView>(R.id.tvSheetStatusBadge)
        bindStatusBadge(statusContainer, tvStatusBadge, status, scheduledTime)

        btnSkipDose = view.findViewById(R.id.btnSkipDose)
        btnDoneDose = view.findViewById(R.id.btnDoneDose)
        tvSkipDoseLabel = view.findViewById(R.id.tvSkipDoseLabel)
        tvDoneDoseLabel = view.findViewById(R.id.tvDoneDoseLabel)
        applyActionButtonLabels()

        view.findViewById<View>(R.id.btnCloseBottomSheet)?.setOnClickListener {
            dismiss()
        }

        btnSkipDose.setOnClickListener {
            submitStatus(
                familyId = familyId,
                medId = medId,
                medName = medName,
                dosage = dosage,
                memberId = memberId,
                date = date,
                scheduledTime = scheduledTime,
                newStatus = MedicationLog.STATUS_SKIPPED
            )
        }

        btnDoneDose.setOnClickListener {
            submitStatus(
                familyId = familyId,
                medId = medId,
                medName = medName,
                dosage = dosage,
                memberId = memberId,
                date = date,
                scheduledTime = scheduledTime,
                newStatus = MedicationLog.STATUS_TAKEN
            )
        }
    }

    private fun bindStatusBadge(
        container: LinearLayout?,
        label: TextView?,
        status: String,
        scheduledTime: String
    ) {
        if (container == null || label == null) return
        val ctx = requireContext()
        when (status) {
            MedicationLog.STATUS_TAKEN -> {
                container.setBackgroundResource(R.drawable.bg_member_badge_mint)
                label.text = if (activityType == MedicationUiHelper.ACTIVITY_MEDICINE) "Đã uống" else "Đã hoàn thành"
                label.setTextColor(ContextCompat.getColor(ctx, R.color.primary))
            }
            MedicationLog.STATUS_SKIPPED -> {
                container.setBackgroundResource(R.drawable.bg_member_badge_gray)
                label.text = "Đã bỏ qua"
                label.setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
            }
            else -> {
                container.setBackgroundResource(R.drawable.bg_member_badge_coral)
                label.text = if (activityType == MedicationUiHelper.ACTIVITY_MEDICINE) {
                    "Chờ uống ($scheduledTime)"
                } else {
                    "Chờ thực hiện ($scheduledTime)"
                }
                label.setTextColor(ContextCompat.getColor(ctx, R.color.tertiary))
            }
        }
    }

    private fun submitStatus(
        familyId: String,
        medId: String,
        medName: String,
        dosage: String,
        memberId: String,
        date: String,
        scheduledTime: String,
        newStatus: String
    ) {
        if (familyId.isBlank() || medId.isBlank()) {
            Toast.makeText(requireContext(), "Thiếu thông tin cữ thuốc.", Toast.LENGTH_SHORT).show()
            return
        }

        setLoading(true, newStatus)
        viewLifecycleOwner.lifecycleScope.launch {
            medicationRepository.updateMedicationLogStatus(
                familyId = familyId,
                medId = medId,
                medName = medName,
                dosage = dosage,
                memberId = memberId,
                date = date,
                scheduledTime = scheduledTime,
                status = newStatus
            ).onSuccess {
                if (newStatus == MedicationLog.STATUS_TAKEN || newStatus == MedicationLog.STATUS_SKIPPED) {
                    context?.let { ctx ->
                        MedicationAlarmScheduler.cancelNotification(ctx, medId, scheduledTime)
                    }
                }
                val msg = if (newStatus == MedicationLog.STATUS_TAKEN) {
                    if (activityType == MedicationUiHelper.ACTIVITY_MEDICINE) {
                        "Đã ghi nhận uống $medName."
                    } else {
                        "Đã ghi nhận hoàn thành $medName."
                    }
                } else {
                    "Đã bỏ qua $medName."
                }
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                dismiss()
            }.onFailure { error ->
                setLoading(false, newStatus)
                Toast.makeText(
                    requireContext(),
                    error.localizedMessage ?: "Không thể cập nhật trạng thái.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun applyActionButtonLabels() {
        if (activityType == MedicationUiHelper.ACTIVITY_MEDICINE) {
            tvDoneDoseLabel.text = "Đã uống đủ"
            tvSkipDoseLabel.text = "Bỏ qua bữa này"
        } else {
            tvDoneDoseLabel.text = "Đã hoàn thành"
            tvSkipDoseLabel.text = "Bỏ qua lần này"
        }
    }

    private fun setLoading(isLoading: Boolean, targetStatus: String) {
        btnSkipDose.isEnabled = !isLoading
        btnDoneDose.isEnabled = !isLoading
        if (isLoading) {
            if (targetStatus == MedicationLog.STATUS_TAKEN) {
                tvDoneDoseLabel.text = "Đang lưu..."
            } else {
                tvSkipDoseLabel.text = "Đang lưu..."
            }
        } else {
            applyActionButtonLabels()
        }
    }

    companion object {
        const val TAG = "MedicationDetailBottomSheet"
        private const val ARG_FAMILY_ID = "arg_family_id"
        private const val ARG_MED_ID = "arg_med_id"
        private const val ARG_MED_NAME = "arg_med_name"
        private const val ARG_DOSAGE = "arg_dosage"
        private const val ARG_MEMBER_ID = "arg_member_id"
        private const val ARG_DATE = "arg_date"
        private const val ARG_SCHEDULED_TIME = "arg_scheduled_time"
        private const val ARG_MEAL_TIMING = "arg_meal_timing"
        private const val ARG_NOTE = "arg_note"
        private const val ARG_STATUS = "arg_status"

        fun newInstance(familyId: String, item: MedicationDoseItem): MedicationDetailBottomSheet {
            return MedicationDetailBottomSheet().apply {
                arguments = bundleOf(
                    ARG_FAMILY_ID to familyId,
                    ARG_MED_ID to item.medication.id,
                    ARG_MED_NAME to item.medication.name,
                    ARG_DOSAGE to item.medication.dosage,
                    ARG_MEMBER_ID to item.medication.memberId,
                    ARG_DATE to item.date,
                    ARG_SCHEDULED_TIME to item.scheduledTime,
                    ARG_MEAL_TIMING to item.medication.mealTiming,
                    ARG_NOTE to item.medication.note,
                    ARG_STATUS to item.status
                )
            }
        }
    }
}
