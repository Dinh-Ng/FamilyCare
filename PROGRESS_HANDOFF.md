# Progress Handoff

## 2026-12-11 — Đồng bộ UI thẻ "Chỉ số sinh hiệu gần nhất" (`HealthDashboardFragment`)

### Files đã thay đổi / tạo mới
- `app/src/main/res/drawable/bg_blood_pressure_progress.xml`: Tạo `layer-list` drawable cho `ProgressBar` với track nền bo tròn (`#E5E7EB`) và layer `@android:id/progress` hỗ trợ `progressTintList`.
- `app/src/main/res/drawable/ic_warning_badge.xml`: Tạo vector icon cảnh báo (dấu `!` trong hình tròn) dùng cho trạng thái cần theo dõi / cảnh báo.
- `app/src/main/res/layout/layout_health_dashboard_vitals_card.xml`:
  - Thêm ID `layoutBloodPressureBadge` và `ivBloodPressureBadgeIcon` cho badge trạng thái huyết áp.
  - Thay thế thanh tiến độ tĩnh (`RelativeLayout`) bằng `ProgressBar` (`@+id/pbBloodPressure`) dùng `bg_blood_pressure_progress`.
- `app/src/main/java/com/familycare/ui/health/HealthDashboardFragment.kt`:
  - Bổ sung `renderBloodPressureCard(latestBp: HealthMetric?)` và `BloodPressureUiState` để đồng bộ màu chữ chỉ số, màu nền/chữ/icon của badge, giá trị & màu `ProgressBar` (`(sys / 200f * 100).roundToInt().coerceIn(15, 100)`), và nhãn trạng thái an toàn theo 4 ngưỡng:
    - Chưa có dữ liệu (`--/--`): Badge `"Chưa đo"` (nền `#F3F4F6`, chữ `#6B7280`, ẩn icon), `progress = 0`.
    - Bình thường (`sys` `90..129` và `dia` `60..84`): Badge `"Ổn định - Tốt"` (nền `#E0F7EF`, chữ & icon tick `#00614F`), thanh tiến độ `#00614F`.
    - Tiền tăng huyết áp (`sys` `130..139` hoặc `dia` `85..89`) / Huyết áp thấp (`sys < 90` hoặc `dia < 60`): Badge `"Cần theo dõi"` / `"Huyết áp thấp"` (nền `#FFF4E5`, chữ & icon cảnh báo `#C2410C`), thanh tiến độ `#F59E0B`.
    - Huyết áp cao (`sys >= 140` hoặc `dia >= 90`): Badge `"Cần theo dõi"` (nền `#FEE2E2`, chữ & icon cảnh báo `#DC2626`), số chỉ số `#DC2626`, thanh tiến độ `#DC2626`.
  - Dùng `ViewCompat.setBackgroundTintList` và `ImageViewCompat.setImageTintList` để giữ nguyên bo góc pill, đồng thời kiểm tra `if (!isAdded || view == null) return` trước khi cập nhật UI.

### Xác nhận build
- Đã chạy `./gradlew assembleDebug` -> `BUILD SUCCESSFUL`.

## 2026-12-11 — Sửa race condition khi Member đăng xuất từ `AccountActivity`

### Files đã thay đổi
- `app/src/main/java/com/familycare/util/SessionManager.kt`:
  - Bổ sung `@Volatile var isLoggingOut: Boolean = false` trong `companion object`.
  - Reset `SessionManager.isLoggingOut = false` trong `saveUserSession(user)`.
- `app/src/main/java/com/familycare/AccountActivity.kt`:
  - Trong `performLogout()`: đặt `SessionManager.isLoggingOut = true` ngay đầu hàm, hủy `memberObserveJob`, gọi `sessionManager.clearSession()` trước `authRepository.signOut()`, bọc `CredentialManager.clearCredentialState(...)` trong `try-catch`, mở `LoginActivity` với `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_CLEAR_TASK` và gọi `finishAffinity()`.
- `app/src/main/java/com/familycare/HomeActivity.kt`:
  - Thêm chốt chặn ngay đầu `handleMemberRemovedFromFamily()` (trước khi gán `isHandlingMemberRemoval = true`): return ngay nếu `SessionManager.isLoggingOut`, `authRepository.currentUid.isNullOrBlank()`, `!sessionManager.isLoggedIn()`, `sessionManager.getFamilyId().isNullOrBlank()`, `SessionManager.toUiRole(sessionManager.getRole()) != ROLE_MEMBER`, hoặc `isFinishing || isDestroyed`.
  - Bổ sung kiểm tra `shouldIgnoreFirestoreEvent()` (`SessionManager.isLoggingOut || authRepository.currentUid.isNullOrBlank() || !sessionManager.isLoggedIn()`) tại các collector/catch của `observeMedicationAlarms`, `observeMembershipStatus`, và `observeFamilyMembers`.
  - Lưu `Job` của 3 listener (`medicationAlarmsJob`, `membershipStatusJob`, `familyMembersJob`) và hủy trong `onDestroy()`.
- `app/src/main/java/com/familycare/auth/LoginActivity.kt`:
  - Reset `SessionManager.isLoggingOut = false` trong `onCreate()`.

### Xác nhận build
- Đã chạy `./gradlew assembleDebug` -> `BUILD SUCCESSFUL`.

## 2026-12-11 — Sửa nút Back trên `RoleSelectionActivity` quay về `LoginActivity` sạch sẽ

### Files đã thay đổi
- `app/src/main/res/layout/activity_role_selection.xml`:
  - Bổ sung `android:clickable="true"` và `android:focusable="true"` cho nút `btnRoleBack`.
- `app/src/main/java/com/familycare/auth/RoleSelectionActivity.kt`:
  - Gắn `btnRoleBack.setOnClickListener { navigateBackToLogin() }` và đăng ký `onBackPressedDispatcher.addCallback(...)` gọi `navigateBackToLogin()`.
  - Triển khai `navigateBackToLogin()`: chống bấm đúp với `isNavigatingBack`, vô hiệu hóa nút Back / Tiếp tục / thẻ chọn vai trò, đặt `SessionManager.isLoggingOut = true`, gọi `sessionManager.clearSession()`, `authRepository.signOut()`, và `CredentialManager.create(this@RoleSelectionActivity).clearCredentialState(ClearCredentialStateRequest())` trong `lifecycleScope.launch` (bọc `try-catch`), không chạm vào `updateUserRole()` hay `users/{uid}.familyId` trên Firestore, rồi mở `LoginActivity` với `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_CLEAR_TASK` và gọi `finish()`.
- Đã kiểm tra `LoginActivity.kt` (`SessionManager.isLoggingOut = false` trong `onCreate()`, `handleAuthenticatedUser(user)` điều hướng sang `RoleSelectionActivity` khi `user.familyId.isNullOrBlank()`) và `SplashActivity.kt` (điều hướng sang `RoleSelectionActivity` khi `user.familyId` rỗng).

### Xác nhận build
- Đã chạy `./gradlew assembleDebug` -> `BUILD SUCCESSFUL`.
