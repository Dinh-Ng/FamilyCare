package com.familycare.notification

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.auth.SplashActivity
import com.familycare.data.model.MedicationLog
import com.familycare.data.repository.MedicationRepository
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReminderAlertDetailActivity : AppCompatActivity() {

    private val sessionManager by lazy { SessionManager(this) }
    private val medicationRepository by lazy { MedicationRepository() }
    private val firestore by lazy { FirebaseFirestore.getInstance() }

    private lateinit var btnCloseReminderDetail: ImageButton
    private lateinit var layoutActivityBadge: LinearLayout
    private lateinit var ivActivityTypeIcon: ImageView
    private lateinit var tvActivityTypeBadge: TextView
    private lateinit var layoutStatusBadge: LinearLayout
    private lateinit var tvAlertStatusBadge: TextView
    private lateinit var tvAlertScheduleTime: TextView
    private lateinit var tvAlertTaskTitle: TextView
    private lateinit var rowAlertDosage: LinearLayout
    private lateinit var tvAlertTaskDosageLabel: TextView
    private lateinit var tvAlertTaskDosage: TextView
    private lateinit var rowAlertTiming: LinearLayout
    private lateinit var tvAlertTaskTimingLabel: TextView
    private lateinit var tvAlertTaskTiming: TextView
    private lateinit var rowAlertNote: LinearLayout
    private lateinit var tvAlertTaskNote: TextView
    private lateinit var btnAlertMarkTaken: LinearLayout
    private lateinit var tvAlertMarkTakenLabel: TextView
    private lateinit var btnAlertMarkSkipped: LinearLayout
    private lateinit var tvAlertMarkSkippedLabel: TextView
    private lateinit var btnAlertGoHome: TextView

    private var familyId: String = ""
    private var medId: String = ""
    private var medName: String = ""
    private var dosage: String = ""
    private var mealTiming: String = ""
    private var note: String = ""
    private var scheduledTime: String = ""
    private var scheduledDate: String = ""
    private var notificationId: Int = 0
    private var memberId: String = ""
    private var activityType: String = MedicationUiHelper.ACTIVITY_MEDICINE
    private var currentStatus: String = MedicationLog.STATUS_PENDING
    private var isSubmitting: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_reminder_alert_detail)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true

        val rootView = findViewById<View>(R.id.rootReminderDetail)
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        if (!ensureValidSession()) return

        bindViews()
        setupListeners()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!ensureValidSession()) return
        handleIntent(intent)
    }

    private fun ensureValidSession(): Boolean {
        val currentUser = FirebaseAuth.getInstance().currentUser
        val resolvedFamilyId = intent?.getStringExtra(MedicationAlarmScheduler.EXTRA_FAMILY_ID)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: sessionManager.getFamilyId()?.trim().orEmpty()
        if (currentUser == null || !sessionManager.isLoggedIn() || resolvedFamilyId.isBlank()) {
            Log.e(
                "ReminderActionDebug",
                "ensureValidSession failed: currentUser=${currentUser?.uid}, isLoggedIn=${sessionManager.isLoggedIn()}, familyId='$resolvedFamilyId'"
            )
            startActivity(Intent(this, SplashActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            })
            finish()
            return false
        }
        return true
    }

    private fun bindViews() {
        btnCloseReminderDetail = findViewById(R.id.btnCloseReminderDetail)
        layoutActivityBadge = findViewById(R.id.layoutActivityBadge)
        ivActivityTypeIcon = findViewById(R.id.ivActivityTypeIcon)
        tvActivityTypeBadge = findViewById(R.id.tvActivityTypeBadge)
        layoutStatusBadge = findViewById(R.id.layoutStatusBadge)
        tvAlertStatusBadge = findViewById(R.id.tvAlertStatusBadge)
        tvAlertScheduleTime = findViewById(R.id.tvAlertScheduleTime)
        tvAlertTaskTitle = findViewById(R.id.tvAlertTaskTitle)
        rowAlertDosage = findViewById(R.id.rowAlertDosage)
        tvAlertTaskDosageLabel = findViewById(R.id.tvAlertTaskDosageLabel)
        tvAlertTaskDosage = findViewById(R.id.tvAlertTaskDosage)
        rowAlertTiming = findViewById(R.id.rowAlertTiming)
        tvAlertTaskTimingLabel = findViewById(R.id.tvAlertTaskTimingLabel)
        tvAlertTaskTiming = findViewById(R.id.tvAlertTaskTiming)
        rowAlertNote = findViewById(R.id.rowAlertNote)
        tvAlertTaskNote = findViewById(R.id.tvAlertTaskNote)
        btnAlertMarkTaken = findViewById(R.id.btnAlertMarkTaken)
        tvAlertMarkTakenLabel = findViewById(R.id.tvAlertMarkTakenLabel)
        btnAlertMarkSkipped = findViewById(R.id.btnAlertMarkSkipped)
        tvAlertMarkSkippedLabel = findViewById(R.id.tvAlertMarkSkippedLabel)
        btnAlertGoHome = findViewById(R.id.btnAlertGoHome)
    }

    private fun setupListeners() {
        btnCloseReminderDetail.setOnClickListener {
            navigateBackOrHome()
        }

        btnAlertMarkTaken.setOnClickListener {
            submitAction(MedicationLog.STATUS_TAKEN)
        }

        btnAlertMarkSkipped.setOnClickListener {
            submitAction(MedicationLog.STATUS_SKIPPED)
        }

        btnAlertGoHome.setOnClickListener {
            openHomeAndFinish()
        }
    }

    private fun handleIntent(sourceIntent: Intent?) {
        val rawMedId = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_MED_ID).orEmpty().trim()
        val rawTime = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_TIME).orEmpty().trim()
        val cachedEntry = MedicationAlarmScheduler.findCachedEntry(this, rawMedId, rawTime)

        isSubmitting = false
        familyId = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_FAMILY_ID)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cachedEntry?.familyId?.trim()?.takeIf { it.isNotBlank() }
            ?: sessionManager.getFamilyId()?.trim().orEmpty()
        medId = rawMedId
        memberId = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_MEMBER_ID)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cachedEntry?.memberId.orEmpty()
        scheduledTime = MedicationRepository.normalizeTime(
            rawTime.ifBlank { cachedEntry?.time.orEmpty() }
        ).ifBlank { "08:00" }
        scheduledDate = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_SCHEDULED_DATE)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        medName = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_MED_NAME)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cachedEntry?.medName.orEmpty()
        dosage = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_DOSAGE)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cachedEntry?.dosage.orEmpty()
        mealTiming = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_MEAL_TIMING)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cachedEntry?.mealTiming.orEmpty()
        note = sourceIntent?.getStringExtra(MedicationAlarmScheduler.EXTRA_NOTE)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cachedEntry?.note.orEmpty()
        notificationId = sourceIntent?.getIntExtra(MedicationAlarmScheduler.EXTRA_NOTIFICATION_ID, 0) ?: 0
        if (notificationId == 0 && medId.isNotBlank()) {
            notificationId = MedicationAlarmScheduler.buildRequestCode(medId, scheduledTime)
        }

        Log.d(
            "ReminderActionDebug",
            "onNotificationClick familyId=$familyId, reminderId=$medId, memberId=$memberId, timeSlot=$scheduledTime, dateKey=$scheduledDate, notificationId=$notificationId, currentUser=${FirebaseAuth.getInstance().currentUser?.uid}"
        )

        if (medId.isBlank() || medName.isBlank()) {
            Log.e(
                "ReminderActionDebug",
                "handleIntent missing required fields: medId='$medId', medName='$medName'"
            )
            Toast.makeText(this, "Không tìm thấy thông tin nhắc nhở.", Toast.LENGTH_SHORT).show()
            openHomeAndFinish()
            return
        }

        currentStatus = MedicationLog.STATUS_PENDING
        setSubmittingState(false, MedicationLog.STATUS_PENDING)
        renderReminderDetails()
        syncStatusFromFirestore()
    }

    private fun renderReminderDetails() {
        activityType = MedicationUiHelper.resolveActivityType(mealTiming, note)

        when (activityType) {
            MedicationUiHelper.ACTIVITY_VITALS -> {
                ivActivityTypeIcon.setImageResource(R.drawable.ic_reminder_vitals)
                tvActivityTypeBadge.text = MedicationUiHelper.ACTIVITY_VITALS
                tvAlertTaskDosageLabel.text = "Thời lượng / Chi tiết"
                tvAlertTaskTimingLabel.text = "Phân loại"
                tvAlertMarkTakenLabel.text = "Đã hoàn thành"
            }
            MedicationUiHelper.ACTIVITY_FOLLOW_UP -> {
                ivActivityTypeIcon.setImageResource(R.drawable.ic_reminder_followup)
                tvActivityTypeBadge.text = MedicationUiHelper.ACTIVITY_FOLLOW_UP
                tvAlertTaskDosageLabel.text = "Địa điểm / Nội dung"
                tvAlertTaskTimingLabel.text = "Phân loại"
                tvAlertMarkTakenLabel.text = "Đã hoàn thành"
            }
            else -> {
                ivActivityTypeIcon.setImageResource(R.drawable.ic_reminder_medicine)
                tvActivityTypeBadge.text = MedicationUiHelper.ACTIVITY_MEDICINE
                tvAlertTaskDosageLabel.text = "Liều lượng"
                tvAlertTaskTimingLabel.text = "Thời điểm"
                tvAlertMarkTakenLabel.text = "Đã uống thuốc"
            }
        }

        tvAlertScheduleTime.text = formatScheduleDateTime(scheduledTime, scheduledDate)
        tvAlertTaskTitle.text = medName

        if (dosage.isNotBlank()) {
            rowAlertDosage.visibility = View.VISIBLE
            tvAlertTaskDosage.text = dosage
        } else {
            rowAlertDosage.visibility = View.GONE
        }

        val displayTiming = mealTiming.ifBlank { activityType }
        if (displayTiming.isNotBlank()) {
            rowAlertTiming.visibility = View.VISIBLE
            tvAlertTaskTiming.text = displayTiming
        } else {
            rowAlertTiming.visibility = View.GONE
        }

        val cleanNote = MedicationUiHelper.cleanNoteForDisplay(note, mealTiming)
        if (cleanNote.isNotBlank()) {
            rowAlertNote.visibility = View.VISIBLE
            tvAlertTaskNote.text = cleanNote
        } else {
            rowAlertNote.visibility = View.GONE
        }

        tvAlertMarkSkippedLabel.text = "Bỏ qua cữ này"
        renderStatusBadge()
    }

    private fun renderStatusBadge() {
        when (currentStatus) {
            MedicationLog.STATUS_TAKEN -> {
                layoutStatusBadge.setBackgroundResource(R.drawable.bg_member_badge_mint)
                tvAlertStatusBadge.text = "Đã hoàn thành"
                tvAlertStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.primary))
            }
            MedicationLog.STATUS_SKIPPED -> {
                layoutStatusBadge.setBackgroundResource(R.drawable.bg_member_badge_gray)
                tvAlertStatusBadge.text = "Đã bỏ qua"
                tvAlertStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.on_surface_variant))
            }
            else -> {
                layoutStatusBadge.setBackgroundResource(R.drawable.bg_member_badge_coral)
                tvAlertStatusBadge.text = "Chờ thực hiện"
                tvAlertStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.tertiary))
            }
        }
    }

    private fun syncStatusFromFirestore() {
        val resolvedFamilyId = familyId.trim().ifBlank { sessionManager.getFamilyId()?.trim().orEmpty() }
        if (resolvedFamilyId.isBlank() || medId.isBlank()) return

        val logId = MedicationRepository.buildLogId(medId, scheduledDate, scheduledTime)
        lifecycleScope.launch {
            try {
                val logDoc = firestore.collection("families")
                    .document(resolvedFamilyId)
                    .collection("medicationLogs")
                    .document(logId)
                    .get()
                    .await()

                val existingLog = logDoc.toObject(MedicationLog::class.java)
                if (existingLog != null) {
                    currentStatus = existingLog.status.ifBlank { MedicationLog.STATUS_PENDING }
                    if (existingLog.memberId.isNotBlank()) {
                        memberId = existingLog.memberId
                    }
                    renderStatusBadge()
                }

                if (memberId.isBlank()) {
                    val medDoc = firestore.collection("families")
                        .document(resolvedFamilyId)
                        .collection("medications")
                        .document(medId)
                        .get()
                        .await()
                    memberId = medDoc.getString("memberId").orEmpty()
                }
            } catch (_: Exception) {
                // Keep default pending state if offline or log does not exist yet.
            }
        }
    }

    private fun submitAction(targetStatus: String) {
        if (isSubmitting) return
        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null) {
            Log.e("ReminderActionDebug", "submitAction aborted: currentUser is null")
            Toast.makeText(this, "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.", Toast.LENGTH_LONG).show()
            return
        }

        val resolvedFamilyId = familyId.trim().ifBlank { sessionManager.getFamilyId()?.trim().orEmpty() }
        if (resolvedFamilyId.isBlank() || medId.isBlank()) {
            Log.e(
                "ReminderActionDebug",
                "submitAction aborted due to missing data: familyId='$resolvedFamilyId', medId='$medId'"
            )
            val missingMsg = when {
                resolvedFamilyId.isBlank() && medId.isBlank() -> "Thiếu mã gia đình và mã nhắc nhở."
                resolvedFamilyId.isBlank() -> "Thiếu thông tin phiên gia đình."
                else -> "Thiếu mã lịch nhắc nhở (medId)."
            }
            Toast.makeText(this, missingMsg, Toast.LENGTH_LONG).show()
            return
        }

        val effectiveMemberId = memberId.trim().ifBlank { sessionManager.getUid().orEmpty().ifBlank { currentUser.uid } }
        val effectiveDate = scheduledDate.trim().ifBlank {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        }
        val normalizedTime = MedicationRepository.normalizeTime(scheduledTime)
        val logId = MedicationRepository.buildLogId(medId, effectiveDate, normalizedTime)
        setSubmittingState(true, targetStatus)

        lifecycleScope.launch {
            Log.d(
                "ReminderActionDebug",
                "startFirestoreWrite familyId=$resolvedFamilyId, logId=$logId, memberId=$effectiveMemberId, dateKey=$effectiveDate, timeSlot=$normalizedTime, status=$targetStatus, currentUser=${currentUser.uid}"
            )
            val result = medicationRepository.updateMedicationLogStatus(
                familyId = resolvedFamilyId,
                medId = medId,
                medName = medName,
                dosage = dosage,
                memberId = effectiveMemberId,
                date = effectiveDate,
                scheduledTime = normalizedTime,
                status = targetStatus
            )
            if (result.isSuccess) {
                Log.d(
                    "ReminderActionDebug",
                    "firestoreWriteSuccess logId=$logId, status=$targetStatus"
                )
                if (notificationId != 0) {
                    NotificationManagerCompat.from(this@ReminderAlertDetailActivity)
                        .cancel(notificationId)
                }
                MedicationAlarmScheduler.cancelNotification(
                    this@ReminderAlertDetailActivity,
                    medId,
                    normalizedTime
                )

                val message = if (targetStatus == MedicationLog.STATUS_TAKEN) {
                    if (activityType == MedicationUiHelper.ACTIVITY_MEDICINE) {
                        "Đã ghi nhận uống $medName."
                    } else {
                        "Đã ghi nhận hoàn thành $medName."
                    }
                } else {
                    "Đã bỏ qua cữ $medName."
                }
                Toast.makeText(this@ReminderAlertDetailActivity, message, Toast.LENGTH_SHORT).show()
                navigateBackOrHome()
            } else {
                val error = result.exceptionOrNull()
                Log.e(
                    "ReminderActionDebug",
                    "firestoreWriteFailed logId=$logId, message=${error?.message}",
                    error
                )
                setSubmittingState(false, targetStatus)
                Toast.makeText(
                    this@ReminderAlertDetailActivity,
                    error?.message ?: error?.localizedMessage ?: "Không thể cập nhật trạng thái.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun setSubmittingState(submitting: Boolean, targetStatus: String) {
        isSubmitting = submitting
        btnAlertMarkTaken.isEnabled = !submitting
        btnAlertMarkSkipped.isEnabled = !submitting
        btnAlertGoHome.isEnabled = !submitting
        if (submitting) {
            if (targetStatus == MedicationLog.STATUS_TAKEN) {
                tvAlertMarkTakenLabel.text = "Đang lưu..."
            } else {
                tvAlertMarkSkippedLabel.text = "Đang lưu..."
            }
        } else {
            tvAlertMarkTakenLabel.text = if (activityType == MedicationUiHelper.ACTIVITY_MEDICINE) {
                "Đã uống thuốc"
            } else {
                "Đã hoàn thành"
            }
            tvAlertMarkSkippedLabel.text = "Bỏ qua cữ này"
        }
    }

    private fun navigateBackOrHome() {
        if (isTaskRoot) {
            openHomeAndFinish()
        } else {
            finish()
        }
    }

    private fun openHomeAndFinish() {
        val homeIntent = Intent(this, HomeActivity::class.java).apply {
            putExtra(HomeActivity.EXTRA_USER_ROLE, SessionManager.toUiRole(sessionManager.getRole()))
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(homeIntent)
        finish()
    }

    private fun formatScheduleDateTime(time: String, dateStr: String): String {
        val parsedDate = MedicationUiHelper.parseDate(dateStr)
        val displayDate = if (parsedDate != null) {
            val formatted = SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("vi-VN")).format(parsedDate)
            if (dateStr == MedicationUiHelper.todayDateString()) {
                "Hôm nay, $formatted"
            } else {
                formatted
            }
        } else {
            dateStr
        }
        return if (time.isNotBlank() && displayDate.isNotBlank()) {
            "$time • $displayDate"
        } else {
            time.ifBlank { displayDate }
        }
    }

    companion object {
        const val EXTRA_FAMILY_ID = MedicationAlarmScheduler.EXTRA_FAMILY_ID
        const val EXTRA_MED_ID = MedicationAlarmScheduler.EXTRA_MED_ID
        const val EXTRA_MEMBER_ID = MedicationAlarmScheduler.EXTRA_MEMBER_ID
        const val EXTRA_MED_NAME = MedicationAlarmScheduler.EXTRA_MED_NAME
        const val EXTRA_DOSAGE = MedicationAlarmScheduler.EXTRA_DOSAGE
        const val EXTRA_MEAL_TIMING = MedicationAlarmScheduler.EXTRA_MEAL_TIMING
        const val EXTRA_NOTE = MedicationAlarmScheduler.EXTRA_NOTE
        const val EXTRA_SCHEDULED_TIME = MedicationAlarmScheduler.EXTRA_TIME
        const val EXTRA_SCHEDULED_DATE = MedicationAlarmScheduler.EXTRA_SCHEDULED_DATE
        const val EXTRA_NOTIFICATION_ID = MedicationAlarmScheduler.EXTRA_NOTIFICATION_ID

        fun createIntent(
            context: Context,
            familyId: String = "",
            medId: String,
            memberId: String = "",
            medName: String,
            dosage: String,
            mealTiming: String,
            note: String,
            scheduledTime: String,
            scheduledDate: String,
            notificationId: Int
        ): Intent {
            return Intent(context, ReminderAlertDetailActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MedicationAlarmScheduler.EXTRA_FAMILY_ID, familyId)
                putExtra(MedicationAlarmScheduler.EXTRA_MED_ID, medId)
                putExtra(MedicationAlarmScheduler.EXTRA_MEMBER_ID, memberId)
                putExtra(MedicationAlarmScheduler.EXTRA_MED_NAME, medName)
                putExtra(MedicationAlarmScheduler.EXTRA_DOSAGE, dosage)
                putExtra(MedicationAlarmScheduler.EXTRA_MEAL_TIMING, mealTiming)
                putExtra(MedicationAlarmScheduler.EXTRA_NOTE, note)
                putExtra(MedicationAlarmScheduler.EXTRA_TIME, MedicationRepository.normalizeTime(scheduledTime))
                putExtra(MedicationAlarmScheduler.EXTRA_SCHEDULED_DATE, scheduledDate)
                putExtra(MedicationAlarmScheduler.EXTRA_NOTIFICATION_ID, notificationId)
            }
        }
    }
}
