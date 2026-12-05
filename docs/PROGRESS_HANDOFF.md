# Family Care - Agent Handoff State

## 1. Tiến độ tổng thể

- [x] Phase 0: Hoàn thiện toàn bộ giao diện UI/UX (Auth flow, Bottom Navigation theo role, các màn hình chính của Bố/Mẹ & Ông/Bà với fake data tĩnh)
- [x] Phase 1: Setup dependencies (`kotlinx-coroutines-play-services`, `lifecycle-viewmodel-ktx`), Data Classes (`data/model/`) & `AuthRepository`
- [x] Phase 2: Nối backend màn Đăng nhập (`LoginActivity`) & Đăng ký (`RegisterAccountActivity`) với Firebase Auth + `users/{uid}`
- [x] Phase 3: Luồng Tạo gia đình (`CreateFamilyActivity`) & Nhập mã mời (`JoinFamilyActivity`) dùng `WriteBatch` (`FamilyRepository`)
- [ ] Phase 4: Lịch thuốc & Nhật ký cữ thuốc (`MedicationRepository`) <-- ĐANG CHUẨN BỊ LÀM
- [ ] Phase 5: Thực đơn dinh dưỡng (`MealRepository`) & Chỉ số sức khỏe (`HealthMetricRepository`)
- [ ] Phase 6: Local `AlarmManager` / `WorkManager` đồng bộ lịch uống thuốc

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
  - Các Fragment hiện có: `HomeFragment`, `MemberHomeFragment`, `HealthFragment`, `HealthDashboardFragment`, `NutritionFragment`, `MemberMealFragment`, `ScheduleFragment`, `ReminderDialogFragment`, `MedicationDetailBottomSheet`.

## 3. Lưu ý & Thay đổi phát sinh (So với docs gốc)

- `app/build.gradle.kts` đã có `firebase-bom:34.0.0`, `firebase-auth`, `firebase-firestore` (và `firebase-storage`, lưu ý không dùng Storage theo rule kiến trúc), plugin `com.google.gms.google-services`, `kotlinx-coroutines-play-services:1.10.1`, `androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7`, `androidx.lifecycle:lifecycle-runtime-ktx:2.8.7`, cùng bộ Credential Manager (`androidx.credentials:credentials:1.5.0`, `androidx.credentials:credentials-play-services-auth:1.5.0`, `com.google.android.libraries.identity.googleid:googleid:1.1.1`).
- **Google Sign-In / ID Token:** `LoginActivity` tra cứu `default_web_client_id` bằng `resources.getIdentifier(...)` trong `try-catch`; nếu chưa cấu hình Web Client ID trong `google-services.json`, app hiển thị `Toast` thông báo rõ cho người dùng.
- `app/google-services.json` đã có sẵn trong project.
- **Kết quả build Phase 3:** `./gradlew assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 10s`, 37 actionable tasks: 12 executed, 25 up-to-date).
- Các màn hình hiện dùng `findViewById` (chưa bật `viewBinding = true` trong `build.gradle.kts`).

## 4. Nhiệm vụ tiếp theo cho Agent kế tiếp (Bắt đầu Phase 4)

1. Tạo `data/repository/MedicationRepository.kt` dùng Coroutines (`.await()`) và Firestore `addSnapshotListener` / `callbackFlow` theo đúng `family_care_backend_architecture.md`:
   - CRUD lịch thuốc tại `families/{familyId}/medications/{medId}` (lọc `isActive == true` hoặc theo `memberId`).
   - Ghi nhận và cập nhật nhật ký cữ thuốc tại `families/{familyId}/medicationLogs/{logId}` với quy ước `logId = {medId}_{yyyy-MM-dd}_{HHmm}`, lọc truy vấn theo ngày (`whereEqualTo("date", today)`) để tối ưu chi phí đọc gói Spark.
2. Nối dữ liệu thật cho các màn hình lịch thuốc / nhắc uống thuốc (`ScheduleFragment`, `HomeFragment`, `MemberHomeFragment`, `ReminderDialogFragment`, `MedicationDetailBottomSheet`) thay cho fake data tĩnh, kèm xử lý loading và thông báo lỗi rõ ràng.
