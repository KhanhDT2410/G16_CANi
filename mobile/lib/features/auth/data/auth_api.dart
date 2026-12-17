import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/features/auth/models/account_appeal_model.dart';
import 'package:cani/features/auth/models/auth_request.dart';
import 'package:cani/features/auth/models/user_dto.dart';

final authApiProvider = Provider<AuthApi>((ref) {
  final dio = ref.watch(dioProvider);
  return AuthApi(dio);
});

/// API service communicating with CANi backend auth endpoints.
class AuthApi {
  const AuthApi(this._dio);

  final Dio _dio;

  Future<LoginResponseModel> login(LoginRequestModel request) async {
    final response = await _dio.post<Map<String, Object?>>(
      '/auth/login',
      data: request.toJson(),
    );
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return LoginResponseModel.fromJson(data);
  }

  Future<void> sendOtp(String email, [String otpType = 'REGISTER']) async {
    await _dio.post<void>(
      '/auth/send-otp',
      data: {'email': email, 'otpType': otpType},
    );
  }

  Future<void> verifyResetPasswordOtp(String email, String otp) async {
    await _dio.post<void>(
      '/auth/verify-reset-password-otp',
      data: {'email': email, 'token': otp},
    );
  }

  Future<void> confirmResetPassword({
    required String email,
    required String otp,
    required String newPassword,
  }) async {
    await _dio.post<void>(
      '/auth/confirm-reset-password',
      data: {
        'email': email,
        'otp': otp,
        'newPassword': newPassword,
      },
    );
  }

  Future<LoginResponseModel> syncGoogleAuth(
    String supabaseAccessToken, [
    String targetRole = 'WORKER',
  ]) async {
    final response = await _dio.post<Map<String, Object?>>(
      '/auth/google',
      data: {
        'supabaseAccessToken': supabaseAccessToken,
        'targetRole': targetRole,
      },
    );
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return LoginResponseModel.fromJson(data);
  }

  Future<UserDto> register(RegisterRequestModel request) async {
    final response = await _dio.post<Map<String, Object?>>(
      '/auth/register',
      data: request.toJson(),
    );
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return UserDto.fromJson(data);
  }

  Future<UserDto> getMe() async {
    final response = await _dio.get<Map<String, Object?>>('/auth/me');
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return UserDto.fromJson(data);
  }

  Future<UserDto> updateBasicProfile({
    required String fullName,
    required String phone,
  }) async {
    final response = await _dio.put<Map<String, Object?>>(
      '/auth/me',
      data: {
        'fullName': fullName.trim(),
        'phone': phone.trim(),
      },
    );
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return UserDto.fromJson(data);
  }

  Future<AccountLockInfoModel> getAccountLockInfo(String email) async {
    final response = await _dio.get<Map<String, Object?>>(
      '/v1/public/account-appeals/lock-info',
      queryParameters: {'email': email.trim().toLowerCase()},
    );
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return AccountLockInfoModel.fromJson(data);
  }

  Future<AccountAppealModel?> getAccountAppealStatus(String email) async {
    final response = await _dio.get<Map<String, Object?>>(
      '/v1/public/account-appeals/status',
      queryParameters: {'email': email.trim().toLowerCase()},
    );
    final data = response.data?['data'];
    if (data is Map<String, Object?>) {
      return AccountAppealModel.fromJson(data);
    }
    return null;
  }

  Future<String> uploadAppealEvidence(String filePath, String fileName) async {
    final formData = FormData.fromMap({
      'file': await MultipartFile.fromFile(filePath, filename: fileName),
    });
    final response = await _dio.post<Map<String, Object?>>(
      '/v1/public/account-appeals/upload',
      data: formData,
    );
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return data['url']?.toString() ?? '';
  }

  Future<AccountAppealModel> submitAccountAppeal({
    required String email,
    required String reasonCategory,
    required String appealContent,
    String? attachmentUrls,
  }) async {
    final response = await _dio.post<Map<String, Object?>>(
      '/v1/public/account-appeals/submit',
      data: {
        'email': email.trim().toLowerCase(),
        'reasonCategory': reasonCategory,
        'appealContent': appealContent.trim(),
        'attachmentUrls': attachmentUrls,
      },
    );
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return AccountAppealModel.fromJson(data);
  }

  Future<String> uploadWorkerAvatar(List<int> bytes, String fileName) async {
    final formData = FormData.fromMap({
      'file': MultipartFile.fromBytes(bytes, filename: fileName),
    });
    final response = await _dio.post<Map<String, Object?>>(
      '/v1/workers/me/avatar',
      data: formData,
    );
    final data = (response.data?['data'] as Map<String, Object?>?) ?? <String, Object?>{};
    return data['avatarUrl']?.toString() ?? '';
  }

  Future<void> removeWorkerAvatar() async {
    await _dio.delete<void>('/v1/workers/me/avatar');
  }
}
