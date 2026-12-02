package com.familycare.reminder

import android.app.TimePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.familycare.R
import java.util.Calendar
import java.util.Locale

class ReminderDialogFragment : DialogFragment() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_FamilyCare_ReminderDialog)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        inflater.inflate(R.layout.dialog_create_reminder_screen, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<View>(R.id.btnReminderBack).setOnClickListener { dismiss() }
        val medicine = view.findViewById<EditText>(R.id.medicineNameInput)
        view.findViewById<View>(R.id.btnClearMedicine).setOnClickListener { medicine.text.clear() }

        listOf(R.id.suggestionMetformin to "Metformin", R.id.suggestionOmega to "Omega-3",
            R.id.suggestionPanadol to "Panadol").forEach { (id, value) ->
            view.findViewById<View>(id).setOnClickListener {
                medicine.setText(value)
                medicine.setSelection(value.length)
            }
        }

        val members = listOf(
            Triple(R.id.memberOngHung, R.id.nameOngHung, "Ông Hùng"),
            Triple(R.id.memberBaMai, R.id.nameBaMai, "Bà Mai"),
            Triple(R.id.memberBeBo, R.id.nameBeBo, "Bé Bo")
        )
        members.forEach { (containerId, labelId, name) ->
            view.findViewById<View>(containerId).setOnClickListener {
                members.forEach { (_, id, memberName) ->
                    val label = view.findViewById<TextView>(id)
                    val active = memberName == name
                    label.text = if (active) "● $memberName" else memberName
                    label.setTextColor(color(if (active) R.color.primary else R.color.on_surface_variant))
                }
            }
        }

        bindActivityTypeChoices(view)
        bindChoice(view, listOf(R.id.unitTablet, R.id.unitPacket, R.id.unitMl))
        bindChoice(view, listOf(R.id.mealBefore, R.id.mealAfter, R.id.mealDuring))

        var dose = 1
        val doseText = view.findViewById<TextView>(R.id.tvDose)
        view.findViewById<View>(R.id.btnDecreaseDose).setOnClickListener {
            dose = (dose - 1).coerceAtLeast(1)
            doseText.text = dose.toString()
        }
        view.findViewById<View>(R.id.btnIncreaseDose).setOnClickListener {
            dose++
            doseText.text = dose.toString()
        }

        listOf(R.id.dayMon, R.id.dayTue, R.id.dayWed, R.id.dayThu, R.id.dayFri, R.id.daySat, R.id.daySun)
            .forEach { id ->
                val day = view.findViewById<TextView>(id)
                day.tag = true
                day.setOnClickListener {
                    val selected = !(day.tag as? Boolean ?: true)
                    day.tag = selected
                    styleChoice(day, selected)
                }
            }

        val time = view.findViewById<TextView>(R.id.reminderTimeText)
        view.findViewById<View>(R.id.timePickerRow).setOnClickListener {
            TimePickerDialog(requireContext(), { _, hour, minute ->
                time.text = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
            }, 8, 0, true).show()
        }

        view.findViewById<View>(R.id.btnSaveReminder).setOnClickListener {
            if (medicine.text.isNullOrBlank()) {
                medicine.error = "Nhập tên thuốc"
                medicine.requestFocus()
                Toast.makeText(requireContext(), "Vui lòng nhập tên thuốc", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), "Demo hợp lệ — chưa lưu dữ liệu", Toast.LENGTH_SHORT).show()
                dismiss()
            }
        }

        val root = view.findViewById<View>(R.id.reminderDialogRoot)
        val padding = intArrayOf(root.paddingLeft, root.paddingTop, root.paddingRight, root.paddingBottom)
        ViewCompat.setOnApplyWindowInsetsListener(root) { target, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            target.setPadding(padding[0] + bars.left, padding[1] + bars.top,
                padding[2] + bars.right, padding[3] + maxOf(bars.bottom, ime.bottom))
            insets
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    private fun bindChoice(root: View, ids: List<Int>) {
        ids.forEach { id ->
            root.findViewById<View>(id).setOnClickListener { selected ->
                ids.forEach { choiceId ->
                    val choice = root.findViewById<TextView>(choiceId)
                    styleChoice(choice, choice === selected)
                }
            }
        }
    }

    private fun bindActivityTypeChoices(root: View) {
        val choices = listOf(
            Triple(R.id.typeMedicine, R.id.typeMedicineLabel, R.id.typeMedicineIcon),
            Triple(R.id.typeVitals, R.id.typeVitalsLabel, R.id.typeVitalsIcon),
            Triple(R.id.typeFollowUp, R.id.typeFollowUpLabel, R.id.typeFollowUpIcon)
        )
        choices.forEach { (containerId, _, _) ->
            root.findViewById<View>(containerId).setOnClickListener {
                updateActivityTypeChoice(root, containerId, choices)
            }
        }
        updateActivityTypeChoice(root, R.id.typeMedicine, choices)
    }

    private fun updateActivityTypeChoice(
        root: View,
        selectedId: Int,
        choices: List<Triple<Int, Int, Int>>
    ) {
        choices.forEach { (containerId, labelId, iconId) ->
            val selected = containerId == selectedId
            root.findViewById<View>(containerId).setBackgroundResource(
                if (selected) R.drawable.bg_primary_button else R.drawable.bg_login_badge
            )
            root.findViewById<TextView>(labelId).setTextColor(
                color(if (selected) R.color.on_primary else R.color.on_surface_variant)
            )
            root.findViewById<ImageView>(iconId).setColorFilter(
                color(if (selected) R.color.on_primary else R.color.primary)
            )
        }
    }

    private fun styleChoice(view: TextView, selected: Boolean) {
        view.setBackgroundResource(if (selected) R.drawable.bg_primary_button else R.drawable.bg_login_badge)
        view.setTextColor(color(if (selected) R.color.on_primary else R.color.on_surface_variant))
    }

    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)

    companion object { const val TAG = "ReminderDialogFragment" }
}
