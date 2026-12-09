# CANi Web UI Design Specification

Tài liệu quy chuẩn giao diện chính thức cho `Code/web/`, làm nguồn tham chiếu duy nhất cho CSS tokens, icon system và các UI primitives dùng chung.

---

## 1. Bảng Màu Thương Hiệu (Brand & Semantic Tokens)

Mọi màu sắc được định nghĩa tập trung trong `web/src/index.css` (`--color-*` và alias `--cani-*`):

| Nhóm | Token chính | Giá trị | Mục đích sử dụng |
| :--- | :--- | :--- | :--- |
| Primary Brand | `--color-primary` / `--cani-primary` | `#5B86E5` | CTA chính, focus ring, trạng thái đang chọn |
| Primary Hover | `--color-primary-hover` | `#4a75d4` | Hover cho nút chính và liên kết tương tác |
| Primary Deep | `--cani-primary-deep` | `#2857b8` | Chữ nhấn trên nền nhạt `#eff6ff` (đạt tương phản WCAG AA) |
| Brand Gradient | `--gradient-brand` | `135deg, #5B86E5 -> #36D1DC` | Banner, nút CTA nổi bật, step active |
| Page Surface | `--color-bg-page` | `#f8fafc` | Nền trang tổng thể |
| Card Surface | `--color-surface-card` | `#ffffff` | Thẻ nội dung, modal, panel |
| Border | `--color-border` | `#e2e8f0` | Viền thẻ, input, divider |
| Text Title / Body | `--color-text-main` / `--color-text-body` | `#0f172a` / `#334155` | Tiêu đề và nội dung chính |
| Success | `--color-success` | `#10b981` | Hoàn tất, đã xác nhận, hợp lệ |
| Warning | `--color-warning` | `#f59e0b` | Cảnh báo nhẹ, chờ xác nhận |
| Danger / Emergency | `--color-danger` (`#ef4444`), `#e11d48` / `#dc2626` | Đỏ / Rose | Lỗi, xóa, Điều phối khẩn cấp (Emergency Dispatch) |

---

## 2. Typography & Scale

- **Font family:** `'Be Vietnam Pro'` (tối ưu dấu tiếng Việt), fallback `-apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif`.
- **Border Radius:** `--radius-sm` (`8px`), `--radius-md` (`12px`), `--radius-lg` (`18px`), `--radius-xl` (`24px`), `--radius-full` (`9999px`).
- **Số liệu tiền tệ & thời gian:** Dùng `font-variant-numeric: tabular-nums` cho bảng, dự toán và bộ đếm.

---

## 3. Icon System & UI Primitives

- **Icon chuẩn:** Sử dụng **`lucide-react`** (`size={16..20}`, `strokeWidth={2}`) thay cho `<svg>` viết tay và ký tự Unicode (`▾`, `✕`, `✓`, `⚠`).
- **Shared Primitives (`web/src/components/common/`):**
  - `BaseModal`: Modal chuẩn hóa portal, phím `Escape`, backdrop click guard, sticky header/footer, các kích thước `sm | md | lg | xl`.
  - `StatusBadge`: Huy hiệu trạng thái dùng chung (`neutral | primary | success | warning | danger | info`).
  - `PromptModal`, `Toast`, `SkeletonLoader`, `ErrorBoundary`, `MapModal`, `PrivateMediaImage`, `SignedMediaLink`.
