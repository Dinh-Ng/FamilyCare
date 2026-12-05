# Family Care - Agent Handoff State

## 1. Tiến độ tổng thể

- [x] Phase 0: Hoàn thiện toàn bộ giao diện UI/UX (Auth flow, Bottom Navigation theo role, các màn hình chính của Bố/Mẹ & Ông/Bà với fake data tĩnh)
- [x] Phase 1: Setup dependencies (`kotlinx-coroutines-play-services`, `lifecycle-viewmodel-ktx`), Data Classes (`data/model/`) & `AuthRepository`
- [x] Phase 2: Nối backend màn Đăng nhập (`LoginActivity`) & Đăng ký (`RegisterAccountActivity`) với Firebase Auth + `users/{uid}`
- [ ] Phase 3: Luồng Tạo gia đình (`CreateFamilyActivity`) & Nhập mã mời (`JoinFamilyActivity`) dùng `WriteBatch` (`FamilyRepository`) <-- ĐANG CHUẨN BỊ LÀM
- [ ] Phase 4: Lịch thuốc & Nhật ký cữ thuốc (`MedicationRepository`)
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
  - `CreateFamilyActivity` → `FamilyCreatedActivity` → `HomeActivity` (`EXTRA_USER_ROLE = ROLE_PARENT`) *(chưa nối Firestore `WriteBatch`)*.
  - `JoinFamilyActivity` → `MemberWelcomeActivity` → `HomeActivity` (`EXTRA_USER_ROLE = ROLE_MEMBER`) *(chưa nối Firestore `WriteBatch`)*.
- **Home & Navigation (`app/src/main/java/com/familycare/HomeActivity.kt`):**
  - Quản lý `BottomNavigationView` theo role (`bottom_nav_menu` 4 tab cho Bố/Mẹ; `bottom_nav_menu_member` 3 tab cho Ông/Bà) bằng cơ chế `show`/`hide` Fragment.
  - Các Fragment hiện có: `HomeFragment`, `MemberHomeFragment`, `HealthFragment`, `HealthDashboardFragment`, `NutritionFragment`, `MemberMealFragment`, `ScheduleFragment`, `ReminderDialogFragment`, `MedicationDetailBottomSheet`.

## 3. Lưu ý & Thay đổi phát sinh (So với docs gốc)

- `app/build.gradle.kts` đã có `firebase-bom:34.0.0`, `firebase-auth`, `firebase-firestore` (và `firebase-storage`, lưu ý không dùng Storage theo rule kiến trúc), plugin `com.google.gms.google-services`, `kotlinx-coroutines-play-services:1.10.1`, `androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7`, `androidx.lifecycle:lifecycle-runtime-ktx:2.8.7`, cùng bộ Credential Manager (`androidx.credentials:credentials:1.5.0`, `androidx.credentials:credentials-play-services-auth:1.5.0`, `com.google.android.libraries.identity.googleid:googleid:1.1.1`).
- **Google Sign-In / ID Token:** `LoginActivity` tra cứu `default_web_client_id` bằng `resources.getIdentifier(...)` trong `try-catch`; nếu chưa cấu hình Web Client ID trong `google-services.json`, app hiển thị `Toast` thông báo rõ cho người dùng.
- `app/google-services.json` đã có sẵn trong project.
- **Kết quả build Phase 2:** `./gradlew assembleDebug` chạy thành công (`BUILD SUCCESSFUL in 21s`, 37 tasks).
- Các màn hình hiện dùng `findViewById` (chưa bật `viewBinding = true` trong `build.gradle.kts`).

## 4. Nhiệm vụ tiếp theo cho Agent kế tiếp (Bắt đầu Phase 3)

1. Tạo `data/repository/FamilyRepository.kt` dùng Coroutines (`.await()`) và Firestore `WriteBatch`:
   - Tạo gia đình (Admin): sinh mã mời 6 ký tự duy nhất, ghi đồng thời 4 document (`families/{id}`, `inviteCodes/{code}`, `families/{id}/members/{uid}`, cập nhật `users/{uid}.familyId` và `role = "ADMIN"`).
   - Gia nhập gia đình (Member): tra cứu `inviteCodes/{code}` (`get` đích danh), ghi đồng thời `families/{id}/members/{uid}` và cập nhật `users/{uid}.familyId` (`role = "MEMBER"`).
2. Nối `CreateFamilyActivity` (`familyNameInput`, `emergencyPhoneInput`, `createFamilyButton`) → `FamilyCreatedActivity` (hiển thị `code`, `familyName`, `fullName` thật thay cho `"FAM882"` / `"Tổ ấm Bắc Hùng"` / `"Bố Nam"`).
3. Nối `JoinFamilyActivity` (`familyCodeInput`, `joinFamilyButton`) → `MemberWelcomeActivity` (hiển thị tên gia đình thật từ `InviteCode` / `Family` thay cho fake data trong XML).
