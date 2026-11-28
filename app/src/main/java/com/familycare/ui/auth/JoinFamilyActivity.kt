package com.familycare.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import com.familycare.R

class JoinFamilyActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_join_family)
        findViewById<View>(R.id.btnJoinBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.joinFamilyButton).setOnClickListener {
            startActivity(Intent(this, CreateFamilyActivity::class.java))
        }
    }
}