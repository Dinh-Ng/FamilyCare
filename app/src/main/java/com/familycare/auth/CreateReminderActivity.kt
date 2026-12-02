package com.familycare.auth

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.familycare.R

class CreateReminderActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_reminder)

        findViewById<View>(R.id.btnReminderBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSaveReminder).setOnClickListener {
            Toast.makeText(this, "Đã lưu lịch nhắc", Toast.LENGTH_SHORT).show()
        }
    }
}
