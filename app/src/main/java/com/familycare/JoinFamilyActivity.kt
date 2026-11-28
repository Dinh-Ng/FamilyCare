package com.familycare

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity

class JoinFamilyActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_join_family)
        findViewById<android.view.View>(R.id.btnJoinBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.joinFamilyButton).setOnClickListener {
            startActivity(Intent(this, CreateFamilyActivity::class.java))
        }
    }
}