package com.familycare.ui.home

import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.familycare.HomeActivity
import com.familycare.R
import com.familycare.data.model.MedicationLog
import com.familycare.data.model.User
import com.familycare.data.repository.AuthRepository
import com.familycare.data.repository.FamilyRepository
import com.familycare.data.repository.MedicationRepository
import com.familycare.reminder.ReminderDialogFragment
import com.familycare.util.MedicationDoseItem
import com.familycare.util.MedicationUiHelper
import com.familycare.util.SessionManager
import com.google.android.material.imageview.ShapeableImageView
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale

class MemberHomeFragment : Fragment() {

    private val authRepository by lazy { AuthRepository() }
    private val familyRepository by lazy { FamilyRepository() }
    private val medicationRepository by lazy { MedicationRepository() }
    private lateinit var sessionManager: SessionManager

    private lateinit var btnUserAccount: ShapeableImageView
    private lateinit var ivMemberAvatar: ShapeableImageView
    private lateinit var tvProgressLabel: TextView
    private lateinit var tvProgressPercent: TextView
    private lateinit var pbProgressRing: ProgressBar
    private lateinit var scheduleContainer: LinearLayout
    private lateinit var tvScheduleEmpty: TextView

    private var cachedMemberRelation: String = ""
    private var isSyncingAvatarFromRemote: Boolean = false
    private var medicationsJob: Job? = null
    private var observedTodayDate: String = ""
    private var latestDoseItems: List<MedicationDoseItem> = emptyList()
    private var currentFamilyId: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_member_homes, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sessionManager = SessionManager(requireContext())

        btnUserAccount = view.findViewById(R.id.btnUserAccount)
        ivMemberAvatar = view.findViewById(R.id.ivMemberAvatar)
        tvProgressLabel = view.findViewById(R.id.tvProgressLabel)
        tvProgressPercent = view.findViewById(R.id.tvMemberProgressPercent)
        pbProgressRing = view.findViewById(R.id.pbMemberProgressRing)
        scheduleContainer = view.findViewById(R.id.memberScheduleContainer)
        tvScheduleEmpty = view.findViewById(R.id.tvMemberScheduleEmpty)

        refreshHeaderInfo()
        loadCurrentUserAvatar()
        view.findViewById<TextView>(R.id.tvDateHeader)?.text =
            MedicationUiHelper.formatDayHeader(Date(), isToday = true).uppercase(Locale("vi", "VN"))

        btnUserAccount.setOnClickListener {
            (activity as? HomeActivity)?.openAccountActivity()
        }

        view.findViewById<View>(R.id.btnAddMemberSchedule)?.setOnClickListener {
            ReminderDialogFragment().show(parentFragmentManager, ReminderDialogFragment.TAG)
        }

        observeMyTodayMedications()
    }

    override fun onResume() {
        super.onResume()
        currentFamilyId = sessionManager.getFamilyId().orEmpty()
        refreshHeaderInfo()
        loadCurrentUserAvatar()
        view?.findViewById<TextView>(R.id.tvDateHeader)?.text =
            MedicationUiHelper.formatDayHeader(Date(), isToday = true).uppercase(Locale("vi", "VN"))
        renderMemberDoses(currentFamilyId, latestDoseItems)
        if (medicationsJob?.isActive != true || observedTodayDate != MedicationUiHelper.todayDateString()) {
            observeMyTodayMedications()
        }
    }

    private fun refreshHeaderInfo() {
        val root = view ?: return
        sessionManager.getFamilyName()?.takeIf { it.isNotBlank() }?.let { familyName ->
            root.findViewById<TextView>(R.id.tvFamilyTitle)?.text = familyName
        }
        sessionManager.getFullName()?.takeIf { it.isNotBlank() }?.let { fullName ->
            root.findViewById<TextView>(R.id.tvGreetingTitle)?.text =
                "Chào $fullName, chúc ngày an lành!"
        }
    }

    private fun loadCurrentUserAvatar() {
        if (!isAdded || view == null) return
        val currentUid = sessionManager.getUid()?.takeIf { it.isNotBlank() }
            ?: authRepository.currentUid.orEmpty()
        val familyId = sessionManager.getFamilyId().orEmpty()
        val localAvatarKey = sessionManager.getAvatarKey()?.trim().orEmpty()
        val role = SessionManager.toFirestoreRole(sessionManager.getRole())

        applyMemberAvatars(
            avatarKey = localAvatarKey,
            fallbackRelation = cachedMemberRelation,
            fallbackRole = role
        )

        if (currentUid.isNotBlank() && (localAvatarKey.isBlank() || cachedMemberRelation.isBlank()) && !isSyncingAvatarFromRemote) {
            isSyncingAvatarFromRemote = true
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    var resolvedKey = localAvatarKey
                    var resolvedRole = role

                    if (resolvedKey.isBlank()) {
                        authRepository.fetchUser(currentUid).onSuccess { user ->
                            if (!isAdded || view == null) return@onSuccess
                            if (user != null) {
                                resolvedRole = user.role
                                val userAvatar = user.avatarKey.trim()
                                if (userAvatar.isNotBlank()) {
                                    resolvedKey = userAvatar
                                    sessionManager.saveAvatarKey(userAvatar)
                                }
                            }
                        }
                    }

                    if (familyId.isNotBlank() && (resolvedKey.isBlank() || cachedMemberRelation.isBlank())) {
                        familyRepository.fetchFamilyMember(familyId, currentUid).onSuccess { member ->
                            if (!isAdded || view == null) return@onSuccess
                            if (member != null) {
                                if (member.relation.isNotBlank()) {
                                    cachedMemberRelation = member.relation
                                }
                                if (resolvedKey.isBlank() && member.avatarKey.isNotBlank()) {
                                    resolvedKey = member.avatarKey.trim()
                                    sessionManager.saveAvatarKey(resolvedKey)
                                }
                            }
                        }
                    }

                    if (isAdded && view != null) {
                        applyMemberAvatars(
                            avatarKey = resolvedKey,
                            fallbackRelation = cachedMemberRelation,
                            fallbackRole = resolvedRole
                        )
                    }
                } finally {
                    isSyncingAvatarFromRemote = false
                }
            }
        }
    }

    private fun applyMemberAvatars(
        avatarKey: String?,
        fallbackRelation: String?,
        fallbackRole: String?
    ) {
        if (!isAdded || view == null) return
        val explicitDrawable = MedicationUiHelper.resolveAvatarByKey(avatarKey)
        btnUserAccount.imageTintList = null
        btnUserAccount.scaleType = ImageView.ScaleType.CENTER_CROP
        btnUserAccount.setImageResource(explicitDrawable ?: R.drawable.ic_member_user_account)

        val greetingDrawable = MedicationUiHelper.resolveAvatarDrawable(
            avatarKey = avatarKey,
            fallbackRelation = fallbackRelation,
            fallbackRole = fallbackRole
        )
        ivMemberAvatar.imageTintList = null
        ivMemberAvatar.scaleType = ImageView.ScaleType.CENTER_CROP
        ivMemberAvatar.setImageResource(greetingDrawable)
    }

    private fun observeMyTodayMedications() {
        val familyId = sessionManager.getFamilyId().orEmpty()
        val currentUid = sessionManager.getUid().orEmpty()
        currentFamilyId = familyId
        if (familyId.isBlank() || currentUid.isBlank()) {
            medicationsJob?.cancel()
            medicationsJob = null
            renderMemberDoses("", emptyList())
            return
        }

        val today = MedicationUiHelper.todayDateString()
        observedTodayDate = today
        medicationsJob?.cancel()
        medicationsJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    medicationRepository.observeActiveMedications(familyId, memberId = currentUid),
                    medicationRepository.observeMedicationLogsByDate(familyId, today, memberId = currentUid)
                ) { meds, logs ->
                    MedicationUiHelper.buildDoseItems(meds, logs, today)
                }
                    .catch { error ->
                        if (isPermissionDenied(error)) {
                            Log.w("MemberHomeFragment", "Member stream PERMISSION_DENIED", error)
                            (activity as? HomeActivity)?.handleMemberRemovedFromFamily()
                            return@catch
                        }
                        if (!isAdded || view == null) return@catch
                        Toast.makeText(
                            requireContext(),
                            error.localizedMessage ?: "Không thể tải lịch thuốc hôm nay.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .collect { items ->
                        latestDoseItems = items
                        renderMemberDoses(familyId, items)
                    }
            }
        }
    }

    private fun renderMemberDoses(familyId: String, items: List<MedicationDoseItem>) {
        val total = items.size
        val taken = items.count { it.isTaken }
        val percent = if (total == 0) 0 else ((taken * 100) / total).coerceIn(0, 100)

        tvProgressLabel.text = "$taken/$total Đã hoàn thành"
        tvProgressPercent.text = "$percent%"
        pbProgressRing.progress = percent

        scheduleContainer.removeAllViews()
        if (items.isEmpty()) {
            tvScheduleEmpty.visibility = View.VISIBLE
            return
        }
        tvScheduleEmpty.visibility = View.GONE

        val grouped = items.groupBy { MedicationUiHelper.timeGroupIndex(it.scheduledTime) }
        val periodTitles = mapOf(0 to "Sáng", 1 to "Trưa", 2 to "Tối")
        val inflater = LayoutInflater.from(requireContext())

        for (groupIdx in listOf(0, 1, 2)) {
            val groupItems = grouped[groupIdx].orEmpty()
            if (groupItems.isEmpty()) continue

            val firstTime = groupItems.first().scheduledTime
            scheduleContainer.addView(
                buildPeriodHeader(periodTitles[groupIdx].orEmpty(), firstTime, groupItems)
            )

            groupItems.forEach { item ->
                val card = inflater.inflate(R.layout.item_member_dose_card, scheduleContainer, false)
                bindMemberDoseCard(familyId, card, item)
                scheduleContainer.addView(card)
            }
        }
    }

    private fun buildPeriodHeader(
        periodTitle: String,
        sampleTime: String,
        items: List<MedicationDoseItem>
    ): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = resources.getDimensionPixelSize(R.dimen.space_md)
            }
        }

        val dotSize = resources.getDimensionPixelSize(R.dimen.badge_dot_size)
        val dot = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                marginEnd = resources.getDimensionPixelSize(R.dimen.space_sm)
            }
            setImageResource(R.drawable.bg_green_dot)
        }

        val titleView = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_TitleMedium)
            text = "$periodTitle "
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
        }

        val timeView = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_BodyMedium)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            text = "($sampleTime)"
            setTextColor(ContextCompat.getColor(ctx, R.color.on_surface_variant))
        }

        val allTaken = items.all { it.isTaken }
        val statusText = when {
            allTaken -> "Đã uống"
            items.any { it.isSkipped } -> "Có cữ bỏ qua"
            else -> "Chờ uống"
        }
        val statusBadge = TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_FamilyCare_LabelMedium)
            val padH = resources.getDimensionPixelSize(R.dimen.space_md)
            val padV = resources.getDimensionPixelSize(R.dimen.space_xs)
            setPadding(padH, padV, padH, padV)
            text = statusText
            setBackgroundResource(
                if (allTaken) R.drawable.bg_member_badge_mint else R.drawable.bg_member_badge_coral
            )
            setTextColor(
                ContextCompat.getColor(ctx, if (allTaken) R.color.primary else R.color.tertiary)
            )
        }

        row.addView(dot)
        row.addView(titleView)
        row.addView(timeView)
        row.addView(statusBadge)
        return row
    }

    private fun bindMemberDoseCard(familyId: String, card: View, item: MedicationDoseItem) {
        val med = item.medication
        card.findViewById<TextView>(R.id.tvMemberDoseTitle).text = med.name
        card.findViewById<TextView>(R.id.tvMemberDoseQty).text =
            med.dosage.ifBlank { "1 lần" }

        val statusSuffix = when (item.status) {
            MedicationLog.STATUS_TAKEN -> "Đã uống"
            MedicationLog.STATUS_SKIPPED -> "Đã bỏ qua"
            else -> "Chờ uống"
        }
        card.findViewById<TextView>(R.id.tvMemberDoseSubtitle).text =
            listOf(item.scheduledTime, med.mealTiming, statusSuffix)
                .filter { it.isNotBlank() }
                .joinToString(" • ")

        card.findViewById<View>(R.id.cardMemberDoseRoot).setOnClickListener {
            MedicationDetailBottomSheet.newInstance(familyId, item)
                .show(parentFragmentManager, MedicationDetailBottomSheet.TAG)
        }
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
}
