# Sổ Tay Vận Hành: Đồng Bộ Biến Môi Trường (.env) & Quy Trình Release File APK Mobile

> **Tài liệu hướng dẫn kỹ thuật dành cho nhóm phát triển dự án CANi - Event Staffing Platform**  
> *Áp dụng cho: Web Frontend (React/Vite), Backend (Spring Boot), Mobile App (Flutter).*

---

## 📌 Mục lục
1. [Nguyên tắc cốt lõi: Tại sao không đẩy file .env lên Git?](#1-nguyên-tắc-cốt-lõi-tại-sao-không-đẩy-file-env-lên-git)
2. [Phần I: Cách thay đổi và đồng bộ biến môi trường lên chỗ Deploy](#phần-i-cách-thay-đổi-và-đồng-bộ-biến-môi-trường-lên-chỗ-deploy)
   - [1. Web Frontend (Vercel)](#1-web-frontend-vercel)
   - [2. Backend Spring Boot (Render / Railway / VPS Docker)](#2-backend-spring-boot-render--railway--vps-docker)
   - [3. Bảng danh mục các biến môi trường Production bắt buộc](#3-bảng-danh-mục-các-biến-môi-trường-production-bắt-buộc)
   - [4. Quy chuẩn cập nhật file .env.example](#4-quy-chuẩn-cập-nhật-file-envexample)
3. [Phần II: Quy trình đóng gói và Release file APK mới (Mobile Flutter)](#phần-ii-quy-trình-đóng-gói-và-release-file-apk-mới-mobile-flutter)
   - [1. Tại sao Mobile bắt buộc phải Build lại APK khi đổi URL/Key?](#1-tại-sao-mobile-bắt-buộc-phải-build-lại-apk-khi-đổi-urlkey)
   - [2. Kiểm tra trước khi Build](#2-kiểm-tra-trước-khi-build)
   - [3. Lệnh Build APK thực chiến](#3-lệnh-build-apk-thực-chiến)
   - [4. Vị trí file sau khi Build & Cách cài đặt lên điện thoại](#4-vị-trí-file-sau-khi-build--cách-cài-đặt-lên-điện-thoại)
   - [5. Xử lý các lỗi thường gặp (Troubleshooting)](#5-xử-lý-các-lỗi-thường-gặp-troubleshooting)
4. [Tóm tắt quy trình thao tác nhanh (Cheat Sheet)](#tóm-tắt-quy-trình-thao-tác-nhanh-cheat-sheet)

---

## 1. Nguyên tắc cốt lõi: Tại sao không đẩy file .env lên Git?

1. **Nguyên tắc Zero-Secret-in-Git:**  
   File `.env` chứa các bí mật tối quan trọng: Mật khẩu Database Supabase, `PAYOS_API_KEY`, `SUPABASE_SERVICE_ROLE_KEY`... File này luôn nằm trong `.gitignore` và **tuyệt đối không bao giờ được commit lên Git**.
2. **Cơ chế nạp cấu hình trên Cloud:**  
   Chỗ deploy (Vercel, Render, Railway, AWS...) không đọc file `.env` từ máy tính của bạn. Nền tảng Cloud đọc giá trị từ **Tab Environment Variables** trên Dashboard quản trị dự án.
3. **Phân biệt hai loại biến môi trường:**
   - **Build-time Variable (Frontend Web):** Giá trị được "nướng" (bake) trực tiếp vào bundle JavaScript lúc chạy lệnh `npm run build`. Đổi biến xong **bắt buộc phải Redeploy**.
   - **Runtime Variable (Backend Java):** Giá trị được truyền vào hệ điều hành của container lúc khởi động ứng dụng. Đổi biến xong **hệ thống tự restart container** để nhận.

---

## Phần I: Cách thay đổi và đồng bộ biến môi trường lên chỗ Deploy

### 1. Web Frontend (Vercel)

#### Cách 1: Qua giao diện Vercel Dashboard (Khuyên dùng)
1. Đăng nhập [Vercel Dashboard](https://vercel.com) -> Nhấp chọn dự án **cani-web**.
2. Vào **Settings** -> Chọn tab **Environment Variables** ở menu bên trái.
3. Tìm biến cần chỉnh sửa (hoặc bấm **Add Another** nếu thêm biến mới):
   - Key: `VITE_API_BASE_URL`
   - Value: `https://api.yourdomain.com` *(Địa chỉ backend production thực tế, không có dấu `/` ở cuối)*.
   - Environments: Tích chọn **Production**, **Preview**, và **Development**.
4. Bấm nút **Save**.
5. > ⚠️ **BƯỚC QUAN TRỌNG NHẤT:**  
   > Vì biến `VITE_*` được đóng gói lúc Build, bạn phải vào tab **Deployments** -> Bấm vào dấu **3 chấm (...)** ở bản deploy mới nhất -> Chọn **Redeploy** (bỏ tích *Use existing Build Cache* nếu có) để Vercel đóng gói lại mã nguồn với URL mới!

#### Cách 2: Qua Vercel CLI (Từ Terminal máy bạn)
```powershell
cd Code/web

# Đăng nhập Vercel (nếu chưa đăng nhập)
vercel login

# Thêm hoặc ghi đè biến môi trường trên Production
vercel env add VITE_API_BASE_URL production

# Kéo cấu hình mới nhất từ Vercel về máy local để kiểm tra
vercel env pull .env.production.local
```

---

### 2. Backend Spring Boot (Render / Railway / VPS Docker)

#### A. Nền tảng Render / Railway:
1. Vào Dashboard -> Nhấp chọn dịch vụ **cani-backend**.
2. Vào mục **Environment** (trên Render) hoặc **Variables** (trên Railway).
3. Sửa hoặc thêm các biến cần thay đổi (ví dụ: `PAYOS_API_KEY`, `FRONTEND_BASE_URL`...).
4. Bấm **Save Changes**.
5. **Cơ chế:** Render/Railway sẽ tự động kích hoạt tiến trình nạp lại biến môi trường và **Restart lại Container Backend**. Bạn không cần thao tác build lại thủ công.

#### B. Triển khai bằng VPS riêng (Ubuntu / Debian qua Docker Compose):
1. Kết nối SSH vào máy chủ VPS:
   ```bash
   ssh root@your-server-ip
   ```
2. Mở file `.env` của Backend trên VPS để sửa:
   ```bash
   nano /opt/cani/backend/.env
   ```
3. Lưu file (`Ctrl + O`, `Enter`, `Ctrl + X`).
4. Khởi động lại service Backend để nhận cấu hình mới:
   ```bash
   cd /opt/cani
   docker compose restart backend
   # Hoặc kiểm tra log khởi động:
   docker compose logs -f --tail=100 backend
   ```

---

### 3. Bảng danh mục các biến môi trường Production bắt buộc

Khi triển khai Backend chạy Profile `prod`, hệ thống có bộ bảo vệ `ProductionConfigValidator` sẽ từ chối khởi động nếu thiếu hoặc trỏ nhầm các biến sau:

| Tên biến (Environment Variable) | Ý nghĩa nghiệp vụ | Ví dụ giá trị Production hợp lệ |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | Kích hoạt cấu hình production | `prod` |
| `DB_URL` | Kết nối CSDL PostgreSQL Supabase Cloud | `jdbc:postgresql://db.[REF].supabase.co:5432/postgres?sslmode=require` |
| `DB_USERNAME` | Tên người dùng CSDL | `postgres` |
| `DB_PASSWORD` | Mật khẩu CSDL Cloud | `[Mật_khẩu_Supabase_của_nhóm]` |
| `SUPABASE_URL` | URL dự án Supabase Auth | `https://[REF].supabase.co` |
| `SUPABASE_ANON_KEY` | Public Anon Key của Supabase | `eyJhbGciOi...` |
| `SUPABASE_SERVICE_ROLE_KEY` | Secret Service Role Key (Chỉ lưu ở Backend) | `eyJhbGciOi...` |
| `FRONTEND_BASE_URL` | Domain chính thức của Web EO (Dùng tạo link mời ca) | `https://app.cani.vn` *(Không dùng localhost)* |
| `CORS_ALLOWED_ORIGINS` | Danh sách domain Frontend được gọi API | `https://app.cani.vn,https://cani.vn` |
| `PAYOS_CLIENT_ID` | Client ID Cổng thanh toán PayOS | `[Client_ID_thật_trên_PayOS]` |
| `PAYOS_API_KEY` | API Key Cổng thanh toán PayOS | `[API_Key_thật_trên_PayOS]` |
| `PAYOS_CHECKSUM_KEY` | Checksum Key xác thực Webhook PayOS | `[Checksum_Key_thật]` |
| `PAYOS_RETURN_URL` | URL Web chuyển hướng về sau khi thanh toán thành công | `https://app.cani.vn/eo` |
| `PAYOS_CANCEL_URL` | URL Web chuyển hướng về khi người dùng bấm hủy | `https://app.cani.vn/eo?cancel=true` |

---

### 4. Quy chuẩn cập nhật file .env.example

Mỗi khi bạn thêm biến mới hoặc đổi tên biến:
1. Mở file [backend/.env.example](file:///D:/SEP490/Code/backend/.env.example) hoặc [web/.env.example](file:///D:/SEP490/Code/web/.env.example).
2. Khai báo tên biến kèm giá trị mẫu (ví dụ: `PAYOS_CLIENT_ID=YOUR_CLIENT_ID_HERE`).
3. Commit file `.env.example` lên Git. **Tuyệt đối không commit file `.env` thật!**

---

## Phần II: Quy trình đóng gói và Release file APK mới (Mobile Flutter)

### 1. Tại sao Mobile bắt buộc phải Build lại APK khi đổi URL/Key?
- Ứng dụng di động Flutter khi xuất ra file APK là **mã máy nhị phân AOT (Ahead-Of-Time compiled)** chạy trực tiếp trên chip điện thoại.
- Biến cấu hình `API_BASE_URL` được nạp vào mã máy ngay lúc gõ lệnh build thông qua cờ `--dart-define`.
- Khi URL Backend hoặc cấu hình hệ thống thay đổi, **bắt buộc phải build lại file APK mới** và cài đè lên điện thoại.

---

### 2. Kiểm tra trước khi Build
1. **Kiểm tra URL Backend:** Đảm bảo Backend Production đã chạy và có chứng chỉ SSL `https://` (ví dụ: `https://api.cani.vn`).
2. **Kiểm tra phiên bản ứng dụng (Nếu cần tăng version):**
   - Mở file [mobile/pubspec.yaml](file:///D:/SEP490/Code/mobile/pubspec.yaml#L5).
   - Tăng số build trong dòng `version: 1.0.0+1` (ví dụ thành `version: 1.0.1+2`).

---

### 3. Lệnh Build APK thực chiến

Mở Terminal (PowerShell) trên máy tính và chạy các lệnh sau:

```powershell
# Di chuyển vào thư mục dự án mobile
cd D:\SEP490\Code\mobile
```

#### Lệnh A: Build Universal APK (Khuyên dùng nhất khi Demo / Thử nghiệm)
*Tạo ra 1 file APK duy nhất chạy được trên mọi dòng điện thoại Android (ARM32, ARM64, x86_64).*

```powershell
D:\Code\flutter\bin\flutter.bat build apk --release --dart-define=API_BASE_URL=https://api.cani.vn
```
*(Nếu máy bạn đã cài Flutter vào biến môi trường PATH hệ thống, có thể gõ trực tiếp `flutter build apk --release --dart-define=...`)*.

---

#### Lệnh B: Build tối ưu dung lượng (Split per ABI)
*Tạo ra các file APK riêng biệt cho từng loại CPU (giúp giảm dung lượng file tải xuống từ ~40MB xuống chỉ còn ~15MB).*

```powershell
D:\Code\flutter\bin\flutter.bat build apk --release --split-per-abi --dart-define=API_BASE_URL=https://api.cani.vn
```
- Khi gửi cho người dùng cài, hãy chọn file dành cho chip 64-bit phổ biến nhất hiện nay: `app-arm64-v8a-release.apk`.

---

#### Lệnh C: Build Android App Bundle (.aab) để đẩy lên Google Play Store
```powershell
D:\Code\flutter\bin\flutter.bat build appbundle --release --dart-define=API_BASE_URL=https://api.cani.vn
```

---

### 4. Vị trí file sau khi Build & Cách cài đặt lên điện thoại

#### Vị trí file đầu ra trên máy tính:
- Với **Lệnh A (Universal APK):**
  ```text
  D:\SEP490\Code\mobile\build\app\outputs\flutter-apk\app-release.apk
  ```
- Với **Lệnh B (Split per ABI):**
  ```text
  D:\SEP490\Code\mobile\build\app\outputs\flutter-apk\app-arm64-v8a-release.apk
  ```
- Với **Lệnh C (Google Play Store Bundle):**
  ```text
  D:\SEP490\Code\mobile\build\app\outputs\bundle\release\app-release.aab
  ```

#### Cách cài đặt file APK lên điện thoại Android:

- **Cách 1: Cài trực tiếp qua cáp USB máy tính (Nhanh nhất cho lập trình viên)**
  1. Cắm điện thoại vào máy tính qua cáp USB, bật chế độ **Gỡ lỗi USB (USB Debugging)** trong cài đặt nhà phát triển trên điện thoại.
  2. Mở PowerShell gõ lệnh:
     ```powershell
     cd D:\SEP490\Code\mobile
     adb install -r build/app/outputs/flutter-apk/app-release.apk
     ```
     *(Tham số `-r` nghĩa là reinstall - giữ nguyên dữ liệu đăng nhập cũ nếu có)*.

- **Cách 2: Gửi file APK để cài thủ công (Dành cho thành viên nhóm / Hội đồng chấm)**
  1. Tải file `app-release.apk` lên Google Drive, Zalo, hoặc Telegram.
  2. Mở điện thoại tải file về -> Bấm **Cài đặt** (Cho phép cài ứng dụng từ nguồn không xác định nếu điện thoại hỏi).

---

### 5. Xử lý các lỗi thường gặp (Troubleshooting)

#### Lỗi 1: `StateError: Bản phát hành (Release) bắt buộc truyền API_BASE_URL qua --dart-define`
- **Nguyên nhân:** Bạn chạy lệnh `flutter build apk --release` nhưng quên không truyền cờ `--dart-define=API_BASE_URL=...` hoặc để giá trị rỗng.
- **Cách sửa:** Luôn gắn kèm `--dart-define=API_BASE_URL=https://api.yourdomain.com` trong câu lệnh build.

#### Lỗi 2: `StateError: API_BASE_URL không được trỏ tới localhost hoặc IP mạng nội bộ trong bản phát hành (Release)`
- **Nguyên nhân:** Cơ chế bảo vệ sản phẩm của CANi phát hiện bạn đang truyền `http://localhost:8080` hoặc `192.168.x.x` vào bản Release.
- **Cách sửa:** Thay bằng domain public có chứng chỉ bảo mật (ví dụ: `https://api.cani.vn` hoặc link ngrok/cloudflared HTTPS hợp lệ).

#### Lỗi 3: Cài đặt APK thành công nhưng App mở lên không load được dữ liệu mạng
- **Nguyên nhân:** URL backend dùng giao thức `http://` thay vì `https://`. Hệ điều hành Android từ Android 9 (API 28) trở lên mặc định chặn toàn bộ kết nối không mã hóa (Cleartext Traffic).
- **Cách sửa:** Bắt buộc cấu hình SSL/HTTPS cho backend khi deploy production.

---

## Tóm tắt quy trình thao tác nhanh (Cheat Sheet)

```text
========================================================================
                      QUY TRÌNH KHI ĐỔI CẤU HÌNH / KEY
========================================================================

1. KHI ĐỔI KEY BACKEND (Database, PayOS, Supabase, CORS...):
   -> Vào Dashboard Render / Railway / VPS -> Sửa biến -> Lưu -> Server tự Restart.

2. KHI ĐỔI KEY WEB FRONTEND (API URL, Supabase Anon Key...):
   -> Vào Vercel Settings -> Environment Variables -> Sửa biến -> Lưu.
   -> Vào Deployments -> Bấm vào bản mới nhất -> Chọn "Redeploy".

3. KHI ĐỔI KEY / API URL MOBILE (Worker App):
   -> Mở PowerShell:
      cd D:\SEP490\Code\mobile
      D:\Code\flutter\bin\flutter.bat build apk --release --dart-define=API_BASE_URL=https://[DOMAIN_BACKEND_MOI]
   -> Lấy file APK tại: mobile/build/app/outputs/flutter-apk/app-release.apk
   -> Cài lên điện thoại kiểm tra.
========================================================================
```
