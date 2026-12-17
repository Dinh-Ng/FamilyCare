package com.familycare

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.familycare.auth.RoleSelectionActivity
import com.familycare.data.repository.AuthRepository
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.MedicationRepository
import com.familycare.notification.MedicationAlarmScheduler
import com.familycare.ui.health.HealthDashboardFragment
import com.familycare.ui.health.HealthFragment
import com.familycare.ui.home.HomeFragment
import com.familycare.ui.home.MemberHomeFragment
import com.familycare.ui.nutrition.MemberMealFragment
import com.familycare.ui.nutrition.NutritionFragment
import com.familycare.ui.schedule.ScheduleFragment
import com.familycare.util.SessionManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class HomeActivity : AppCompatActivity() {

    private val sessionManager by lazy { SessionManager(this) }
    private val authRepository by lazy { AuthRepository() }
    private val familyRepository by lazy { FamilyRepository() }

    private var userRole: String = ROLE_PARENT
    private var activeTabId: Int = R.id.nav_home
    private var isHandlingMemberRemoval: Boolean = false
    private var medicationAlarmsJob: Job? = null
    private var membershipStatusJob: Job? = null
    private var familyMembersJob: Job? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // No-op: alarms still schedule; notifications show when permission is granted.
    }

    private val exactAlarmSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        if (MedicationAlarmScheduler.canScheduleExactAlarms(this)) {
            MedicationAlarmScheduler.rescheduleFromCache(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.view_home_bottom_nav)

        userRole = resolveUserRole(intent)
        activeTabId = defaultTabForRole(userRole)

        val rootLayout = findViewById<View>(R.id.rootLayout)
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNavigation)
        setupBottomMenu(bottomNav)

        if (savedInstanceState == null) {
            showTab(activeTabId, animate = false)
        } else {
            userRole = savedInstanceState.getString(KEY_USER_ROLE, userRole)
            activeTabId = savedInstanceState.getInt(KEY_ACTIVE_TAB, defaultTabForRole(userRole))
            setupBottomMenu(bottomNav)
            bottomNav.selectedItemId = activeTabId
        }

        bottomNav.setOnItemSelectedListener { item ->
            if (item.itemId == activeTabId) return@setOnItemSelectedListener true
            showTab(item.itemId, animate = true)
        }

        bottomNav.setOnItemReselectedListener {
            // Do nothing to avoid re-running animations on the active tab.
        }

        requestNotificationPermissionIfNeeded()
        requestExactAlarmPermissionIfNeeded()
        observeMedicationAlarms()
        observeMemberMembershipIfNeeded()
    }

    private fun requestNotificationPermissionIfNeeded() {
        MedicationAlarmScheduler.ensureNotificationChannel(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun requestExactAlarmPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (MedicationAlarmScheduler.canScheduleExactAlarms(this)) return

        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_EXACT_ALARM_PROMPTED, false)) return
        prefs.edit().putBoolean(KEY_EXACT_ALARM_PROMPTED, true).apply()

        AlertDialog.Builder(this)
            .setTitle("Cấp quyền báo thức chính xác")
            .setMessage(
                "Để nhắc uống thuốc đúng giờ ngay cả khi đóng ứng dụng khỏi Đa nhiệm hoặc máy ở chế độ tiết kiệm pin, vui lòng bật quyền \"Báo thức & lời nhắc\" cho Family Care."
            )
            .setPositiveButton("Mở cài đặt") { _, _ ->
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:$packageName")
                }
                exactAlarmSettingsLauncher.launch(intent)
            }
            .setNegativeButton("Để sau", null)
            .show()
    }

    private fun observeMedicationAlarms() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        val uid = authRepository.currentUid ?: sessionManager.getUid().orEmpty()
        if (uid.isBlank()) {
            MedicationAlarmScheduler.cancelAllAlarms(this)
            return
        }
        if (familyId.isBlank()) return

        val medicationRepository = MedicationRepository()
        medicationAlarmsJob?.cancel()
        medicationAlarmsJob = lifecycleScope.launch {
            medicationRepository.observeActiveMedications(
                familyId = familyId,
                memberId = uid
            )
                .catch { error ->
                    if (shouldIgnoreFirestoreEvent()) return@catch
                    if (userRole == ROLE_MEMBER && isPermissionDenied(error)) {
                        handleMemberRemovedFromFamily()
                    }
                }
                .collect { medications ->
                    if (shouldIgnoreFirestoreEvent()) return@collect
                    val ownMedications = medications.filter { it.isActive && it.memberId == uid }
                    MedicationAlarmScheduler.syncMedications(this@HomeActivity, ownMedications, familyId)
                }
        }
    }

    private fun observeMemberMembershipIfNeeded() {
        if (userRole != ROLE_MEMBER) return
        val familyId = sessionManager.getFamilyId().orEmpty()
        val currentUid = sessionManager.getUid()
            ?: authRepository.currentUid.orEmpty()
        if (familyId.isBlank() || currentUid.isBlank()) return

        membershipStatusJob?.cancel()
        membershipStatusJob = lifecycleScope.launch {
            familyRepository.observeMembershipStatus(familyId, currentUid)
                .catch { error ->
                    if (shouldIgnoreFirestoreEvent()) return@catch
                    if (isPermissionDenied(error)) {
                        handleMemberRemovedFromFamily()
                    }
                }
                .collect { isStillMember ->
                    if (shouldIgnoreFirestoreEvent()) return@collect
                    if (!isStillMember) {
                        handleMemberRemovedFromFamily()
                    }
                }
        }

        familyMembersJob?.cancel()
        familyMembersJob = lifecycleScope.launch {
            familyRepository.observeFamilyMembers(familyId)
                .catch { error ->
                    if (shouldIgnoreFirestoreEvent()) return@catch
                    if (isPermissionDenied(error)) {
                        handleMemberRemovedFromFamily()
                    }
                }
                .collect { members ->
                    if (shouldIgnoreFirestoreEvent() || isHandlingMemberRemoval) return@collect
                    if (members.isNotEmpty() && members.none { it.uid == currentUid }) {
                        val stillMember = familyRepository.isUserStillMember(familyId, currentUid)
                            .getOrNull()
                        if (stillMember == false) {
                            handleMemberRemovedFromFamily()
                        }
                    }
                }
        }
    }

    private fun shouldIgnoreFirestoreEvent(): Boolean {
        return SessionManager.isLoggingOut ||
            authRepository.currentUid.isNullOrBlank() ||
            !sessionManager.isLoggedIn()
    }

    fun handleMemberRemovedFromFamily() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        val currentUid = sessionManager.getUid()
            ?: authRepository.currentUid.orEmpty()
        if (isHandlingMemberRemoval ||
            SessionManager.isLoggingOut ||
            authRepository.currentUid.isNullOrBlank() ||
            !sessionManager.isLoggedIn() ||
            familyId.isBlank() ||
            currentUid.isBlank() ||
            SessionManager.toUiRole(sessionManager.getRole()) != ROLE_MEMBER ||
            isFinishing ||
            isDestroyed
        ) {
            return
        }
        isHandlingMemberRemoval = true

        lifecycleScope.launch {
            val verifyResult = familyRepository.isUserStillMember(familyId, currentUid)
            if (verifyResult.isFailure) {
                Log.w(
                    "HomeMembershipDebug",
                    "Failed to verify membership on server; keeping current family session",
                    verifyResult.exceptionOrNull()
                )
                isHandlingMemberRemoval = false
                return@launch
            }
            if (verifyResult.getOrNull() == true) {
                Log.w(
                    "HomeMembershipDebug",
                    "Ignored false-positive removal signal; member still exists on server"
                )
                isHandlingMemberRemoval = false
                observeMedicationAlarms()
                observeMemberMembershipIfNeeded()
                return@launch
            }
            if (shouldIgnoreFirestoreEvent() || isFinishing || isDestroyed) {
                isHandlingMemberRemoval = false
                return@launch
            }

            authRepository.clearOwnFamilyBinding()
            MedicationAlarmScheduler.cancelAllAlarms(this@HomeActivity)
            sessionManager.clearFamilyInfo()
            Toast.makeText(
                this@HomeActivity,
                "Bạn đã được quản trị viên xóa khỏi gia đình",
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(this@HomeActivity, RoleSelectionActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }
    }

    override fun onDestroy() {
        medicationAlarmsJob?.cancel()
        membershipStatusJob?.cancel()
        familyMembersJob?.cancel()
        super.onDestroy()
    }

    private fun isPermissionDenied(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is FirebaseFirestoreException &&
                current.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newRole = resolveUserRole(intent)
        if (newRole != userRole) {
            userRole = newRole
            val defaultTab = defaultTabForRole(userRole)
            val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNavigation)
            setupBottomMenu(bottomNav)
            bottomNav.selectedItemId = defaultTab
            showTab(defaultTab, animate = false)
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

    private fun defaultTabForRole(role: String): Int =
        if (role == ROLE_MEMBER) R.id.nav_member_schedule else R.id.nav_home

    private fun setupBottomMenu(bottomNav: BottomNavigationView) {
        val menuRes = if (userRole == ROLE_MEMBER) {
            R.menu.bottom_nav_menu_member
        } else {
            R.menu.bottom_nav_menu
        }
        bottomNav.menu.clear()
        bottomNav.inflateMenu(menuRes)
    }

    private fun fragmentTag(tabId: Int): String = "tab_${userRole}_$tabId"

    private fun showTab(tabId: Int, animate: Boolean): Boolean {
        val targetTag = fragmentTag(tabId)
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
        R.id.nav_member_schedule -> MemberHomeFragment()
        R.id.nav_health -> HealthFragment()
        R.id.nav_member_health -> HealthDashboardFragment()
        R.id.nav_nutrition -> NutritionFragment()
        R.id.nav_member_meal -> MemberMealFragment()
        R.id.nav_schedule -> ScheduleFragment()
        else -> null
    }

    fun openAccountActivity() {
        startActivity(Intent(this, AccountActivity::class.java))
    }

    @Deprecated(
        message = "Replaced by AccountActivity",
        replaceWith = ReplaceWith("openAccountActivity()")
    )
    fun showLogoutConfirmDialog() {
        openAccountActivity()
    }

    companion object {
        const val EXTRA_USER_ROLE = "extra_user_role"
        const val ROLE_PARENT = "PARENT"
        const val ROLE_MEMBER = "MEMBER"
        const val PREFS_NAME = "family_care_prefs"
        const val KEY_USER_ROLE = "user_role"
        private const val KEY_ACTIVE_TAB = "active_tab_id"
        private const val KEY_EXACT_ALARM_PROMPTED = "exact_alarm_prompted"
    }
}
