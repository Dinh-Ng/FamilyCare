package com.familycare

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.familycare.ui.health.HealthFragment
import com.familycare.ui.home.HomeFragment
import com.familycare.ui.nutrition.NutritionFragment
import com.familycare.ui.schedule.ScheduleFragment
import com.google.android.material.bottomnavigation.BottomNavigationView

class HomeActivity : AppCompatActivity() {

    private var activeTabId: Int = R.id.nav_home

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.view_home_bottom_nav)

        val rootLayout = findViewById<View>(R.id.rootLayout)
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNavigation)

        if (savedInstanceState == null) {
            showTab(R.id.nav_home, animate = false)
        } else {
            activeTabId = savedInstanceState.getInt(KEY_ACTIVE_TAB, R.id.nav_home)
        }

        bottomNav.setOnItemSelectedListener { item ->
            if (item.itemId == activeTabId) return@setOnItemSelectedListener true
            showTab(item.itemId, animate = true)
        }

        bottomNav.setOnItemReselectedListener {
            // Do nothing to avoid re-running animations on the active tab.
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_ACTIVE_TAB, activeTabId)
    }

    private fun showTab(tabId: Int, animate: Boolean): Boolean {
        val targetTag = "tab_$tabId"
        val currentTag = "tab_$activeTabId"
        val fm = supportFragmentManager
        val targetFragment = fm.findFragmentByTag(targetTag) ?: createFragment(tabId)
            ?: return false

        val transaction = fm.beginTransaction()
        if (animate) {
            transaction.setCustomAnimations(R.anim.nav_fade_in, R.anim.nav_fade_out)
        }

        fm.findFragmentByTag(currentTag)?.let { current ->
            if (current != targetFragment) transaction.hide(current)
        }

        if (targetFragment.isAdded) {
            transaction.show(targetFragment)
        } else {
            transaction.add(R.id.fragmentContainer, targetFragment, targetTag)
        }

        transaction.commit()
        activeTabId = tabId
        return true
    }

    private fun createFragment(tabId: Int): Fragment? = when (tabId) {
        R.id.nav_home -> HomeFragment()
        R.id.nav_health -> HealthFragment()
        R.id.nav_nutrition -> NutritionFragment()
        R.id.nav_schedule -> ScheduleFragment()
        else -> null
    }

    companion object {
        private const val KEY_ACTIVE_TAB = "active_tab_id"
    }
}
