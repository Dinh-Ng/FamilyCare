# Family Care - Agent Handoff State

## 1. Tiến độ tổng thể

- [x] Phase 0: Hoàn thiện toàn bộ giao diện UI/UX (Auth flow, Bottom Navigation theo role, các màn hình chính của Bố/Mẹ & Ông/Bà với fake data tĩnh)
- [x] Phase 1: Setup dependencies (`kotlinx-coroutines-play-services`, `lifecycle-viewmodel-ktx`), Data Classes (`data/model/`) & `AuthRepository`
- [x] Phase 2: Nối backend màn Đăng nhập (`LoginActivity`) & Đăng ký (`RegisterAccountActivity`) với Firebase Auth + `users/{uid}`
- [x] Phase 3: Luồng Tạo gia đình (`CreateFamilyActivity`) & Nhập mã mời (`JoinFamilyActivity`) dùng `WriteBatch` (`FamilyRepository`)
- [x] Phase 4: Lịch thuốc & Nhật ký cữ thuốc (`MedicationRepository`)
- [x] Phase 5: Thực đơn dinh dưỡng (`MealRepository`) & Chỉ số sức khỏe (`HealthMetricRepository`)
- [ ] Phase 6: Local `AlarmManager` / `WorkManager` đồng bộ lịch uống thuốc <-- ĐANG CHUẨN BỊ LÀM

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
      - `suspend fun sendPasswordResetEmail(email: String): Result<Unit>`
      - `suspend fun fetchUser(uid: String): Result<User?>`
      - `suspend fun updateUserRole(uid: String, role: String): Result<Unit>`
      - `fun signOut()`
  - `FamilyRepository` (`app/src/main/java/com/familycare/data/repository/FamilyRepository.kt`):
    - Constructor: `FamilyRepository(private val auth: FirebaseAuth = FirebaseAuth.getInstance(), private val db: FirebaseFirestore = FirebaseFirestore.getInstance())`
    - Public methods:
      - `suspend fun createFamily(familyName: String, emergencyPhone: String, creatorName: String = ""): Result<Family>`
      - `suspend fun joinFamily(inviteCode: String, memberName: String = ""): Result<InviteCode>`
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
    - Public methods:
      - `suspend fun addMedication(familyId: String, medication: Medication): Result<Medication>`
      - `suspend fun updateMedication(familyId: String, medication: Medication): Result<Unit>`
      - `suspend fun setMedicationActive(familyId: String, medId: String, isActive: Boolean): Result<Unit>`
      - `suspend fun deleteMedication(familyId: String, medId: String): Result<Unit>`
      - `fun observeActiveMedications(familyId: String, memberId: String? = null): Flow<List<Medication>>`
      - `suspend fun updateMedicationLogStatus(familyId: String, medId: String, medName: String, dosage: String, memberId: String, date: String, scheduledTime: String, status: String): Result<MedicationLog>`
      - `fun observeMedicationLogsByDate(familyId: String, date: String, memberId: String? = null): Flow<List<MedicationLog>>`
    - Companion functions:
      - `fun buildLogId(medId: String, date: String, scheduledTime: String): String` (`"{medId}_{yyyy-MM-dd}_{HHmm}"`)
  - `MedicationUiHelper` & `MedicationDoseItem` (`app/src/main/java/com/familycare/util/MedicationUiHelper.kt`): Helper dựng danh sách cữ thuốc theo ngày (`buildDoseItems`), định dạng ngày/tuần và map avatar thành viên (`resolveMemberAvatar`).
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
  - `LoginActivity`: Màn hình khởi chạy (`LAUNCHER`), đã nối `AuthRepository` + `SessionManager`: tự kiểm tra `currentUid` + `fetchUser` để vào thẳng `HomeActivity` (nếu có `familyId`) hoặc `RoleSelectionActivity` (nếu `familyId == null`), nối `btnLogin` (`signInWithEmail`), `tvForgotPassword` (`sendPasswordResetEmail`), `btnGoogle` (Credential Manager → `signInWithGoogle(idToken)`).
  - `RegisterAccountActivity`: Đã nối `registerButton` với `AuthRepository.registerWithEmail()`, lưu session qua `SessionManager.saveUserSession()` và điều hướng sang `RoleSelectionActivity`.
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
- **Kết quả build Phase 5:** `./gradlew assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 10s`, 37 actionable tasks: 12 executed, 25 up-to-date).
- **Composite Index Firestore (Lưu ý):** `MedicationRepository`, `MealRepository.observeMealsByDate()` (chỉ query `whereEqualTo("date", date)`) và `HealthMetricRepository.observeHealthMetrics()` (chỉ query `orderBy("recordedAt", DESCENDING).limit(limitCount)`) đều lọc `memberId`/`mealType`/`type` ở client để không yêu cầu tạo Composite Index trên Firestore khi chạy ngay trên gói Spark.
- Các màn hình hiện dùng `findViewById` (chưa bật `viewBinding = true` trong `build.gradle.kts`).

## 4. Nhiệm vụ tiếp theo cho Agent kế tiếp (Bắt đầu Phase 6)

1. Xây dựng hệ thống nhắc uống thuốc cục bộ bằng `AlarmManager` (hoặc `WorkManager` kết hợp `NotificationCompat`) trên Android, KHÔNG dùng Cloud Functions:
   - Xin quyền `POST_NOTIFICATIONS` (Android 13+) và xử lý `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` trong `AndroidManifest.xml`.
   - Tạo `BroadcastReceiver` hiển thị thông báo nhắc đúng cữ thuốc (tên thuốc, liều lượng, trước/sau ăn) và hỗ trợ action đánh dấu đã uống hoặc mở app.
2. Đồng bộ lịch nhắc từ Firestore:
   - Lắng nghe `MedicationRepository.observeActiveMedications(familyId, memberId = currentUid)` để tự động lên lịch/hủy báo thức cục bộ khi lịch thuốc thay đổi hoặc khi khởi động lại thiết bị (`BOOT_COMPLETED`).
