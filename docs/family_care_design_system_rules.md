# FAMILY CARE — DESIGN SYSTEM & UI CONSISTENCY RULES

> **Mục đích tài liệu:** Đây là nguồn chuẩn duy nhất (Single Source of Truth) về giao diện cho toàn bộ ứng dụng Android **Family Care**. Mọi màn hình (Trang chủ, Sức khỏe, Dinh dưỡng, Lịch & Nhật ký, Hồ sơ, Form nhập liệu) đều phải tuân thủ nghiêm ngặt các quy tắc dưới đây.
> **Quy tắc bắt buộc đối với AI Agent / Developer:** Tuyệt đối KHÔNG viết cứng (hardcode) mã màu hex, kích thước `dp`, hay cỡ chữ `sp` trực tiếp trong tệp layout XML. Mọi thuộc tính phải tham chiếu qua `@color/...`, `@dimen/...`, và `@style/...`.

---

## 1. HỆ THỐNG CỠ CHỮ & TYPOGRAPHY (`sp`)

Ứng dụng sử dụng cặp font chữ:
- **`Plus Jakarta Sans`:** Dùng cho Tiêu đề lớn, Tên màn hình, và Các con số/chỉ số sức khỏe nổi bật.
- **`Inter`:** Dùng cho Tiêu đề nhỏ, Nội dung đoạn văn, Nhãn (Label), Nút bấm và Bảng biểu.

### 1.1. Bảng quy chuẩn thang đo chữ (Type Scale)

| Token Name (`@style/...`) | Font Family | Font Weight | Text Size (`sp`) | Line Height (`sp`) | Letter Spacing | Vị trí áp dụng bắt buộc |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `TextAppearance.FamilyCare.DisplayLarge` | Plus Jakarta Sans | Bold (700) | `56sp` | `64sp` | `-0.02` | Chỉ số đặc biệt toàn màn hình (Splash/Hero metric) |
| `TextAppearance.FamilyCare.DisplayMedium` | Plus Jakarta Sans | Bold (700) | `44sp` | `52sp` | `-0.02` | Chỉ số đo lường chính trong màn hình chi tiết sinh hiệu |
| `TextAppearance.FamilyCare.HeadlineLarge` | Plus Jakarta Sans | Bold (700) | `28sp` (Mobile)<br>`32sp` (Tablet) | `36sp`<br>`40sp` | `-0.01` | Lời chào màn hình chính, Tiêu đề lớn đầu trang |
| `TextAppearance.FamilyCare.HeadlineMedium` | Plus Jakarta Sans | SemiBold (600) | `24sp` | `32sp` | `0` | Tiêu đề trang con, Con số thống kê chính trên thẻ lớn |
| `TextAppearance.FamilyCare.HeadlineSmall` | Plus Jakarta Sans | SemiBold (600) | `20sp` | `28sp` | `0` | Giá trị trong các ô chỉ số nhỏ (Cân nặng, Chiều cao, BMI) |
| `TextAppearance.FamilyCare.TitleLarge` | Plus Jakarta Sans | SemiBold (600) | `18sp` | `26sp` | `0` | Tên món ăn nổi bật, Chỉ số huyết áp, Tiêu đề Bottom Sheet |
| `TextAppearance.FamilyCare.TitleMedium` | Inter | SemiBold (600) | `16sp` | `24sp` | `0` | Tên App trên TopBar, Tiêu đề từng Section ("Thành viên", "Lịch hôm nay") |
| `TextAppearance.FamilyCare.TitleSmall` | Inter | SemiBold (600) | `14sp` | `20sp` | `0` | Tiêu đề từng item trong danh sách, Tên thẻ con |
| `TextAppearance.FamilyCare.BodyLarge` | Inter | Regular (400) | `18sp` | `28sp` | `0` | Nội dung đọc dài ưu tiên cho người lớn tuổi (Hướng dẫn y khoa) |
| `TextAppearance.FamilyCare.BodyMedium` | Inter | Regular (400) | `16sp` | `24sp` | `0` | Văn bản nội dung tiêu chuẩn, Nội dung nhập trong EditText |
| `TextAppearance.FamilyCare.BodySmall` | Inter | Regular (400) | `14sp` | `20sp` | `0` | Mô tả phụ dưới tiêu đề, Ghi chú dinh dưỡng, Trạng thái thành viên |
| `TextAppearance.FamilyCare.LabelLarge` | Inter | SemiBold (600) | `14sp` | `20sp` | `0.01` | Chữ bên trong Nút bấm chính (Primary/Tonal Button) |
| `TextAppearance.FamilyCare.LabelMedium` | Inter | SemiBold (600) | `12sp` | `16sp` | `0.02` | Chữ trên Bottom Navigation, Nút phụ nhỏ, Tên thành viên dưới Avatar, Chip lọc |
| `TextAppearance.FamilyCare.LabelSmall` | Inter | Medium (500) | `11sp` | `14sp` | `0.03` | Đơn vị đo (`kg`, `cm`, `mmHg`), Thời gian (`07:30`), Badge nhỏ |

### 1.2. Quy tắc hiển thị số liệu & Chống tràn chữ
1. **Căn thẳng cột số (`Tabular Figures`):** Mọi `TextView` hiển thị con số biến thiên (cân nặng, huyết áp, lượng nước, calo, giờ giấc) BẮT BUỘC phải có thuộc tính:
   ```xml
   android:fontFeatureSettings="tnum"
   ```
2. **Độ tương phản chữ:**
   - Tiêu đề & số liệu chính dùng `@color/on_surface` (`#131E1B`).
   - Mô tả phụ, đơn vị đo, nhãn chưa chọn dùng `@color/on_surface_variant` (`#3E4945`).
   - Không dùng chữ màu xám nhạt gây khó đọc cho người lớn tuổi.
3. **Giới hạn dòng & Cắt chữ:** Các tiêu đề trên thẻ ngang hoặc item danh sách phải khai báo `android:maxLines="1"` (hoặc `2`) và `android:ellipsize="end"` để không làm vỡ khung thẻ.

---

## 2. BẢNG MÀU CHUẨN (`res/values/colors.xml`)

Phong cách **Corporate Modern with Soft Humanist Nuance**: Nền xanh bạc hà dịu mắt kết hợp thẻ trắng nổi khối nhẹ.

```xml
<!-- Primary: Xanh ngọc đậm (Hành động chính, trạng thái Active) -->
<color name="primary">#00614F</color>
<color name="on_primary">#FFFFFF</color>
<color name="primary_container">#0D7C66</color>
<color name="on_primary_container">#BBFFE9</color>
<color name="primary_fixed">#97F4D9</color>
<color name="primary_fixed_dim">#7BD7BD</color>

<!-- Secondary: Xanh xô thơm (Thanh tiến trình, biểu đồ phụ, chip chọn) -->
<color name="secondary">#006B59</color>
<color name="on_secondary">#FFFFFF</color>
<color name="secondary_container">#98F0D8</color>
<color name="on_secondary_container">#00705D</color>

<!-- Tertiary: Cam san hô ấm (Cảnh báo nhẹ, nhắc lịch uống thuốc/đo huyết áp, dinh dưỡng) -->
<color name="tertiary">#923921</color>
<color name="on_tertiary">#FFFFFF</color>
<color name="tertiary_container">#B15036</color>
<color name="on_tertiary_container">#FFEDE9</color>
<color name="tertiary_fixed">#FFDBD2</color>
<color name="on_tertiary_fixed">#3C0800</color>

<!-- Surfaces: Hệ thống nền phân tầng -->
<color name="background">#F0FCF7</color>
<color name="surface">#F0FCF7</color>
<color name="surface_container_lowest">#FFFFFF</color> <!-- Thẻ chính (Level 1 Card) -->
<color name="surface_container_low">#EBF6F1</color>    <!-- Ô chỉ số lồng bên trong thẻ, task đã xong -->
<color name="surface_container">#E5F1EB</color>        <!-- Nền thanh tiến trình, nút Tonal nhạt -->
<color name="surface_container_high">#DFEBE5</color>
<color name="surface_container_highest">#DAE5E0</color>

<!-- Text & Outline -->
<color name="on_surface">#131E1B</color>
<color name="on_surface_variant">#3E4945</color>
<color name="outline">#6E7A75</color>
<color name="outline_variant">#BDC9C4</color>

<!-- Semantic Error (Chỉ dùng cho lỗi nhập liệu hoặc cảnh báo khẩn cấp SOS) -->
<color name="error">#BA1A1A</color>
<color name="on_error">#FFFFFF</color>
<color name="error_container">#FFDAD6</color>
<color name="on_error_container">#93000A</color>
```

---

## 3. LƯỚI KHOẢNG CÁCH & BO GÓC (`res/values/dimens.xml`)

Tất cả khoảng cách (`margin`, `padding`, `gap`) phải tuân theo bội số của **`8dp`** (chỉ dùng `4dp` cho khoảng đệm bên trong badge hoặc chip nhỏ).

```xml
<!-- Spacing Grid -->
<dimen name="space_xs">4dp</dimen>
<dimen name="space_sm">8dp</dimen>
<dimen name="space_md">16dp</dimen>
<dimen name="space_lg">24dp</dimen>
<dimen name="space_xl">32dp</dimen>
<dimen name="space_2xl">48dp</dimen>

<!-- Layout Margins -->
<dimen name="screen_margin_horizontal">16dp</dimen>
<dimen name="section_spacing">24dp</dimen>
<dimen name="item_spacing">12dp</dimen>

<!-- Border Radius (Shapes) -->
<dimen name="radius_sm">8dp</dimen>       <!-- Checkbox, Tag vuông bo nhẹ -->
<dimen name="radius_md">16dp</dimen>      <!-- Ô chỉ số con, Item danh sách, Ô nhập liệu nhiều dòng -->
<dimen name="radius_lg">24dp</dimen>      <!-- Thẻ tính năng chính (Main Card) -->
<dimen name="radius_xl">32dp</dimen>      <!-- Góc trên của Bottom Sheet & Dialog -->
<dimen name="radius_pill">999dp</dimen>   <!-- Nút bấm, Ô nhập liệu 1 dòng, Chip lọc -->

<!-- Touch Targets & Component Heights -->
<dimen name="touch_target_min">48dp</dimen>
<dimen name="cta_height_primary">56dp</dimen>
<dimen name="top_bar_height">64dp</dimen>
<dimen name="bottom_nav_height">80dp</dimen>
<dimen name="chip_height">36dp</dimen>
```

---

## 4. QUY CHUẨN TỪNG THÀNH PHẦN (COMPONENTS)

### 4.1. Thẻ nội dung (`MaterialCardView`)
- **Thẻ chính (Main Card):**
  - Nền: `@color/surface_container_lowest` (`#FFFFFF`)
  - Bo góc: `app:cardCornerRadius="@dimen/radius_lg"` (`24dp`)
  - Đổ bóng: `app:cardElevation="2dp"` (tuyệt đối không dùng bóng đen đậm `>4dp`)
  - Viền: `app:strokeWidth="0dp"`
  - Padding bên trong: `16dp` hoặc `20dp`
- **Thẻ con lồng bên trong (Nested Tile / Stat Box):**
  - Nền: `@color/surface_container_low` (`#EBF6F1`)
  - Bo góc: `app:cardCornerRadius="@dimen/radius_md"` (`16dp`)
  - Đổ bóng: `app:cardElevation="0dp"`
  - Padding bên trong: `12dp`

### 4.2. Nút bấm (`MaterialButton`)
Mọi nút bấm đều phải bo tròn hoàn toàn (`app:cornerRadius="@dimen/radius_pill"`) và có vùng chạm tối thiểu `48dp`:
- **Primary Button (Hành động chính):** Nền `@color/primary`, chữ `@color/on_primary`, style chữ `LabelLarge` (`14sp` SemiBold), chiều cao `48dp` (hoặc `56dp` nếu đặt cố định dưới đáy màn hình).
- **Secondary / Outlined Button:** Nền trong suốt, viền `1.5dp` màu `@color/primary`, chữ `@color/primary`, style chữ `LabelLarge`.
- **Tonal Button (Hành động phụ trong thẻ):** Nền `@color/secondary_container` (hoặc `@color/surface_container`), chữ `@color/on_secondary_container` (hoặc `@color/primary`), style chữ `LabelLarge` hoặc `LabelMedium`.

### 4.3. Ô nhập liệu (`TextInputLayout` + `TextInputEditText`)
- Bắt buộc dùng style `Widget.Material3.TextInputLayout.OutlinedBox`.
- **Ô nhập 1 dòng:** Bo góc viên thuốc `app:boxCornerRadiusTopStart="@dimen/radius_pill"` (tương tự cho cả 4 góc).
- **Ô nhập ghi chú nhiều dòng:** Bo góc `16dp` (`@dimen/radius_md`).
- Viền mặc định: `1.5dp` `@color/outline_variant`; Viền khi focus: `2dp` `@color/primary`.
- Chữ nhập vào dùng `BodyMedium` (`16sp`), nhãn gợi ý dùng `BodySmall` (`14sp`).

### 4.4. Bộ chọn thành viên (Family Member Switcher)
- Avatar hình tròn kích thước `56dp × 56dp` (hoặc `48dp` ở thanh phụ).
- Thành viên đang được chọn (`Active`): Có viền ngoài `2dp` màu `@color/primary`, tên bên dưới dùng `LabelMedium` (`12sp` Bold) màu `@color/primary` kèm chấm tròn `6dp` màu `@color/primary`.
- Thành viên chưa chọn: Viền `@color/surface_container_high`, tên dùng `LabelMedium` màu `@color/on_surface_variant`.

### 4.5. Thanh điều hướng (Top Bar & Bottom Navigation)
- **Top App Bar:** Cao `64dp`, nền `@color/surface`, padding ngang `16dp`, xử lý `fitsSystemWindows` tránh tai thỏ/status bar.
- **Bottom Navigation:** Cao `80dp`, nền `@color/surface`, tối đa 4 tab (*Trang chủ*, *Sức khỏe*, *Dinh dưỡng*, *Lịch & Ký*). Item đang chọn có nền hình viên thuốc (`56dp × 32dp`) màu `@color/secondary_container`, icon và chữ `LabelMedium` (`12sp`) màu `@color/primary`.

---

## 5. CHECKLIST KIỂM TRA TRƯỚC KHI HOÀN THÀNH MÀN HÌNH

Khi AI Agent hoặc thành viên nhóm tạo/sửa bất kỳ màn hình nào, phải tự kiểm tra 6 tiêu chí sau:
- [ ] Nền gốc của màn hình đã đặt là `@color/surface` (`#F0FCF7`) chưa?
- [ ] Tất cả các thẻ chính đã dùng nền trắng `#FFFFFF`, bo góc `24dp` và bóng nhẹ `2dp` chưa?
- [ ] Toàn bộ `TextView` đã gắn đúng `TextAppearance.FamilyCare.*` theo bảng cỡ chữ ở Mục 1 chưa? (Không còn `android:textSize` viết tay).
- [ ] Các số liệu đo lường (cân nặng, huyết áp, calo, ngày giờ) đã có `android:fontFeatureSettings="tnum"` chưa?
- [ ] Tất cả nút bấm và ô nhập 1 dòng đã bo tròn viên thuốc (`@dimen/radius_pill`) và đạt chiều cao tối thiểu `48dp` chưa?
- [ ] Khoảng cách lề hai bên màn hình đã thống nhất đúng `16dp` và khoảng cách giữa các khối là `24dp` chưa?