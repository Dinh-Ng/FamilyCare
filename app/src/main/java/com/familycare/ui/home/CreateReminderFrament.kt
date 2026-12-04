package com.familycare.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import com.familycare.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class CreateReminderFrament : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_create_reminder, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Close button
        view.findViewById<View>(R.id.btnCloseCreateReminder)?.setOnClickListener {
            dismiss()
        }

        // Suggestion chips click to fill EditText
        val etName = view.findViewById<EditText>(R.id.etReminderName)
        view.findViewById<View>(R.id.chipMetformin)?.setOnClickListener {
            etName?.setText("Metformin 500mg")
            etName?.setSelection(etName.text.length)
        }
        view.findViewById<View>(R.id.chipAmlodipine)?.setOnClickListener {
            etName?.setText("Amlodipine 5mg")
            etName?.setSelection(etName.text.length)
        }

        // Save button
        view.findViewById<View>(R.id.btnSaveReminder)?.setOnClickListener {
            dismiss()
        }
    }
}
