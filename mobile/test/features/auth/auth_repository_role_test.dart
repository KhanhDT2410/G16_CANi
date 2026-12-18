import 'package:cani/core/network/auth_interceptor.dart';
import 'package:cani/core/network/dio_client.dart';
import 'package:cani/features/auth/data/auth_api.dart';
import 'package:cani/features/auth/data/auth_repository.dart';
import 'package:cani/features/auth/models/account_appeal_model.dart';
import 'package:cani/features/auth/models/auth_request.dart';
import 'package:cani/features/auth/models/user_dto.dart';
import 'package:cani/features/auth/screens/account_appeal_screen.dart';
import 'package:cani/features/auth/screens/login_screen.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakeAuthApi extends AuthApi {
  _FakeAuthApi(this._loginUser, this._meUser, {this.lockedStatus}) : super(Dio());

  final UserDto _loginUser;
  final UserDto _meUser;
  final String? lockedStatus;

  @override
  Future<LoginResponseModel> login(LoginRequestModel request) async {
    if (lockedStatus != null) {
      final options = RequestOptions(path: '/auth/login');
      throw DioException.badResponse(
        statusCode: 403,
        requestOptions: options,
        response: Response<Map<String, Object?>>(
          requestOptions: options,
          statusCode: 403,
          data: {
            'data': <String, Object?>{
              'code': 'ACCOUNT_LOCKED',
              'email': request.email,
              'role': _loginUser.role,
              'status': lockedStatus,
              'lockReason': 'Lý do kiểm thử',
            },
          },
        ),
      );
    }
    return LoginResponseModel(
      token: 'jwt-token',
      refreshToken: 'refresh-token',
      expiresIn: 3600,
      user: _loginUser,
    );
  }

  @override
  Future<UserDto> getMe() async => _meUser;

  @override
  Future<AccountLockInfoModel> getAccountLockInfo(String email) async => AccountLockInfoModel(
        found: true,
        isLocked: true,
        status: lockedStatus!,
        lockReason: 'Lý do kiểm thử',
      );

  @override
  Future<AccountAppealModel?> getAccountAppealStatus(String email) async => null;
}

class _InMemorySecureStorage extends FlutterSecureStorage {
  _InMemorySecureStorage();

  final Map<String, String> data = <String, String>{};

  @override
  Future<void> write({
    required String key,
    required String? value,
    AppleOptions? iOptions,
    AndroidOptions? aOptions,
    LinuxOptions? lOptions,
    WebOptions? webOptions,
    AppleOptions? mOptions,
    WindowsOptions? wOptions,
  }) async {
    if (value == null) {
      data.remove(key);
    } else {
      data[key] = value;
    }
  }

  @override
  Future<String?> read({
    required String key,
    AppleOptions? iOptions,
    AndroidOptions? aOptions,
    LinuxOptions? lOptions,
    WebOptions? webOptions,
    AppleOptions? mOptions,
    WindowsOptions? wOptions,
  }) async {
    return data[key];
  }

  @override
  Future<void> delete({
    required String key,
    AppleOptions? iOptions,
    AndroidOptions? aOptions,
    LinuxOptions? lOptions,
    WebOptions? webOptions,
    AppleOptions? mOptions,
    WindowsOptions? wOptions,
  }) async {
    data.remove(key);
  }
}

UserDto _buildUser(String role) => UserDto(
      id: 'user-$role',
      email: '${role.toLowerCase()}@cani.vn',
      fullName: 'Test $role',
      role: role,
      status: 'ACTIVE',
    );

void main() {
  tearDown(() {
    AuthInterceptor.inMemoryToken = null;
  });

  group('AuthRepository Mobile Worker Role Enforcement', () {
    for (final (role, message) in const [
      ('ADMIN', 'Email hoặc mật khẩu không chính xác'),
      ('EVENT_ORGANIZER', 'Tài khoản Ban tổ chức (EO) vui lòng đăng nhập trên website CANi.'),
      ('CUSTOMER_CARE', 'Thông tin đăng nhập không hợp lệ.'),
    ]) {
      test('blocks $role password login on Mobile Worker App and clears token', () async {
        final storage = _InMemorySecureStorage();
        storage.data['cani_token'] = 'stale-token';
        AuthInterceptor.inMemoryToken = 'stale-token';

        final user = _buildUser(role);
        final repo = AuthRepository(_FakeAuthApi(user, user), storage);

        await expectLater(
          () => repo.login(user.email, 'Password123!'),
          throwsA(isA<Exception>().having((e) => e.toString(), 'message', 'Exception: $message')),
        );

        expect(AuthInterceptor.inMemoryToken, isNull);
        expect(storage.data['cani_token'], isNull);
      });
    }

    for (final (role, status, message) in const [
      ('ADMIN', 'LOCKED', 'Email hoặc mật khẩu không chính xác'),
      ('WORKER', 'LOCKED', 'Tài khoản của bạn đã bị khóa.'),
      ('EVENT_ORGANIZER', 'SUSPENDED', 'Tài khoản của bạn đang bị tạm ngưng hoạt động.'),
    ]) {
      testWidgets('shows the correct notice and route for $status $role', (tester) async {
        final user = _buildUser(role);
        final storage = _InMemorySecureStorage();
        final repo = AuthRepository(_FakeAuthApi(user, user, lockedStatus: status), storage);
        await tester.pumpWidget(ProviderScope(
          overrides: [authRepositoryProvider.overrideWithValue(repo), dioProvider.overrideWithValue(Dio())],
          child: const MaterialApp(home: LoginScreen()),
        ));
        await tester.pumpAndSettle();
        await tester.enterText(find.byType(TextFormField).at(0), user.email);
        await tester.enterText(find.byType(TextFormField).at(1), 'Password123!');
        final submit = find.text('Đăng Nhập');
        await tester.ensureVisible(submit);
        await tester.tap(submit);
        await tester.pumpAndSettle();

        expect(find.textContaining(message), findsOneWidget);
        expect(find.byType(AccountAppealScreen), role == 'ADMIN' ? findsNothing : findsOneWidget);
        if (role == 'EVENT_ORGANIZER') {
          expect(find.textContaining('vui lòng đăng nhập trên website CANi'), findsOneWidget);
        }
        expect(storage.data['cani_token'], isNull);
      });
    }

    test('allows WORKER password login and stores tokens', () async {
      final storage = _InMemorySecureStorage();
      final worker = _buildUser('WORKER');
      final repo = AuthRepository(_FakeAuthApi(worker, worker), storage);

      final res = await repo.login('worker@cani.vn', 'Password123!');

      expect(res.user.role, 'WORKER');
      expect(AuthInterceptor.inMemoryToken, 'jwt-token');
      expect(storage.data['cani_token'], 'jwt-token');
    });

    test('getSavedUser clears stale ADMIN session and returns null', () async {
      final storage = _InMemorySecureStorage();
      storage.data['cani_token'] = 'old-admin-token';
      AuthInterceptor.inMemoryToken = 'old-admin-token';

      final admin = _buildUser('ADMIN');
      final repo = AuthRepository(_FakeAuthApi(admin, admin), storage);

      final restored = await repo.getSavedUser();

      expect(restored, isNull);
      expect(AuthInterceptor.inMemoryToken, isNull);
      expect(storage.data['cani_token'], isNull);
    });
  });
}
