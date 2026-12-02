package com.familycare

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.familycare.ui.health.HealthFragment
import com.familycare.ui.home.HomeFragment
import com.familycare.ui.home.MemberHomeFragment
import com.familycare.ui.nutrition.NutritionFragment
import com.familycare.ui.schedule.ScheduleFragment
import com.google.android.material.bottomnavigation.BottomNavigationView

class HomeActivity : AppCompatActivity() {

    private var activeTabId: Int = R.id.nav_home
    private var userRole: String = ROLE_PARENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.view_home_bottom_nav)

        userRole = resolveUserRole(intent)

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
            userRole = savedInstanceState.getString(KEY_USER_ROLE, userRole)
        }

        bottomNav.setOnItemSelectedListener { item ->
            if (item.itemId == activeTabId) return@setOnItemSelectedListener true
            showTab(item.itemId, animate = true)
        }

        bottomNav.setOnItemReselectedListener {
            // Do nothing to avoid re-running animations on the active tab.
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newRole = resolveUserRole(intent)
        if (newRole != userRole) {
            userRole = newRole
            findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = R.id.nav_home
            showTab(R.id.nav_home, animate = false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_ACTIVE_TAB, activeTabId)
        outState.putString(KEY_USER_ROLE, userRole)
    }

    private fun resolveUserRole(intent: Intent?): String {
        val fromIntent = intent?.getStringExtra(EXTRA_USER_ROLE)
        if (!fromIntent.isNullOrBlank()) return fromIntent
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(KEY_USER_ROLE, ROLE_PARENT) ?: ROLE_PARENT
    }

    private fun fragmentTag(tabId: Int): String =
        if (tabId == R.id.nav_home) "tab_home_$userRole" else "tab_$tabId"

    private fun showTab(tabId: Int, animate: Boolean): Boolean {
        val targetTag = fragmentTag(tabId)
        val currentTag = fragmentTag(activeTabId)
        val fm = supportFragmentManager
        val targetFragment = fm.findFragmentByTag(targetTag) ?: createFragment(tabId)
            ?: return false

        val transaction = fm.beginTransaction()
        if (animate) {
            transaction.setCustomAnimations(R.anim.nav_fade_in, R.anim.nav_fade_out)
        }

        fm.fragments.forEach { existing ->
            if (existing.isAdded && existing != targetFragment && !existing.isHidden) {
                transaction.hide(existing)
            }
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
        R.id.nav_home -> if (userRole == ROLE_MEMBER) MemberHomeFragment() else HomeFragment()
        R.id.nav_health -> HealthFragment()
        R.id.nav_nutrition -> NutritionFragment()
        R.id.nav_schedule -> ScheduleFragment()
        else -> null
    }

    companion object {
        const val EXTRA_USER_ROLE = "extra_user_role"
        const val ROLE_PARENT = "PARENT"
        const val ROLE_MEMBER = "MEMBER"
        const val PREFS_NAME = "family_care_prefs"
        const val KEY_USER_ROLE = "user_role"
        private const val KEY_ACTIVE_TAB = "active_tab_id"
    }
}
