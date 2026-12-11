# Family Care - Backend Architecture & AI Agent Guidelines

> **Mục đích tài liệu:** Cung cấp ngữ cảnh về kiến trúc backend Firebase, cấu trúc dữ liệu Firestore, phân quyền và các quy tắc kỹ thuật để AI Agent hỗ trợ kết nối backend (thay thế fake data hiện tại) cho ứng dụng **Family Care**.

## 1. Tổng quan dự án & Tech Stack

* **Tên ứng dụng:** Family Care
* **Trạng thái hiện tại:** Đã hoàn thiện giao diện (Kotlin + XML Layouts, ViewBinding) và đang sử dụng fake data. Mục tiêu là tích hợp backend thật.
* **Backend (BaaS):** **Firebase** (Gói **Spark - Miễn phí**).
  * **Authentication:** Email/Password & Google Sign-In (KHÔNG dùng Phone/SMS OTP).
  * **Database:** Cloud Firestore (NoSQL, real-time sync).
  * **Local Notifications:** `AlarmManager` / `WorkManager` trên thiết bị Android (KHÔNG dùng Cloud Functions vì gói Spark không hỗ trợ deploy mới).
  * **Storage:** KHÔNG dùng Firebase Cloud Storage; giữ nguyên tài nguyên ảnh/icon nội bộ (drawable) hoặc URL nhẹ.

## 2. Cấu trúc Cloud Firestore Schema

Dữ liệu gia đình được gom vào subcollection dưới `families/{familyId}` để tối ưu truy vấn và phân quyền.

```text
firestore-root/
├── users/{userId}
├── inviteCodes/{code}
└── families/{familyId}
    ├── members/{memberId}
    ├── medications/{medId}
    ├── medicationLogs/{logId}
    ├── meals/{mealId}
    ├── healthMetrics/{metricId}
    └── journals/{journalId}
```

### Chi tiết các Document:

* **`users/{uid}`**: `uid`, `fullName`, `email`, `avatarKey`, `familyId` (nullable), `role` (`"ADMIN"` | `"MEMBER"`), `createdAt`
* **`inviteCodes/{code}`**: `code` (VD: `"FC8X92"`), `familyId`, `familyName`, `adminId`, `createdAt`
* **`families/{familyId}`**: `id`, `name`, `adminId`, `inviteCode`, `createdAt`
* **`families/{familyId}/members/{uid}`**: `uid`, `displayName`, `relation` (`"Bố"`, `"Mẹ"`...), `role`, `joinedWithCode`, `healthProfile`: `{ bloodType, heightCm, allergies[], chronicDiseases[], emergencyPhone }`
* **`families/{familyId}/medications/{medId}`**: `id`, `memberId`, `memberName`, `name`, `dosage`, `mealTiming`, `times` (`List<String>` VD: `["08:00", "20:00"]`), `startDate`, `endDate`, `isActive`, `note`, `createdBy`
* **`families/{familyId}/medicationLogs/{logId}`**: `id` (quy ước: `{medId}_{yyyy-MM-dd}_{HHmm}`), `medId`, `medName`, `dosage`, `memberId`, `date` (`"yyyy-MM-dd"`), `scheduledTime`, `status` (`"PENDING"` | `"TAKEN"` | `"SKIPPED"`), `takenAt`
* **`families/{familyId}/meals/{mealId}`**: `id`, `date` (`"yyyy-MM-dd"`), `mealType` (`"BREAKFAST"` | `"LUNCH"` | `"DINNER"`), `title`, `calories`, `dishes` (`List<String>`), `note`, `createdBy`
* **`families/{familyId}/healthMetrics/{metricId}`**: `id`, `memberId`, `type` (`"BLOOD_PRESSURE"` | `"HEART_RATE"` | `"WEIGHT"` | `"BLOOD_SUGAR"`), `value1` (`Double`), `value2` (`Double?`), `unit`, `recordedAt`, `note`
* **`families/{familyId}/journals/{journalId}`**: `id`, `familyId`, `date` (`"yyyy-MM-dd"`), `targetMemberId` (`"ALL"` hoặc `uid`), `targetMemberName`, `authorUid`, `authorName`, `authorAvatarKey`, `content`, `createdAtMillis`

## 3. Quy tắc Phân quyền & Security Rules

* **Admin:** Tạo gia đình, cấp mã mời, thêm/sửa/xóa lịch thuốc và chỉ số cho bản thân hoặc thành viên khác; xóa thành viên (`removeMember`) và xóa nhật ký bất kỳ.
* **Member:** Gia nhập bằng mã mời, tự quản lý hồ sơ cá nhân, đánh dấu cữ thuốc của mình, thêm món ăn/chỉ số của mình, đọc/viết nhật ký gia đình (`journals`, chỉ sửa/xóa bài do mình viết `authorUid == request.auth.uid`), tự rời gia đình (`leaveFamily`). Không được tự nâng `role` lên `ADMIN`.
* **Invite Codes:** Chỉ cho phép `get` (tra cứu đích danh 1 mã), cấm `list` (quét toàn bộ mã).
* **File cấu hình Security Rules:** Được lưu đồng bộ tại `firestore.rules` ở thư mục gốc của repo để đối chiếu và deploy lên Firebase Console.

## 4. Quy tắc bắt buộc khi AI Agent viết code tích hợp Backend

1. **Kotlin Data Classes cho Firestore:**
   * Mọi `data class` dùng `.toObject()` **BẮT BUỘC** phải có giá trị mặc định cho tất cả thuộc tính để tạo constructor rỗng (VD: `val id: String = ""`, `val times: List<String> = emptyList()`).
   * Dùng `@ServerTimestamp val createdAt: Date? = null` cho các mốc thời gian.

2. **Thao tác đa bảng bằng `WriteBatch`:**
   * Khi **Tạo gia đình (Admin)**, phải dùng `db.batch()` ghi đồng thời 4 document: `families/{id}`, `inviteCodes/{code}`, `families/{id}/members/{uid}`, và cập nhật `users/{uid}`. (Security Rules đã hỗ trợ `getAfter()` cho luồng này).
   * Khi **Tham gia gia đình (Member)**, dùng `WriteBatch` ghi `families/{id}/members/{uid}` và cập nhật `users/{uid}`.

3. **Bất đồng bộ (Async):**
   * Sử dụng Kotlin Coroutines (`kotlinx-coroutines-play-services`) với `.await()` trong `Repository` / `ViewModel`. Không lồng callback (callback hell).

4. **Tối ưu chi phí đọc Firestore (Gói Spark):**
   * Luôn lọc dữ liệu theo ngày (`whereEqualTo("date", today)`) hoặc giới hạn số lượng (`limit(20)`) khi gắn `addSnapshotListener` để thay thế fake data.

5. **Báo thức nhắc thuốc:**
   * Lắng nghe `medications` (`isActive == true`, `memberId == currentUid`) và lên lịch báo thức cục bộ bằng `AlarmManager` / `WorkManager`. Không viết code gọi Cloud Functions.