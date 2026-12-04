package com.familycare.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.familycare.R

class MemberHomeFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_member_homes, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val showPopup = {
            val bottomSheet = MedicationDetailBottomSheet()
            bottomSheet.show(parentFragmentManager, "MedicationDetailBottomSheet")
        }

        view.findViewById<View>(R.id.cardItemAmlodipine)?.setOnClickListener { showPopup() }
        view.findViewById<View>(R.id.cardItemMetformin)?.setOnClickListener { showPopup() }
        view.findViewById<View>(R.id.cardItemLutein)?.setOnClickListener { showPopup() }
        view.findViewById<View>(R.id.cardItemSedative)?.setOnClickListener { showPopup() }

        // Open CreateReminderFrament as a BottomSheetDialogFragment when clicking "+ Thêm lịch"
        view.findViewById<View>(R.id.btnAddMemberSchedule)?.setOnClickListener {
            val bottomSheet = CreateReminderFrament()
            bottomSheet.show(parentFragmentManager, "CreateReminderFrament")
        }
    }
}
