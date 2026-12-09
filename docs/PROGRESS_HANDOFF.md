# Family Care - Agent Handoff State

## 1. Tiến độ tổng thể

- [x] Phase 0: Hoàn thiện toàn bộ giao diện UI/UX (Auth flow, Bottom Navigation theo role, các màn hình chính của Bố/Mẹ & Ông/Bà với fake data tĩnh)
- [x] Phase 1: Setup dependencies (`kotlinx-coroutines-play-services`, `lifecycle-viewmodel-ktx`), Data Classes (`data/model/`) & `AuthRepository`
- [x] Phase 2: Nối backend màn Đăng nhập (`LoginActivity`) & Đăng ký (`RegisterAccountActivity`) với Firebase Auth + `users/{uid}`
- [x] Phase 3: Luồng Tạo gia đình (`CreateFamilyActivity`) & Nhập mã mời (`JoinFamilyActivity`) dùng `WriteBatch` (`FamilyRepository`)
- [x] Phase 4: Lịch thuốc & Nhật ký cữ thuốc (`MedicationRepository`)
- [x] Phase 5: Thực đơn dinh dưỡng (`MealRepository`) & Chỉ số sức khỏe (`HealthMetricRepository`)
- [x] Phase 6: Local `AlarmManager` / `NotificationCompat` đồng bộ lịch uống thuốc từ Firestore (HOÀN THÀNH)
- [x] Phase 7: Rà soát & Bổ sung tiện ích hoàn thiện bản demo (Đăng xuất, Xem/Sao chép mã mời gia đình cho Admin, Rà soát quyền UI & Alarm) — **Release/Demo Ready**

## 2. Interface Map (Các thành phần hiện có trong codebase)

> Đã hoàn thành tầng `data/model/`, `data/repository/AuthRepository.kt` và `util/SessionManager.kt` cho Phase 1; các màn hình UI vẫn đang chạy bằng điều hướng tĩnh và chưa gắn ViewModel/Repository.

- **Data Models (`app/src/main/java/com/familycare/data/model/`):**
  - `User` (`User.kt`):
    - Constructor: `User(val uid: String = "", val fullName: String = "", val email: String = "", val avatarKey: String = "", val familyId: String? = null, val role: String = ROLE_MEMBER, @ServerTimestamp val createdAt: Date? = null)`
    - Constants: `User.ROLE_ADMIN = "ADMIN"`, `User.ROLE_MEMBER = "MEMBER"`.
  - Các model khác: `InviteCode`, `Family`, `FamilyMember` (+ `HealthProfile`), `Medication`, `MedicationLog`, `Meal`, `HealthMetric` (đều có giá trị mặc định cho mọi field và `@ServerTimestamp`).
- **Repositories & Utils:**
  - `AuthRepository` (`app/src/main/java/com/familycare/data/repository/AuthRepository.kt`):
    - Constructor: `AuthRepository(private val auth: FirebaseAuth = FirebaseAuth.getInstance(), private val db: FirebaseFirestore = FirebaseFirestore.getInstance())`
    - Public properties: `val currentUser: FirebaseUser?`, `val currentUid: String?`
    - Public methods:
      - `suspend fun signInWithEmail(email: String, password: String): Result<User>`
      - `suspend fun registerWithEmail(fullName: String, email: String, password: String): Result<User>`
      - `suspend fun signInWithGoogle(idToken: String): Result<User>`
      - `suspend fun completeGoogleFirebaseUser(firebaseUser: FirebaseUser): Result<User>`
      - `fun buildGoogleOAuthProvider(): OAuthProvider`
      - `fun getPendingAuthResult(): Task<AuthResult>?`
      - `suspend fun sendPasswordResetEmail(email: String): Result<Unit>`
      - `suspend fun fetchUser(uid: String): Result<User?>`
      - `suspend fun updateUserRole(uid: String, role: String): Result<Unit>`
      - `fun signOut()`
  - `FamilyRepository` (`app/src/main/java/com/familycare/data/repository/FamilyRepository.kt`):
    - Constructor: `FamilyRepository(private val auth: FirebaseAuth = FirebaseAuth.getInstance(), private val db: FirebaseFirestore = FirebaseFirestore.getInstance())`
    - Public methods:
      - `suspend fun createFamily(familyName: String, emergencyPhone: String, creatorName: String = ""): Result<Family>`
      - `suspend fun joinFamily(inviteCode: String, memberName: String = ""): Result<InviteCode>`
      - `suspend fun fetchFamily(familyId: String): Result<Family?>`
      - `suspend fun fetchFamilyMembers(familyId: String): Result<List<FamilyMember>>`
      - `fun observeFamilyMembers(familyId: String): Flow<List<FamilyMember>>`
      - `suspend fun updateHealthProfile(familyId: String, uid: String, healthProfile: HealthProfile): Result<Unit>`
  - `MealRepository` (`app/src/main/java/com/familycare/data/repository/MealRepository.kt`):
    - Constructor: `MealRepository(private val auth: FirebaseAuth = FirebaseAuth.getInstance(), private val db: FirebaseFirestore = FirebaseFirestore.getInstance())`
    - Public methods:
      - `suspend fun addMeal(familyId: String, meal: Meal): Result<Meal>`
      - `suspend fun updateMeal(familyId: String, meal: Meal): Result<Unit>`
      - `suspend fun deleteMeal(familyId: String, mealId: String): Result<Unit>`
      - `fun observeMealsByDate(familyId: String, date: String, mealType: String? = null): Flow<List<Meal>>`
  - `HealthMetricRepository` (`app/src/main/java/com/familycare/data/repository/HealthMetricRepository.kt`):
    - Constructor: `HealthMetricRepository(private val auth: FirebaseAuth = FirebaseAuth.getInstance(), private val db: FirebaseFirestore = FirebaseFirestore.getInstance())`
    - Public methods:
      - `suspend fun addHealthMetric(familyId: String, metric: HealthMetric): Result<HealthMetric>`
      - `suspend fun updateHealthMetric(familyId: String, metric: HealthMetric): Result<Unit>`
      - `suspend fun deleteHealthMetric(familyId: String, metricId: String): Result<Unit>`
      - `fun observeHealthMetrics(familyId: String, memberId: String? = null, type: String? = null, limitCount: Long = DEFAULT_LIMIT): Flow<List<HealthMetric>>`
  - `MedicationRepository` (`app/src/main/java/com/familycare/data/repository/MedicationRepository.kt`):
    - Constructor: `MedicationRepository(private val auth: FirebaseAuth = FirebaseAuth.getInstance(), private val db: FirebaseFirestore = FirebaseFirestore.getInstance())`
    - Public exception: `MedicationRepository.DuplicateMedicationException(message: String, val duplicateMedication: Medication, val overlappingTimes: List<String>)`
    - Public methods:
      - `suspend fun findDuplicateActiveMedication(familyId: String, medication: Medication): Result<Medication?>`
      - `suspend fun addMedication(familyId: String, medication: Medication): Result<Medication>`
      - `suspend fun updateMedication(familyId: String, medication: Medication): Result<Unit>`
      - `suspend fun setMedicationActive(familyId: String, medId: String, isActive: Boolean): Result<Unit>`
      - `suspend fun deleteMedication(familyId: String, medId: String): Result<Unit>`
      - `fun observeActiveMedications(familyId: String, memberId: String? = null): Flow<List<Medication>>`
      - `suspend fun updateMedicationLogStatus(familyId: String, medId: String, medName: String, dosage: String, memberId: String, date: String, scheduledTime: String, status: String): Result<MedicationLog>`
      - `fun observeMedicationLogsByDate(familyId: String, date: String, memberId: String? = null): Flow<List<MedicationLog>>`
    - Companion functions:
      - `fun normalizeMedicationName(name: String): String`
      - `fun normalizeTime(rawTime: String): String`
      - `fun buildLogId(medId: String, date: String, scheduledTime: String): String` (`"{medId}_{yyyy-MM-dd}_{HHmm}"`)
  - `MedicationUiHelper` & `MedicationDoseItem` (`app/src/main/java/com/familycare/util/MedicationUiHelper.kt`): Helper dựng danh sách cữ thuốc theo ngày (`buildDoseItems`), định dạng ngày/tuần và map avatar thành viên (`resolveMemberAvatar`).
  - **Local Notification & Alarm (`app/src/main/java/com/familycare/notification/`):**
    - `MedicationAlarmScheduler` (`MedicationAlarmScheduler.kt`):
      - `const val CHANNEL_ID = "medication_reminder_channel"` (`IMPORTANCE_HIGH`)
      - `fun ensureNotificationChannel(context: Context)`
      - `fun canScheduleExactAlarms(context: Context): Boolean`: kiểm tra quyền đặt báo thức chính xác trên Android 12+ (`Build.VERSION_CODES.S`).
      - `fun syncMedications(context: Context, medications: List<Medication>)`: hủy báo thức cũ, lưu cache JSON vào `SharedPreferences` (`medication_alarm_prefs`), đặt báo thức theo từng cặp `(medId, time)` với RequestCode `"${medId}_$time".hashCode()`. Khi `canScheduleExactAlarms()` là `true`, dùng `setAlarmClock()` (kèm `showIntent` mở `HomeActivity`) để hệ điều hành ưu tiên đánh thức đúng giờ kể cả khi máy vào Doze hoặc app bị vuốt tắt khỏi Đa nhiệm; fallback an toàn sang `setAndAllowWhileIdle` nếu chưa có quyền hoặc gặp `SecurityException`.
      - `fun scheduleNextOccurrence(context: Context, medId: String, medName: String, dosage: String, mealTiming: String, note: String, time: String, startDate: String, endDate: String)`
      - `fun rescheduleFromCache(context: Context)`
      - `fun cancelAllAlarms(context: Context)` (được gọi tự động trong `SessionManager.clearSession()`, KHÔNG gọi trong `HomeActivity.onDestroy()`)
      - `fun buildRequestCode(medId: String, time: String): Int`
    - `MedicationAlarmReceiver` (`MedicationAlarmReceiver.kt`): `BroadcastReceiver` hiển thị thông báo `NotificationCompat` (tên thuốc, liều lượng, trước/sau ăn, ghi chú) lấy từ Intent extras kết hợp fallback `SharedPreferences` cục bộ (`findCachedEntry`), gọi `NotificationManagerCompat.notify()` trước khi gọi `scheduleNextOccurrence()` cho ngày hôm sau.
    - `BootReceiver` (`BootReceiver.kt`): `BroadcastReceiver` (`android:exported="false"`) lắng nghe `ACTION_BOOT_COMPLETED` và `ACTION_MY_PACKAGE_REPLACED` để gọi `MedicationAlarmScheduler.rescheduleFromCache(context)`.
  - `SessionManager` (`app/src/main/java/com/familycare/util/SessionManager.kt`):
    - Constructor: `SessionManager(context: Context)`
    - Public methods:
      - `fun saveUserSession(user: User)`
      - `fun saveRole(uiOrFirestoreRole: String)`
      - `fun saveFamilyInfo(familyId: String, familyName: String? = null)`
      - `fun getUid(): String?`
      - `fun getFullName(): String?`
      - `fun getEmail(): String?`
      - `fun getFamilyId(): String?`
      - `fun getFamilyName(): String?`
      - `fun getRole(): String`
      - `fun isLoggedIn(): Boolean`
      - `fun clearSession()`
    - Companion functions:
      - `fun toUiRole(role: String): String` (`"ADMIN"` / `"PARENT"` → `"PARENT"`, còn lại → `"MEMBER"`)
      - `fun toFirestoreRole(role: String): String` (`"PARENT"` / `"ADMIN"` → `"ADMIN"`, còn lại → `"MEMBER"`)
  - **Quy ước Role (Firestore vs UI):** Chuỗi chuẩn lưu lên Firestore (`users/{uid}.role`, `families/{familyId}/members/{uid}.role`) là **`"ADMIN"`** (`User.ROLE_ADMIN`) hoặc **`"MEMBER"`** (`User.ROLE_MEMBER`). Chuỗi dùng cho UI/Navigation (`HomeActivity`, `SharedPreferences` key `user_role`) là **`"PARENT"`** (`HomeActivity.ROLE_PARENT`) hoặc **`"MEMBER"`** (`HomeActivity.ROLE_MEMBER`). `SessionManager.toUiRole()` và `SessionManager.toFirestoreRole()` chịu trách nhiệm convert qua lại.

- **Auth Flow (`app/src/main/java/com/familycare/auth/`):**
  - `LoginActivity`: Màn hình khởi chạy (`LAUNCHER`), đã nối `AuthRepository` + `SessionManager`: kiểm tra `getPendingAuthResult()` trong `onCreate()` (ưu tiên hoàn tất phiên Web OAuth nếu Activity vừa khởi tạo lại), nếu không có thì tự kiểm tra `currentUid` + `fetchUser` để vào thẳng `HomeActivity` (nếu có `familyId`) hoặc `RoleSelectionActivity` (nếu `familyId == null`); nối `btnLogin` (`signInWithEmail`), `tvForgotPassword` (`sendPasswordResetEmail`), `btnGoogle` (Credential Manager với `GetSignInWithGoogleOption` → `signInWithGoogle(idToken)`, fallback sang Firebase Web OAuth `startActivityForSignInWithProvider` khi gặp `NoCredentialException` hoặc `GetCredentialProviderConfigurationException`).
  - `RegisterAccountActivity`: Đã nối `registerButton` với `AuthRepository.registerWithEmail()`, lưu session qua `SessionManager.saveUserSession()` và điều hướng sang `RoleSelectionActivity`; nối `btnGoogle` với Credential Manager (`GetSignInWithGoogleOption`) kèm fallback Firebase Web OAuth và kiểm tra `getPendingAuthResult()` trong `onCreate()`.
  - `RoleSelectionActivity`: Đã nối `continueRoleButton` với `SessionManager.toFirestoreRole()`, gọi `AuthRepository.updateUserRole()`, đồng bộ `SessionManager.saveRole()` và điều hướng sang `CreateFamilyActivity` hoặc `JoinFamilyActivity`.
  - `CreateFamilyActivity`: Đã nối `createFamilyButton` với `FamilyRepository.createFamily()`, validate `familyNameInput` và `emergencyPhoneInput`, lưu `SessionManager.saveFamilyInfo()` + `saveRole(User.ROLE_ADMIN)`, truyền `EXTRA_FAMILY_CODE`, `EXTRA_FAMILY_NAME`, `EXTRA_CREATOR_NAME` sang `FamilyCreatedActivity`.
  - `FamilyCreatedActivity`: Hiển thị mã mời, tên gia đình, tên người tạo thật từ Intent/`SessionManager`, hỗ trợ nút sao chép mã mời (`copyCodeButton`) và vào `HomeActivity` (`EXTRA_USER_ROLE = ROLE_PARENT`).
  - `JoinFamilyActivity`: Đã nối `joinFamilyButton` với `FamilyRepository.joinFamily()`, validate `familyCodeInput`, lưu `SessionManager.saveFamilyInfo()` + `saveRole(User.ROLE_MEMBER)`, truyền `EXTRA_FAMILY_NAME` sang `MemberWelcomeActivity`.
  - `MemberWelcomeActivity`: Hiển thị tên gia đình thật (`memberWelcomeFamilyName`) và thông tin liên kết (`memberWelcomeSubtitle`) trước khi vào `HomeActivity` (`EXTRA_USER_ROLE = ROLE_MEMBER`).
- **Home & Navigation (`app/src/main/java/com/familycare/HomeActivity.kt`):**
  - Quản lý `BottomNavigationView` theo role (`bottom_nav_menu` 4 tab cho Bố/Mẹ; `bottom_nav_menu_member` 3 tab cho Ông/Bà) bằng cơ chế `show`/`hide` Fragment.
  - Các màn hình đã nối backend Phase 4 (lịch thuốc & nhật ký cữ thuốc):
    - `ReminderDialogFragment` (`ui/schedule/ReminderDialogFragment.kt`, package `com.familycare.reminder`): Nạp danh sách thành viên thật từ `FamilyRepository.fetchFamilyMembers()`, chọn giờ/liều/bữa ăn và lưu qua `MedicationRepository.addMedication()`.
    - `ScheduleFragment` (`ui/schedule/ScheduleFragment.kt`): Hiển thị thanh tuần 7 ngày, bộ lọc thành viên thật (cho `ADMIN`), thẻ tiến độ, danh sách cữ thuốc theo ngày (`item_schedule_dose_card.xml`), hỗ trợ cập nhật trạng thái và xóa lịch thuốc theo quyền `ADMIN` hoặc `createdBy`.
    - `MedicationDetailBottomSheet` (`ui/home/MedicationDetailBottomSheet.kt`): Nhận dữ liệu cữ thuốc qua `newInstance(familyId, item)`, nối `btnDoneDose` (`TAKEN`) và `btnSkipDose` (`SKIPPED`) qua `MedicationRepository.updateMedicationLogStatus()`.
    - `HomeFragment` (`ui/home/HomeFragment.kt`): Đã nối đủ 3 phần: `Lịch hôm nay` (Phase 4), `Chỉ số sức khỏe` (`FamilyRepository` + `HealthMetricRepository`) và `Dinh dưỡng hôm nay` (`MealRepository` + cảnh báo dị ứng từ `HealthProfile`) (Phase 5).
    - `MemberHomeFragment` (`ui/home/MemberHomeFragment.kt`): Nối thẻ tiến độ và danh sách cữ thuốc hôm nay của thành viên (`item_member_dose_card.xml`), mở `MedicationDetailBottomSheet` hoặc `ReminderDialogFragment` (không có thẻ bữa ăn/chỉ số trên layout).
  - Các màn hình đã nối backend Phase 5 (Dinh dưỡng & Sức khỏe):
    - `NutritionFragment` (`ui/nutrition/NutritionFragment.kt`): Lắng nghe thực đơn theo ngày (`observeMealsByDate`), chuyển tab Sáng/Trưa/Tối, thêm gợi ý mẫu hoặc thêm/sửa/xóa món ăn qua `MealRepository` theo quyền `ADMIN` hoặc `createdBy`.
    - `MemberMealFragment` (`ui/nutrition/MemberMealFragment.kt`): Hiển thị ghi chú bữa ăn, tóm tắt Sáng/Trưa/Tối theo ngày, cho phép thành viên thêm món ăn mới và xóa món do mình tạo.
    - `HealthFragment` (`ui/health/HealthFragment.kt`): Hiển thị danh sách thành viên thật, chỉ số chiều cao/cân nặng/huyết áp/BMI, ghi nhận chỉ số mới qua `HealthMetricRepository` (ADMIN chọn được thành viên) và chỉnh sửa `HealthProfile` qua `FamilyRepository.updateHealthProfile()`.
    - `HealthDashboardFragment` (`ui/health/HealthDashboardFragment.kt`): Hiển thị sinh hiệu gần nhất, biểu đồ xu hướng huyết áp 7 lần đo gần nhất (`HealthBloodPressureTrendView.setPoints()`) và ghi nhận nhanh Huyết áp / Đường huyết.

## 3. Lưu ý & Thay đổi phát sinh (So với docs gốc)

- `app/build.gradle.kts` đã có `firebase-bom:34.0.0`, `firebase-auth`, `firebase-firestore` (và `firebase-storage`, lưu ý không dùng Storage theo rule kiến trúc), plugin `com.google.gms.google-services`, `kotlinx-coroutines-play-services:1.10.1`, `androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7`, `androidx.lifecycle:lifecycle-runtime-ktx:2.8.7`, cùng bộ Credential Manager (`androidx.credentials:credentials:1.5.0`, `androidx.credentials:credentials-play-services-auth:1.5.0`, `com.google.android.libraries.identity.googleid:googleid:1.1.1`).
- **Google Sign-In / ID Token:** `LoginActivity` tra cứu `default_web_client_id` bằng `resources.getIdentifier(...)` trong `try-catch`; nếu chưa cấu hình Web Client ID trong `google-services.json`, app hiển thị `Toast` thông báo rõ cho người dùng.
- `app/google-services.json` đã có sẵn trong project.
- **Kết quả build Phase 6:** `./gradlew assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 8s`, 37 actionable tasks: 9 executed, 28 up-to-date).
- **Quyền Android đã thêm cho Phase 6 (`AndroidManifest.xml`):**
  - `android.permission.POST_NOTIFICATIONS` (xin quyền runtime trong `HomeActivity` trên Android 13+ / `TIRAMISU`).
  - `android.permission.SCHEDULE_EXACT_ALARM` (kiểm tra `alarmManager.canScheduleExactAlarms()` trên Android 12+ / `S`, tự fallback sang `setAndAllowWhileIdle` nếu chưa được cấp quyền).
  - `android.permission.RECEIVE_BOOT_COMPLETED` (phục vụ `BootReceiver` khôi phục lịch sau khi khởi động lại máy).
  - `android.permission.WAKE_LOCK` (hỗ trợ đánh thức thiết bị khi nhận broadcast báo thức).
- **Hướng dẫn test nhanh thông báo trên máy thật / emulator:**
  1. Đăng nhập vào app và cấp quyền Thông báo khi hộp thoại hệ thống hiển thị tại `HomeActivity`.
  2. Trên máy thật/emulator chạy Android 12+, vào *Cài đặt > Ứng dụng > Family Care > Báo thức & lời nhắc (Alarms & reminders)* để bật quyền đặt báo thức chính xác nếu muốn test đúng từng giây (nếu tắt, app vẫn fallback an toàn sang `setAndAllowWhileIdle` mà không crash).
  3. Tạo một lịch thuốc mới cho chính tài khoản đang đăng nhập (`memberId == currentUid`) với khung giờ cách thời điểm hiện tại 1–2 phút, giữ app mở hoặc đưa về nền.
  4. Kiểm tra thông báo hiển thị đúng tên thuốc, liều lượng, ghi chú và bấm vào thông báo mở lại `HomeActivity`.
  5. Test khởi động lại emulator/máy thật hoặc chạy `adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -p com.familycare` để xác nhận `BootReceiver` khôi phục lịch từ `SharedPreferences`.
- **Composite Index Firestore (Lưu ý):** `MedicationRepository`, `MealRepository.observeMealsByDate()` (chỉ query `whereEqualTo("date", date)`) và `HealthMetricRepository.observeHealthMetrics()` (chỉ query `orderBy("recordedAt", DESCENDING).limit(limitCount)`) đều lọc `memberId`/`mealType`/`type` ở client để không yêu cầu tạo Composite Index trên Firestore khi chạy ngay trên gói Spark.
- Các màn hình hiện dùng `findViewById` (chưa bật `viewBinding = true` trong `build.gradle.kts`).

## 4. Trạng thái hiện tại (Sau Phase 7 — Release/Demo Ready)

- Toàn bộ 7 Phase đã hoàn tất và biên dịch sạch sẽ với `./gradlew assembleDebug` (`BUILD SUCCESSFUL in 15s`, 37 actionable tasks: 12 executed, 25 up-to-date). Ứng dụng sẵn sàng cho kiểm thử cuối cùng / bản demo.
- **Các thay đổi đã rà soát & bổ sung trong Phase 7:**
  - **Rà soát Notification & Alarm (Phase 6 & Sửa TC-20):**
    - `MedicationAlarmReceiver.kt`: đã dùng ID riêng `MedicationAlarmScheduler.buildRequestCode(medId, time)` cho `NotificationManagerCompat.notify(...)` để nhiều thuốc cùng giờ không bị đè thông báo; đọc dữ liệu từ Intent extras kết hợp fallback `SharedPreferences` cục bộ (`findCachedEntry`) và gọi `NotificationManagerCompat.notify()` trước `scheduleNextOccurrence()`.
    - `MedicationAlarmScheduler.kt`: `syncMedications()` hủy toàn bộ `PendingIntent` từ cache cũ trước khi lưu cache mới; `scheduleNextOccurrence()` dừng đặt lịch nếu ngày tiếp theo vượt quá `endDate`; nâng cấp lên `setAlarmClock()` khi `canScheduleExactAlarms() == true` để đánh thức đúng giờ kể cả khi app bị vuốt khỏi Đa nhiệm hoặc máy vào Doze.
    - `HomeActivity.kt`: không gọi `cancelAllAlarms()` trong `onDestroy()`; bổ sung `requestExactAlarmPermissionIfNeeded()` hiển thị hộp thoại giải thích 1 lần và mở `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM` trên Android 12+ khi chưa có quyền, sau đó tự `rescheduleFromCache()` khi người dùng quay lại.
  - **Đăng xuất & Xem/Sao chép mã mời gia đình:**
    - `HomeActivity.kt`: thêm `showLogoutConfirmDialog()` hiển thị thông tin tài khoản và hộp thoại xác nhận đăng xuất, gọi `AuthRepository().signOut()`, `SessionManager.clearSession()` (tự hủy báo thức) và quay về `LoginActivity` với cờ `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_CLEAR_TASK`.
    - `FamilyRepository.kt`: thêm `fetchFamily(familyId)` đọc nhẹ 1 document `families/{familyId}`.
    - `layout_home_header.xml` & `HomeFragment.kt`: gắn `ivHomeProfile` mở hộp thoại đăng xuất; tải `inviteCode` từ `families/{familyId}` cho vai trò `ADMIN` hiển thị trên `layoutFamilyCodeBadge` (`tvFamilyCodeBadge`) và hỗ trợ chạm để sao chép vào Clipboard.
    - `MemberHomeFragment.kt`: gắn `btnUserAccount` mở hộp thoại đăng xuất từ `HomeActivity`.
  - **An toàn quyền UI theo Security Rules:**
    - `ScheduleFragment.kt`, `NutritionFragment.kt`, `MemberMealFragment.kt`, `HealthDashboardFragment.kt` đã chặn sửa/xóa đối với dữ liệu do người khác tạo cho tài khoản `MEMBER`.
    - `HealthFragment.kt`: bổ sung ẩn nút chỉnh sửa hồ sơ y tế (`tvAlertsEdit`) nếu không phải `ADMIN` và không phải hồ sơ của chính mình.
  - **Fallback Google Web OAuth (hỗ trợ Xiaomi ROM nội địa / HyperOS & máy thiếu Credential Provider):**
    - `AuthRepository.kt`: tách logic đọc/tạo `users/{uid}` trên Firestore thành `completeGoogleFirebaseUser(firebaseUser)` dùng chung cho cả `signInWithGoogle(idToken)` và luồng Web OAuth; bổ sung `buildGoogleOAuthProvider()` (`OAuthProvider.newBuilder("google.com")` với scopes `["email", "profile"]` và `prompt=select_account`) và `getPendingAuthResult()`.
    - `LoginActivity.kt` & `RegisterAccountActivity.kt`: dùng `GetSignInWithGoogleOption` làm luồng Credential Manager chính; giữ nguyên xử lý hủy (`GetCredentialCancellationException`) không fallback; tự động fallback sang `FirebaseAuth.getInstance().startActivityForSignInWithProvider(...)` với mọi `GetCredentialException` khác (bao gồm `NoCredentialException`, `GetCredentialProviderConfigurationException`, `GetCredentialUnsupportedException`, `GetCredentialUnknownException`, `GetCredentialCustomException`,...) cũng như `SecurityException` và `TimeoutCancellationException` (log `AuthDebug`). Kiểm tra `getPendingAuthResult()` trong cả `onCreate()` và `onNewIntent()`, đồng thời ghi `Log.e("AuthDebug", ...)` kèm tên Exception / `FirebaseAuthException.errorCode` và hiển thị Toast tiếng Việt chứa `[TênException/errorCode]` khi Web OAuth thất bại.
    - Kiểm tra biên dịch: `app/google-services.json` đã có mặt; `./gradlew assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 20s`, 37 actionable tasks: 15 executed, 22 up-to-date).
  - **Sửa lỗi ghi nhận chỉ số sức khỏe, tự tính BMI & xu hướng huyết áp (TC-27 & TC-28):**
    - `HealthMetricRepository.kt`:
      - Chuẩn hóa `type` in hoa (`trim().uppercase(Locale.US)`) trước khi validate và lưu trong `addHealthMetric()` / `updateHealthMetric()`, giữ đúng schema `families/{familyId}/healthMetrics/{metricId}` và lọc `memberId` / `type` ở client (không cần Composite Index trên gói Spark).
      - Xử lý bản ghi mới thêm có `recordedAt` (`@ServerTimestamp`) tạm thời là `null` trong local cache của `SnapshotListener`: dùng `DocumentSnapshot.ServerTimestampBehavior.ESTIMATE` + fallback `Date()`, đồng thời ưu tiên sắp xếp bản ghi `hasPendingWrites()` / `recordedAt == null` lên đầu để UI và biểu đồ cập nhật ngay sau khi Lưu.
      - Tăng `DEFAULT_LIMIT` từ `50L` lên `200L` và tách listener song song cho `type == "WEIGHT"` (`whereEqualTo("type", "WEIGHT")`) gộp cùng listener chính theo `id`, đảm bảo nhập nhiều Huyết áp/Đường huyết không làm bản ghi cân nặng bị trôi khỏi `limitCount` dẫn tới mất BMI.
    - `HealthFragment.kt` & `HealthDashboardFragment.kt`:
      - Đảm bảo `ADMIN` khi chọn thành viên khác trong `HealthFragment` sẽ lưu đúng `memberId` của thành viên được chọn (không ghi đè bằng `currentUid`) và cập nhật `selectedMemberId` sau khi lưu thành công.
      - Bổ sung ô nhập **Chiều cao (cm)** ngay trong dialog "Ghi nhận chỉ số sức khỏe" (`showAddMetricDialog()`) của `HealthFragment.kt` khi người dùng chọn nhập **Cân nặng (kg)**: tự điền sẵn `healthProfile.heightCm` hiện tại của thành viên đang chọn (cập nhật lại khi Admin đổi thành viên trên Spinner), và khi bấm **Lưu** nếu có chiều cao hợp lệ (`> 0`) cùng quyền sửa hồ sơ (`ADMIN` hoặc chính chủ) sẽ đồng bộ `HealthProfile.heightCm` lên Firestore qua `FamilyRepository.updateHealthProfile()` (giữ nguyên `bloodType`, `allergies`, `chronicDiseases`, `emergencyPhone`).
      - Chuẩn hóa parse số thập phân nhập từ `EditText` (`.trim().replace(',', '.').toDoubleOrNull()`) cho cả giá trị chỉ số và chiều cao.
      - Chuẩn hóa `heightCm` nếu người dùng nhập nhầm theo mét (`0 < height < 3.0` tự quy đổi `height * 100.0`), tính `BMI = weightKg / ((heightCm / 100.0) * (heightCm / 100.0))` làm tròn 1 chữ số thập phân (`Locale.US`), và hiển thị thông báo rõ ràng (`"Chưa có chiều cao"`, `"Chưa có cân nặng"`, `"Chưa có chiều cao & cân nặng"`) khi thiếu dữ liệu đầu vào.
      - Bổ sung `Log.d("HealthDebug", ...)` khi gọi `addHealthMetric()`, cập nhật `heightCm` và khi tính BMI (`heightCm`, `weightKg`, `bmiResult`).
      - `HealthDashboardFragment.kt` đẩy tối đa 7 điểm `BLOOD_PRESSURE` gần nhất theo thứ tự cũ → mới vào `HealthBloodPressureTrendView.setPoints()` mỗi khi danh sách `healthMetrics` thay đổi (và reset rỗng khi chưa có dữ liệu).
    - `HomeFragment.kt`:
      - Đồng bộ real-time đồng thời `FamilyRepository.observeFamilyMembers(familyId)` (`HealthProfile.heightCm`) và `HealthMetricRepository.observeHealthMetrics(familyId)` (mặc định `200L` + listener `WEIGHT`), chuẩn hóa `heightCm` và làm tròn BMI 1 chữ số thập phân (`Locale.US`) kèm `Log.d("HealthDebug", ...)` để quay lại trang chủ là cập nhật ngay.
    - Kiểm tra biên dịch sau sửa: `./gradlew.bat assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 15s`, 37 actionable tasks: 4 executed, 33 up-to-date).
  - **Thiết kế lại giao diện hộp thoại "Ghi nhận chỉ số sức khỏe" (`BottomSheetDialog`):**
    - Tạo mới `app/src/main/res/layout/dialog_add_health_metric.xml` sử dụng `bg_bottom_sheet_container.xml` (bo góc trên lớn, nền trắng đồng bộ Hồ Sơ Sức Khỏe), thanh kéo (drag handle), header có icon + tiêu đề + phụ đề + nút đóng, `NestedScrollView` hỗ trợ cuộn và `SOFT_INPUT_ADJUST_RESIZE` tránh che nút khi mở bàn phím.
    - Tạo mới `app/src/main/res/drawable/bg_health_input_box.xml` (nền `#F4F7F5`, viền `#DCE5DF`, bo góc `14dp`) và `app/src/main/res/drawable/bg_btn_cancel_pill.xml` (nút Hủy bo tròn pill nền `#F4F7F5`, viền `#DCE5DF`) kết hợp `bg_btn_primary_teal.xml` (`@color/primary` `#00614F`, bo tròn pill) cho nút Lưu.
    - Nối `dialog_add_health_metric.xml` qua `BottomSheetDialog` + `findViewById` vào `HealthFragment.kt` (`showAddMetricDialog()`) và đồng bộ sang `HealthDashboardFragment.kt` (`showQuickLogDialog()`), giữ nguyên toàn bộ logic TC-27 & TC-28 (chọn `memberId` theo Spinner/thành viên đang xem, ẩn/hiện mượt mà ô Tâm trương và ô Chiều cao (cm) điền sẵn từ `HealthProfile`, chuẩn hóa dấu phẩy sang dấu chấm, lưu 4 loại chỉ số đúng schema).
    - Kiểm tra biên dịch: `.\gradlew.bat assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 17s`, 37 actionable tasks: 12 executed, 25 up-to-date).
  - **Sửa lỗi `WindowInsets` và bổ sung hoạt ảnh mở/đóng cho `ReminderDialogFragment.kt`:**
    - Tạo mới `app/src/main/res/anim/dialog_slide_in_bottom.xml` (`260ms`, `decelerate_interpolator`) và `app/src/main/res/anim/dialog_slide_out_bottom.xml` (`220ms`, `accelerate_interpolator`) trượt dọc kết hợp fade nhẹ.
    - Khai báo `FamilyCareDialogSlideAnimation` trong `app/src/main/res/values/themes.xml` và gán vào `Theme.FamilyCare.ReminderDialog` (`android:windowAnimationStyle`) cũng như `window.setWindowAnimations(R.style.FamilyCareDialogSlideAnimation)` trong `ReminderDialogFragment.onStart()`.
    - Gắn `ViewCompat.setOnApplyWindowInsetsListener` cho root view (`dialog_create_reminder_screen.xml`) đọc `WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()` để cộng thêm `insets.top` (tránh tràn lên thanh trạng thái) và `insets.bottom` (cách thoáng thanh điều hướng và tự đẩy nút "Lưu & Kích Hoạt Nhắc Nhờ" lên khi mở bàn phím), đồng thời cấu hình `WindowInsetsControllerCompat` với `isAppearanceLightStatusBars = true` và `isAppearanceLightNavigationBars = true` trên nền `@color/surface`.
    - Kiểm tra biên dịch: `.\gradlew.bat assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 17s`, 37 actionable tasks: 12 executed, 25 up-to-date).
  - **Sửa 2 lỗi giao diện trên màn hình Lịch Nhắc Nhở & Nhật Ký (`ScheduleFragment.kt`):**
    - **Thanh lịch 7 ngày (T2 - CN):** Chỉnh `layout_schedule_week_strip.xml` (`scheduleWeekStripContainer` dùng `gravity="center"`, `weightSum="7"`) và `ScheduleFragment.kt` (`renderDateHeaderAndStrip()`): mỗi ô ngày dùng `LinearLayout.LayoutParams(0, R.dimen.schedule_week_item_height, 1f)` kèm `marginStart`/`marginEnd` `R.dimen.space_2dp` để chia đều toàn bộ chiều ngang thẻ trắng, đặt `gravity = Gravity.CENTER` cho container ô và `WRAP_CONTENT` + `Gravity.CENTER` + `TEXT_ALIGNMENT_CENTER` cho cả nhãn thứ (`T2..CN`) lẫn số ngày để chữ và nền pill `bg_teal_pill` nằm chính giữa cột.
    - **Vòng tròn tiến độ 0%:** Tạo `ScheduleProgressRingView.kt` (`com.familycare.ui.schedule.ScheduleProgressRingView`) vẽ vòng track `#E5F1EB` và cung tiến độ `#00614F` bắt đầu từ hướng 12 giờ (`-90f`), mặc định `progress = 0f` và xử lý an toàn khi `total <= 0` hoặc `taken <= 0` (`sweepAngle = 0f`, không vẽ cung xanh đậm khi 0%); thay `ImageView` tĩnh (`bg_circular_progress_arc`) trong `layout_schedule_progress_card.xml` bằng `ScheduleProgressRingView` (`@+id/scheduleProgressRing`) và luôn gọi `progressRingView.setProgress(takenCount, total)` trong `ScheduleFragment.renderDoseItems()`, kể cả khi danh sách cữ thuốc trống.
    - Kiểm tra biên dịch: `.\gradlew.bat assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 16s`, 37 actionable tasks: 12 executed, 25 up-to-date).
  - **Cập nhật tiêu đề thẻ tiến độ theo ngày đang chọn (`ScheduleFragment.kt`):**
    - `layout_schedule_progress_card.xml` (được `<include>` trong `fragment_schedule.xml`): gắn `android:id="@+id/tvScheduleProgressTitle"` cho `TextView` tiêu đề thẻ tiến độ, giữ nguyên style, kích thước, màu sắc và icon bên cạnh.
    - `ScheduleFragment.kt`: ánh xạ `tvProgressTitle` qua `findViewById(R.id.tvScheduleProgressTitle)` và cập nhật trong `renderDateHeaderAndStrip()` — hiển thị `"TIẾN ĐỘ HÔM NAY"` khi `selectedDate == todayStr`, và `"TIẾN ĐỘ NGÀY dd/MM"` (`SimpleDateFormat("dd/MM", Locale.US)`) khi chọn ngày khác trên thanh 7 ngày.
    - Kiểm tra biên dịch: `.\gradlew.bat assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 15s`, 37 actionable tasks: 12 executed, 25 up-to-date).
  - **Tinh gọn thẻ tiến độ & thêm animation vòng tròn phần trăm (`ScheduleFragment.kt`):**
    - `layout_schedule_progress_card.xml` (được `<include>` trong `fragment_schedule.xml`): xóa bỏ `TextView` pill `tvScheduleProgressBadge` (`"0% Hoàn thành"`) bị lặp bên cạnh tỷ số `X/Y`, bỏ container ngang bọc ngoài không còn cần thiết và thêm `android:layout_centerVertical="true"` cho cột trái (`tvScheduleProgressTitle` + `tvScheduleProgressCount`) để cân đối với `progressCircleContainer` bên phải.
    - `ScheduleProgressRingView.kt`: bổ sung `getCurrentProgress()` và `setProgressValue(value: Float)` (kẹp giá trị `0f..100f`, vẫn giữ `setProgress(taken, total)` gọi sang `setProgressValue`) để hỗ trợ đọc giá trị hiện tại và cập nhật góc quét mượt mà; khi `targetProgress == 0f` vòng tròn trở về đúng 0% không vẽ cung xanh đậm.
    - `ScheduleFragment.kt`: xóa `tvProgressBadge` (`findViewById` và gán text); giữ nguyên logic cập nhật tiêu đề `"TIẾN ĐỘ HÔM NAY"` / `"TIẾN ĐỘ NGÀY dd/MM"`; thêm `animateProgressRing(takenCount, total)` dùng `ValueAnimator.ofFloat(startProgress, targetProgress)` (`400L`, `DecelerateInterpolator`) đồng bộ cập nhật `progressRingView.setProgressValue(...)` và `tvProgressPercent.text`, luôn gọi `cancel()` trên `progressAnimator` cũ trước khi chạy animation mới và hủy trong `onDestroyView()`.
    - Kiểm tra biên dịch: `.\gradlew.bat assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 16s`, 37 actionable tasks: 12 executed, 25 up-to-date).
