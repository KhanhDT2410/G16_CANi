import 'dart:async';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:google_sign_in/google_sign_in.dart';
import 'package:supabase_flutter/supabase_flutter.dart';

import 'package:cani/core/constants/api_constants.dart';
import 'package:cani/core/network/auth_interceptor.dart';
import 'package:cani/core/storage/worker_session_cache.dart';
import 'package:cani/core/utils/app_error_formatter.dart';

import 'package:cani/features/auth/data/auth_api.dart';
import 'package:cani/features/auth/models/account_appeal_model.dart';
import 'package:cani/features/auth/models/auth_request.dart';
import 'package:cani/features/auth/models/user_dto.dart';

final _secureStorageProvider = Provider<FlutterSecureStorage>((ref) {
  return const FlutterSecureStorage();
});

final authRepositoryProvider = Provider<AuthRepository>((ref) {
  final api = ref.watch(authApiProvider);
  final storage = ref.watch(_secureStorageProvider);
  return AuthRepository(api, storage);
});

class AccountLockedAuthException implements Exception {
  const AccountLockedAuthException({
    required this.email,
    required this.message,
    this.lockReason = '',
  });

  final String email;
  final String message;
  final String lockReason;

  @override
  String toString() => message;
}

class AuthRepository {
  const AuthRepository(this._api, this._storage);

  final AuthApi _api;
  final FlutterSecureStorage _storage;

  static const _tokenKey = 'cani_token';
  static const _refreshTokenKey = 'cani_refresh_token';
  static const _authProviderKey = 'cani_auth_provider';
  static const _invalidCredentials = 'Email hoặc mật khẩu không chính xác';
  static const _organizerWebLogin =
      'Tài khoản Ban tổ chức (EO) vui lòng đăng nhập trên website CANi.';

  static bool _isWorkerRole(String role) => role.trim().toUpperCase() == 'WORKER';

  /// App di động chỉ dành riêng cho tài khoản Nhân sự (WORKER).
  Future<void> _ensureWorkerRoleOrThrow(UserDto user) async {
    if (_isWorkerRole(user.role)) return;
    await clearSession();
    throw Exception(switch (user.role.trim().toUpperCase()) {
      'EVENT_ORGANIZER' => _organizerWebLogin,
      'ADMIN' => _invalidCredentials,
      _ => 'Thông tin đăng nhập không hợp lệ.',
    });
  }

  void _handleLockedLogin(DioException error, {String email = ''}) {
    final response = error.response?.data;
    if (response is! Map<String, Object?>) return;
    final details = response['data'];
    if (details is! Map<String, Object?> || details['code'] != 'ACCOUNT_LOCKED') return;

    final role = details['role']?.toString().trim().toUpperCase();
    if (role == 'ADMIN') throw Exception(_invalidCredentials);

    final lockedEmail = details['email']?.toString().trim() ?? '';
    final lockReason = details['lockReason']?.toString().trim() ?? '';
    final statusMessage = switch (details['status']) {
      'LOCKED' => 'Tài khoản của bạn đã bị khóa.',
      'SUSPENDED' => 'Tài khoản của bạn đang bị tạm ngưng hoạt động.',
      _ => 'Tài khoản của bạn đã bị khóa hoặc tạm ngưng hoạt động.',
    };
    throw AccountLockedAuthException(
      email: lockedEmail.isNotEmpty ? lockedEmail : email.trim(),
      message: [
        statusMessage,
        if (lockReason.isNotEmpty) 'Lý do: $lockReason',
        if (role == 'EVENT_ORGANIZER') _organizerWebLogin,
      ].join('\n'),
      lockReason: lockReason,
    );
  }

  Future<LoginResponseModel> login(String email, String password) async {
    try {
      // 1. Authenticate via Backend API (which delegates to Supabase GoTrue)
      final response = await _api.login(
        LoginRequestModel(email: email, password: password),
      );

      // 2. Chặn tài khoản ngoài vai trò WORKER (Admin, EO, CSKH) đăng nhập vào Mobile App
      await _ensureWorkerRoleOrThrow(response.user);

      // 3. Persist tokens & cached worker profile
      final authenticatedUser = response.user.copyWith(authProvider: 'password');
      AuthInterceptor.inMemoryToken = response.token;
      await _storage.write(key: _tokenKey, value: response.token);
      await _storage.write(key: _authProviderKey, value: 'password');
      if (response.refreshToken != null) {
        await _storage.write(key: _refreshTokenKey, value: response.refreshToken);
      }
      await WorkerSessionCache(_storage).saveCachedUser(authenticatedUser);

      return response.copyWith(user: authenticatedUser);
    } on DioException catch (e) {
      _handleLockedLogin(e, email: email);
      throw Exception(AppErrorFormatter.format(e, fallback: 'Đăng nhập không thành công. Vui lòng kiểm tra lại thông tin.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Đăng nhập không thành công. Vui lòng thử lại.'));
    }
  }

  Future<void> sendOtp(String email) async {
    try {
      await _api.sendOtp(email, 'REGISTER');
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể gửi mã OTP. Vui lòng kiểm tra lại email.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể gửi mã OTP. Vui lòng thử lại.'));
    }
  }

  Future<void> sendResetPasswordOtp(String email) async {
    try {
      await _api.sendOtp(email, 'RESET_PASSWORD');
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể gửi mã OTP đặt lại mật khẩu. Vui lòng kiểm tra lại email.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể gửi mã OTP đặt lại mật khẩu. Vui lòng thử lại.'));
    }
  }

  Future<void> verifyResetPasswordOtp(String email, String otp) async {
    try {
      await _api.verifyResetPasswordOtp(email, otp);
    } catch (e) {
      throw Exception(AppErrorFormatter.format(
        e,
        fallback: 'Không thể xác minh mã OTP. Vui lòng thử lại.',
      ));
    }
  }

  Future<void> confirmResetPassword({
    required String email,
    required String otp,
    required String newPassword,
  }) async {
    try {
      await _api.confirmResetPassword(
        email: email,
        otp: otp,
        newPassword: newPassword,
      );
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể đặt lại mật khẩu. Vui lòng kiểm tra lại mã OTP.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể đặt lại mật khẩu. Vui lòng thử lại.'));
    }
  }

  Future<UserDto> registerWorker({
    required String email,
    required String password,
    required String fullName,
    required String otpCode,
    String? phone,
  }) async {
    try {
      return await _api.register(
        RegisterRequestModel(
          email: email,
          password: password,
          fullName: fullName,
          otpCode: otpCode,
          phone: phone,
          accountType: 'WORKER',
        ),
      );
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Đăng ký tài khoản thất bại.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Đăng ký tài khoản thất bại.'));
    }
  }

  Future<LoginResponseModel> signInWithGoogle() async {
    try {
      // 1. Dọn dẹp phiên xác thực Supabase cũ nếu còn sót lại
      if (Supabase.instance.client.auth.currentSession != null) {
        try {
          await Supabase.instance.client.auth.signOut();
        } catch (_) {}
      }

      // 2. Khởi tạo Native Google Sign-In qua Google Play Services
      final googleSignIn = GoogleSignIn(
        serverClientId: ApiConstants.googleWebClientId,
        scopes: ['email', 'profile'],
      );

      // Đăng xuất Google phiên trước để người dùng có thể chọn tài khoản khác
      try {
        await googleSignIn.signOut();
      } catch (_) {}

      final googleUser = await googleSignIn.signIn();
      if (googleUser == null) {
        throw Exception('Bạn đã hủy đăng nhập Google.');
      }

      final googleAuth = await googleUser.authentication;
      final idToken = googleAuth.idToken;
      final accessToken = googleAuth.accessToken;

      if (idToken == null || idToken.isEmpty) {
        throw Exception('Không nhận được ID Token từ Google. Vui lòng kiểm tra lại Google Play Services.');
      }

      // 3. Đăng nhập Supabase trực tiếp bằng ID Token (Native, không mở Web Browser)
      final authResponse = await Supabase.instance.client.auth.signInWithIdToken(
        provider: OAuthProvider.google,
        idToken: idToken,
        accessToken: accessToken,
      );

      final session = authResponse.session;
      if (session == null || session.accessToken.isEmpty) {
        throw Exception('Không nhận được phiên xác thực từ Google ID Token.');
      }

      // 4. Đồng bộ user sang CANi Backend API với targetRole: WORKER
      final response = await _api.syncGoogleAuth(session.accessToken, 'WORKER');

      // 5. Kiểm tra vai trò: App di động dành riêng cho Nhân sự
      await _ensureWorkerRoleOrThrow(response.user);

      // 6. Lưu trữ token & cached worker profile
      final authenticatedUser = response.user.copyWith(authProvider: 'google');
      AuthInterceptor.inMemoryToken = response.token;
      await _storage.write(key: _tokenKey, value: response.token);
      await _storage.write(key: _authProviderKey, value: 'google');
      if (response.refreshToken != null) {
        await _storage.write(key: _refreshTokenKey, value: response.refreshToken);
      }
      await WorkerSessionCache(_storage).saveCachedUser(authenticatedUser);

      return response.copyWith(user: authenticatedUser);
    } on DioException catch (e) {
      _handleLockedLogin(e);
      throw Exception(AppErrorFormatter.format(e, fallback: 'Đồng bộ tài khoản Google với hệ thống CANi thất bại.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Đăng nhập Google thất bại. Vui lòng thử lại.'));
    }
  }

  Future<bool> hasStoredToken() async {
    try {
      final token = await _storage.read(key: _tokenKey);
      return token != null && token.isNotEmpty;
    } catch (_) {
      return false;
    }
  }

  /// Đọc nhanh hồ sơ đã lưu cục bộ khi còn token hợp lệ để không kẹt màn hình chờ lúc khởi động.
  Future<UserDto?> readCachedUser() async {
    try {
      final token = await _storage.read(key: _tokenKey);
      if (token == null || token.isEmpty) return null;
      final cached = await WorkerSessionCache(_storage).readCachedUser();
      if (cached == null || !_isWorkerRole(cached.role)) return null;
      final authProvider = await _storage.read(key: _authProviderKey);
      return cached.copyWith(authProvider: cached.authProvider ?? authProvider);
    } catch (_) {
      return null;
    }
  }

  Future<UserDto?> getSavedUser() async {
    try {
      final token = await _storage.read(key: _tokenKey);
      if (token == null || token.isEmpty) return null;
      final authProvider = await _storage.read(key: _authProviderKey);
      final user = await _api.getMe();
      if (!_isWorkerRole(user.role)) {
        await clearSession();
        return null;
      }
      final hydratedUser = user.copyWith(authProvider: authProvider);
      await WorkerSessionCache(_storage).saveCachedUser(hydratedUser);
      return hydratedUser;
    } on DioException catch (e) {
      final status = e.response?.statusCode;
      if (status == 401 || status == 403) {
        await clearSession();
      }
      return null;
    } catch (_) {
      return null;
    }
  }

  Future<UserDto> updateBasicProfile({
    required String fullName,
    required String phone,
  }) async {
    try {
      return await _api.updateBasicProfile(fullName: fullName, phone: phone);
    } on DioException catch (e) {
      final message = (e.response?.data is Map)
          ? (e.response?.data as Map)['message']?.toString()
          : null;
      throw Exception(message ?? 'Không thể cập nhật thông tin tài khoản. Vui lòng thử lại.');
    }
  }

  Future<void> logout() async {
    try {
      await Supabase.instance.client.auth.signOut();
    } catch (_) {}
    await clearSession();
  }

  Future<void> clearSession() async {
    AuthInterceptor.inMemoryToken = null;
    final cache = WorkerSessionCache(_storage);
    final cachedUser = await cache.readCachedUser();
    await Future.wait([
      _storage.delete(key: _tokenKey),
      _storage.delete(key: _refreshTokenKey),
      _storage.delete(key: _authProviderKey),
      _storage.delete(key: 'cani_worker_bank_code'),
      _storage.delete(key: 'cani_worker_bank_account'),
      _storage.delete(key: 'cani_worker_bank_owner'),
      cache.clearUserSnapshots(cachedUser?.id),
    ]);
  }

  Future<AccountLockInfoModel> getAccountLockInfo(String email) async {
    try {
      return await _api.getAccountLockInfo(email);
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tra cứu trạng thái tài khoản.'));
    }
  }

  Future<AccountAppealModel?> getAccountAppealStatus(String email) async {
    try {
      return await _api.getAccountAppealStatus(email);
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tra cứu đơn giải trình.'));
    }
  }

  Future<String> uploadAppealEvidence(String filePath, String fileName) async {
    try {
      return await _api.uploadAppealEvidence(filePath, fileName);
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải tài liệu minh chứng.'));
    }
  }

  Future<AccountAppealModel> submitAccountAppeal({
    required String email,
    required String reasonCategory,
    required String appealContent,
    String? attachmentUrls,
  }) async {
    try {
      return await _api.submitAccountAppeal(
        email: email,
        reasonCategory: reasonCategory,
        appealContent: appealContent,
        attachmentUrls: attachmentUrls,
      );
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể gửi đơn giải trình.'));
    }
  }

  Future<String> uploadWorkerAvatar(List<int> bytes, String fileName) async {
    try {
      return await _api.uploadWorkerAvatar(bytes, fileName);
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải lên ảnh đại diện.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải lên ảnh đại diện.'));
    }
  }

  Future<void> removeWorkerAvatar() async {
    try {
      await _api.removeWorkerAvatar();
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể xóa ảnh đại diện.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể xóa ảnh đại diện.'));
    }
  }
}
