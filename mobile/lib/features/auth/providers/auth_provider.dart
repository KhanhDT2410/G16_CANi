import 'dart:async';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/core/notifications/fcm_service.dart';
import 'package:cani/core/storage/worker_session_cache.dart';
import 'package:cani/features/auth/data/auth_repository.dart';
import 'package:cani/features/auth/models/user_dto.dart';
import 'package:cani/features/auth/widgets/terms_of_service_dialog.dart';

class AuthState {
  const AuthState({
    this.isLoading = false,
    this.user,
    this.errorMessage,
    this.lockedAccountEmail,
  });

  final bool isLoading;
  final UserDto? user;
  final String? errorMessage;
  final String? lockedAccountEmail;

  bool get isAuthenticated => user != null;

  AuthState copyWith({
    bool? isLoading,
    UserDto? user,
    String? errorMessage,
    String? lockedAccountEmail,
  }) {
    return AuthState(
      isLoading: isLoading ?? this.isLoading,
      user: user ?? this.user,
      errorMessage: errorMessage,
      lockedAccountEmail: lockedAccountEmail,
    );
  }
}

final authStateProvider = StateNotifierProvider<AuthNotifier, AuthState>((ref) {
  final repository = ref.watch(authRepositoryProvider);
  final dio = ref.watch(dioProvider);
  final cache = ref.watch(workerSessionCacheProvider);
  return AuthNotifier(repository, dio, cache: cache);
});

class AuthNotifier extends StateNotifier<AuthState> {
  AuthNotifier(this._repository, this._dio, {WorkerSessionCache? cache})
      : _cache = cache ?? const WorkerSessionCache(),
        super(const AuthState()) {
    checkAuthStatus();
  }

  final AuthRepository _repository;
  final Dio _dio;
  final WorkerSessionCache _cache;

  Future<void> checkAuthStatus() async {
    UserDto? cachedUser;
    try {
      cachedUser = await _repository.readCachedUser();
    } catch (_) {
      cachedUser = null;
    }

    if (cachedUser != null) {
      // Khôi phục tức thì phiên làm việc gần nhất mà không kẹt màn hình chờ
      state = state.copyWith(isLoading: false, user: cachedUser);
      FcmService.syncTokenWithBackend(_dio, explicitUserId: cachedUser.id);
    } else {
      state = state.copyWith(isLoading: true, errorMessage: null);
    }

    try {
      final freshUser = await _repository.getSavedUser();
      if (freshUser != null) {
        state = state.copyWith(isLoading: false, user: freshUser);
        if (cachedUser?.id != freshUser.id) {
          FcmService.syncTokenWithBackend(_dio, explicitUserId: freshUser.id);
        }
        return;
      }

      bool tokenStillPresent = false;
      if (cachedUser != null) {
        try {
          tokenStillPresent = await _repository.hasStoredToken();
        } catch (_) {
          tokenStillPresent = false;
        }
      }

      if (tokenStillPresent && cachedUser != null) {
        // Mất mạng tạm thời lúc khởi động: giữ nguyên phiên cache thay vì đá ra màn Intro
        state = state.copyWith(isLoading: false, user: cachedUser);
      } else {
        state = const AuthState(isLoading: false, user: null);
      }
    } catch (_) {
      if (cachedUser == null) {
        state = const AuthState(isLoading: false, user: null);
      }
    }
  }

  Future<bool> login(String email, String password) async {
    state = state.copyWith(isLoading: true, errorMessage: null);
    try {
      final response = await _repository.login(email, password);
      state = state.copyWith(isLoading: false, user: response.user);
      FcmService.syncTokenWithBackend(_dio, explicitUserId: response.user.id);
      return true;
    } on AccountLockedAuthException catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.message,
        lockedAccountEmail: e.email,
      );
      return false;
    } catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.toString().replaceFirst('Exception: ', ''),
      );
      return false;
    }
  }

  Future<bool> sendOtp(String email) async {
    state = state.copyWith(isLoading: true, errorMessage: null);
    try {
      await _repository.sendOtp(email);
      state = state.copyWith(isLoading: false);
      return true;
    } on AccountLockedAuthException catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.message,
        lockedAccountEmail: e.email,
      );
      return false;
    } catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.toString().replaceFirst('Exception: ', ''),
      );
      return false;
    }
  }

  Future<bool> loginWithGoogle({bool termsAccepted = false}) async {
    state = state.copyWith(isLoading: true, errorMessage: null);
    try {
      final response = await _repository.signInWithGoogle();
      if (termsAccepted) {
        await TermsOfServiceDialog.markAccepted(response.user.id);
      }
      state = state.copyWith(isLoading: false, user: response.user);
      FcmService.syncTokenWithBackend(_dio, explicitUserId: response.user.id);
      return true;
    } on AccountLockedAuthException catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.message,
        lockedAccountEmail: e.email,
      );
      return false;
    } catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.toString().replaceFirst('Exception: ', ''),
      );
      return false;
    }
  }

  Future<bool> register({
    required String email,
    required String password,
    required String fullName,
    required String otpCode,
    String? phone,
  }) async {
    state = state.copyWith(isLoading: true, errorMessage: null);
    try {
      final user = await _repository.registerWorker(
        email: email,
        password: password,
        fullName: fullName,
        otpCode: otpCode,
        phone: phone,
      );
      // Người dùng đã đồng ý điều khoản ở bước 1, lưu trạng thái để tránh popup đè lên các bước tiếp theo
      await TermsOfServiceDialog.markAccepted(user.id);
      state = state.copyWith(isLoading: false);
      return true;
    } on AccountLockedAuthException catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.message,
        lockedAccountEmail: e.email,
      );
      return false;
    } catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.toString().replaceFirst('Exception: ', ''),
      );
      return false;
    }
  }

  Future<bool> updateBasicProfile({
    required String fullName,
    required String phone,
  }) async {
    state = state.copyWith(isLoading: true, errorMessage: null);
    try {
      final updatedUser = await _repository.updateBasicProfile(
        fullName: fullName,
        phone: phone,
      );
      final currentProvider = state.user?.authProvider;
      final hydratedUser = updatedUser.copyWith(
        authProvider: currentProvider ?? updatedUser.authProvider,
      );
      state = state.copyWith(
        isLoading: false,
        user: hydratedUser,
      );
      unawaited(_cache.saveCachedUser(hydratedUser));
      return true;
    } on AccountLockedAuthException catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.message,
        lockedAccountEmail: e.email,
      );
      return false;
    } catch (e) {
      state = state.copyWith(
        isLoading: false,
        errorMessage: e.toString().replaceFirst('Exception: ', ''),
      );
      return false;
    }
  }

  Future<String?> uploadAvatar(List<int> bytes, String fileName) async {
    state = state.copyWith(errorMessage: null);
    try {
      final url = await _repository.uploadWorkerAvatar(bytes, fileName);
      if (url.isNotEmpty && state.user != null) {
        final nextUser = state.user!.copyWith(avatarUrl: url);
        state = state.copyWith(user: nextUser);
        unawaited(_cache.saveCachedUser(nextUser));
      }
      return url;
    } catch (e) {
      state = state.copyWith(
        errorMessage: e.toString().replaceFirst('Exception: ', ''),
      );
      return null;
    }
  }

  Future<bool> removeAvatar() async {
    state = state.copyWith(errorMessage: null);
    try {
      await _repository.removeWorkerAvatar();
      if (state.user != null) {
        final nextUser = state.user!.copyWith(clearAvatarUrl: true);
        state = state.copyWith(user: nextUser);
        unawaited(_cache.saveCachedUser(nextUser));
      }
      return true;
    } catch (e) {
      state = state.copyWith(
        errorMessage: e.toString().replaceFirst('Exception: ', ''),
      );
      return false;
    }
  }

  Future<void> logout() async {
    state = state.copyWith(isLoading: true);
    final currentUserId = state.user?.id;
    try {
      await FcmService.unregisterToken(_dio, explicitUserId: currentUserId);
    } catch (_) {}
    await _repository.logout();
    state = const AuthState();
  }

  void clearError() {
    state = state.copyWith(errorMessage: null);
  }
}
