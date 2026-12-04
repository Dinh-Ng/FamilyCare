# Quy tắc viết Commit Message (Chuẩn Commitizen)

Để lịch sử Git rõ ràng, dễ theo dõi và thuận tiện cho việc review code, tất cả thành viên trong nhóm cần tuân thủ quy tắc viết commit message theo chuẩn **Commitizen (`cz`)**.

## 1. Cấu trúc chuẩn

```text
<type>(<scope>): <subject>
```

- **`<type>`** _(Bắt buộc)_: Loại thay đổi của commit.
- **`(<scope>)`** _(Tùy chọn)_: Phạm vi hoặc module bị ảnh hưởng trong dự án (ví dụ: `auth`, `home`, `health`, `nutrition`, `schedule`, `ui`, `data`, `deps`...).
- **`<subject>`** _(Bắt buộc)_: Mô tả ngắn gọn nội dung thay đổi **bằng tiếng Anh**.

---

## 2. Danh sách các `type` quy định

| Type           | Ý nghĩa                                                                                             | Ví dụ                                                             |
| :------------- | :-------------------------------------------------------------------------------------------------- | :---------------------------------------------------------------- |
| **`feat`**     | Thêm tính năng mới                                                                                  | `feat(auth): add Google Sign-In flow`                             |
| **`fix`**      | Sửa lỗi (bug)                                                                                       | `fix(ui): resolve icon resource inflation errors in vector drawables` |
| **`docs`**     | Viết hoặc cập nhật tài liệu (README, hướng dẫn, comment...)                                         | `docs: update git commit rule examples`                           |
| **`style`**    | Chỉnh sửa không làm thay đổi logic hoạt động của code (format code, khoảng trắng, căn chỉnh UI...)  | `style(home): standardize home layout spacing`                    |
| **`refactor`** | Tái cấu trúc, dọn dẹp code nhưng không thêm tính năng mới hay sửa bug                               | `refactor(nutrition): split MemberMealFragment from NutritionFragment` |
| **`chore`**    | Các tác vụ cấu hình project, cập nhật thư viện/package, build...                                    | `chore(deps): add coroutines-play-services and lifecycle ktx`     |

---

## 3. Lưu ý khi viết `<subject>`

- Viết **bằng tiếng Anh**, ngắn gọn, rõ ràng, đi thẳng vào vấn đề (nên dưới 70 ký tự).
- Có đúng **1 khoảng trắng** sau dấu `:` (`type(scope): subject`), không viết hoa chữ cái đầu và không đặt dấu chấm `.` ở cuối câu.
- Bắt đầu bằng động từ nguyên mẫu (imperative mood) như: `add`, `fix`, `update`, `implement`, `refactor`, `remove`, `resolve`, `configure`...
- Mỗi commit chỉ nên giải quyết **một mục đích duy nhất** (không gộp vừa `feat` vừa `fix` nhiều chỗ vào chung 1 commit).

---

## 4. Ví dụ thực tế

**Nên viết:**

```bash
git commit -m "feat(health): add member health dashboard ui"
git commit -m "fix(ui): resolve icon resource inflation errors"
git commit -m "docs: add backend architecture documentation"
git commit -m "refactor(schedule): convert reminder screen to DialogFragment"
git commit -m "chore(deps): add coroutines and lifecycle dependencies"
```

**Không nên viết:**

```bash
git commit -m "update code"
git commit -m "fix bug"
git commit -m "feat(auth):thêm chức năng đăng nhập."
git commit -m "Sửa lại giao diện và thêm chức năng đăng ký."
```
