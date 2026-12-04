package com.familycare.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.familycare.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class MedicationDetailBottomSheet : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.bottom_sheet_medication_detail, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.btnCloseBottomSheet)?.setOnClickListener {
            dismiss()
        }
        view.findViewById<View>(R.id.btnSkipDose)?.setOnClickListener {
            dismiss()
        }
        view.findViewById<View>(R.id.btnDoneDose)?.setOnClickListener {
            dismiss()
        }
    }
}
