# Family Care - Agent Handoff State

## 1. Tiến độ tổng thể

- [x] Phase 0: Hoàn thiện toàn bộ giao diện UI/UX (Auth flow, Bottom Navigation theo role, các màn hình chính của Bố/Mẹ & Ông/Bà với fake data tĩnh)
- [x] Phase 1: Setup dependencies (`kotlinx-coroutines-play-services`, `lifecycle-viewmodel-ktx`), Data Classes (`data/model/`) & `AuthRepository`
- [ ] Phase 2: Nối backend màn Đăng nhập (`LoginActivity`) & Đăng ký (`RegisterAccountActivity`) với Firebase Auth + `users/{uid}` <-- ĐANG CHUẨN BỊ LÀM
- [ ] Phase 3: Luồng Tạo gia đình (`CreateFamilyActivity`) & Nhập mã mời (`JoinFamilyActivity`) dùng `WriteBatch` (`FamilyRepository`)
- [ ] Phase 4: Lịch thuốc & Nhật ký cữ thuốc (`MedicationRepository`)
- [ ] Phase 5: Thực đơn dinh dưỡng (`MealRepository`) & Chỉ số sức khỏe (`HealthMetricRepository`)
- [ ] Phase 6: Local `AlarmManager` / `WorkManager` đồng bộ lịch uống thuốc

## 2. Interface Map (Các thành phần hiện có trong codebase)

> Đã hoàn thành tầng `data/model/`, `data/repository/AuthRepository.kt` và `util/SessionManager.kt` cho Phase 1; các màn hình UI vẫn đang chạy bằng điều hướng tĩnh và chưa gắn ViewModel/Repository.

- **Data Models (`app/src/main/java/com/familycare/data/model/`):**
  - `User`, `InviteCode`, `Family`, `FamilyMember` (+ `HealthProfile`), `Medication`, `MedicationLog`, `Meal`, `HealthMetric` (đều có giá trị mặc định cho mọi field và `@ServerTimestamp`).
- **Repositories & Utils:**
  - `data/repository/AuthRepository.kt`: `signInWithEmail`, `registerWithEmail`, `signInWithGoogle`, `sendPasswordResetEmail`, `fetchUser`, `updateUserRole`, `signOut` (dùng Coroutines `.await()` và `WriteBatch`).
  - `util/SessionManager.kt`: Quản lý cache `uid`, `familyId`, `role`, `fullName`, `email`, `familyName` trên `SharedPreferences` (`family_care_prefs`), có hàm map giữa `PARENT`/`MEMBER` và `ADMIN`/`MEMBER`.

- **Auth Flow (`app/src/main/java/com/familycare/auth/`):**
  - `LoginActivity`: Màn hình khởi chạy (`LAUNCHER`), hiện bấm `btnLogin` đi thẳng vào `RoleSelectionActivity` (chưa gọi Firebase Auth).
  - `RegisterAccountActivity`: Giao diện đăng ký tài khoản (chưa nối Firebase Auth).
  - `RoleSelectionActivity`: Lưu role (`HomeActivity.ROLE_PARENT` / `HomeActivity.ROLE_MEMBER`) vào `SharedPreferences` (`family_care_prefs`) và điều hướng sang `CreateFamilyActivity` hoặc `JoinFamilyActivity`.
  - `CreateFamilyActivity` → `FamilyCreatedActivity` → `HomeActivity` (`EXTRA_USER_ROLE = ROLE_PARENT`).
  - `JoinFamilyActivity` → `MemberWelcomeActivity` → `HomeActivity` (`EXTRA_USER_ROLE = ROLE_MEMBER`).
- **Home & Navigation (`app/src/main/java/com/familycare/HomeActivity.kt`):**
  - Quản lý `BottomNavigationView` theo role (`bottom_nav_menu` 4 tab cho Bố/Mẹ; `bottom_nav_menu_member` 3 tab cho Ông/Bà) bằng cơ chế `show`/`hide` Fragment.
  - Các Fragment hiện có: `HomeFragment`, `MemberHomeFragment`, `HealthFragment`, `HealthDashboardFragment`, `NutritionFragment`, `MemberMealFragment`, `ScheduleFragment`, `ReminderDialogFragment`, `MedicationDetailBottomSheet`.

## 3. Lưu ý & Thay đổi phát sinh (So với docs gốc)

- `app/build.gradle.kts` đã có `firebase-bom:34.0.0`, `firebase-auth`, `firebase-firestore` (và `firebase-storage`, lưu ý không dùng Storage theo rule kiến trúc), plugin `com.google.gms.google-services`, cùng `kotlinx-coroutines-play-services:1.10.1`, `androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7`, `androidx.lifecycle:lifecycle-runtime-ktx:2.8.7`.
- Các màn hình hiện dùng `findViewById` (chưa bật `viewBinding = true` trong `build.gradle.kts`).
- Role hiện đang được cache tạm trong `SharedPreferences` (`family_care_prefs` với key `user_role` trong `HomeActivity.kt`), chưa đồng bộ với `users/{uid}` trên Firestore.

## 4. Nhiệm vụ tiếp theo cho Agent kế tiếp (Bắt đầu Phase 2)

1. Nối `LoginActivity` (`edtEmail`, `edtPassword`, `btnLogin`, `btnGoogle`, `tvForgotPassword`) với `AuthRepository` và `SessionManager` (tự động kiểm tra `currentUser` / `familyId` để điều hướng thẳng `HomeActivity` hoặc `RoleSelectionActivity`).
2. Nối `RegisterAccountActivity` (`nameInput`, `emailInput`, `passwordInput`, `registerButton`) với `AuthRepository.registerWithEmail` và lưu session vào `SessionManager`.
3. Cập nhật `RoleSelectionActivity` gọi `AuthRepository.updateUserRole` đồng bộ `users/{uid}` song song với `SessionManager.saveRole`.
