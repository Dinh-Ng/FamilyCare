package com.familycare.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import com.familycare.R

class CreateFamilyActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_family)
        findViewById<View>(R.id.btnCreateBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.createFamilyButton).setOnClickListener {
            startActivity(Intent(this, FamilyCreatedActivity::class.java))
        }
    }
}