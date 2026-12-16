import 'package:cani/core/network/auth_interceptor.dart';
import 'package:cani/features/auth/data/auth_api.dart';
import 'package:cani/features/auth/data/auth_repository.dart';
import 'package:cani/features/auth/models/auth_request.dart';
import 'package:cani/features/auth/models/user_dto.dart';
import 'package:dio/dio.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakeAuthApi extends AuthApi {
  _FakeAuthApi(this._loginUser, this._meUser) : super(Dio());

  final UserDto _loginUser;
  final UserDto _meUser;

  @override
  Future<LoginResponseModel> login(LoginRequestModel request) async {
    return LoginResponseModel(
      token: 'jwt-token',
      refreshToken: 'refresh-token',
      expiresIn: 3600,
      user: _loginUser,
    );
  }

  @override
  Future<UserDto> getMe() async => _meUser;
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
    for (final blocked in const [
      ('ADMIN', 'Quản trị viên'),
      ('EVENT_ORGANIZER', 'Ban tổ chức'),
      ('CUSTOMER_CARE', 'Chăm sóc khách hàng'),
    ]) {
      test('blocks ${blocked.$1} password login on Mobile Worker App and clears token', () async {
        final storage = _InMemorySecureStorage();
        storage.data['cani_token'] = 'stale-token';
        AuthInterceptor.inMemoryToken = 'stale-token';

        final repo = AuthRepository(_FakeAuthApi(_buildUser(blocked.$1), _buildUser(blocked.$1)), storage);

        await expectLater(
          () => repo.login('${blocked.$1.toLowerCase()}@cani.vn', 'Password123!'),
          throwsA(
            predicate((e) {
              final msg = e.toString();
              return msg.contains('Thông tin đăng nhập không hợp lệ.') &&
                  !msg.contains(blocked.$2) &&
                  !msg.contains(blocked.$1) &&
                  !msg.contains('Cổng Web');
            }),
          ),
        );

        expect(AuthInterceptor.inMemoryToken, isNull);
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
