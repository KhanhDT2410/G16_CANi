import 'package:cani/app/app.dart';
import 'package:cani/core/network/dio_client.dart';
import 'package:cani/features/auth/data/auth_repository.dart';
import 'package:cani/features/auth/models/auth_request.dart';
import 'package:cani/features/auth/models/user_dto.dart';
import 'package:cani/features/auth/screens/google_worker_onboarding.dart';
import 'package:cani/features/ekyc/screens/ekyc_verification_screen.dart';
import 'package:cani/features/skill_verification/screens/worker_settings_screen.dart';
import 'package:cani/shared/widgets/bottom_nav_bar.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';

const _newWorker = UserDto(
  id: 'worker-google',
  email: 'worker@example.test',
  fullName: 'worker@example.test',
  role: 'WORKER',
  status: 'ACTIVE',
  authProvider: 'google',
);

class _GoogleAuthRepository implements AuthRepository {
  @override
  Future<UserDto?> getSavedUser() async => null;

  @override
  Future<LoginResponseModel> signInWithGoogle() async =>
      const LoginResponseModel(token: 'test', user: _newWorker);

  @override
  Future<UserDto> updateBasicProfile({
    required String fullName,
    required String phone,
  }) async => _newWorker.copyWith(fullName: fullName, phone: phone);

  @override
  Never noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

Dio _testDio({String? ekycStatus}) => Dio()
  ..interceptors.add(
    InterceptorsWrapper(
      onRequest: (options, handler) {
        final Object? data = switch (options.path) {
          '/v1/workers/ekyc/status' when ekycStatus != null => {
            'status': ekycStatus,
          },
          '/v1/notifications' || '/v1/workers/availability' => <Object>[],
          _ => null,
        };
        handler.resolve(
          Response(
            requestOptions: options,
            statusCode: 200,
            data: {'data': data},
          ),
        );
      },
    ),
  );

void main() {
  setUp(() {
    FlutterSecureStorage.setMockInitialValues({
      'cani_terms_accepted_worker-google': 'true',
    });
  });

  for (final (entry, button) in [
    ('Đăng nhập', 'Đăng nhập với Google'),
    ('Đăng ký ngay', 'Đăng ký nhanh với Google'),
  ]) {
    testWidgets('$entry bằng Google mở bổ sung hồ sơ rồi tới eKYC', (
      tester,
    ) async {
      final dio = _testDio();
      addTearDown(dio.close);
      await tester.pumpWidget(
        ProviderScope(
          overrides: [
            authRepositoryProvider.overrideWithValue(_GoogleAuthRepository()),
            dioProvider.overrideWithValue(dio),
          ],
          child: const CaniApp(),
        ),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text(entry));
      await tester.pumpAndSettle();
      final google = find.text(button);
      await tester.ensureVisible(google);
      await tester.tap(google);
      await tester.pumpAndSettle();

      expect(find.text('Bổ Sung Thông Tin'), findsOneWidget);
      expect(find.byType(BottomNavBar), findsNothing);
      final fields = find.byType(TextFormField);
      expect(
        tester.widget<TextFormField>(fields.first).controller!.text,
        isEmpty,
      );
      await tester.enterText(fields.at(0), 'Nguyễn Văn A');
      await tester.enterText(fields.at(1), '0912345678');
      final submit = find.text('Hoàn tất & Tiếp tục');
      await tester.ensureVisible(submit);
      await tester.tap(submit);
      await tester.pumpAndSettle();
      expect(find.byType(EkycVerificationScreen), findsOneWidget);
      expect(find.byType(BottomNavBar), findsNothing);
    });
  }

  testWidgets('tiếp tục từ eKYC sang cài đặt và nhớ bước khi mở lại', (
    tester,
  ) async {
    final dio = _testDio();
    addTearDown(dio.close);
    final app = ProviderScope(
      overrides: [
        authRepositoryProvider.overrideWithValue(_GoogleAuthRepository()),
        dioProvider.overrideWithValue(dio),
      ],
      child: const MaterialApp(
        home: GoogleWorkerOnboarding(
          userId: 'worker-google',
          child: Text('Trang làm việc'),
        ),
      ),
    );
    await tester.pumpWidget(app);
    await tester.pumpAndSettle();
    expect(find.byType(EkycVerificationScreen), findsOneWidget);
    await tester.tap(find.text('Hoàn thiện sau'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Để sau (Cài tiêu chí)'));
    await tester.pumpAndSettle();
    expect(find.byType(WorkerSettingsScreen), findsOneWidget);
    expect(find.text('Trang làm việc'), findsNothing);

    await tester.pumpWidget(const SizedBox.shrink());
    await tester.pumpWidget(app);
    await tester.pumpAndSettle();
    expect(find.byType(WorkerSettingsScreen), findsOneWidget);
    await tester.tap(find.text('Để sau'));
    await tester.pumpAndSettle();
    expect(find.text('Trang làm việc'), findsOneWidget);

    await tester.pumpWidget(const SizedBox.shrink());
    await tester.pumpWidget(app);
    await tester.pumpAndSettle();
    expect(find.text('Trang làm việc'), findsOneWidget);
  });

  testWidgets('tài khoản đã định danh không bị bắt xác thực lại', (
    tester,
  ) async {
    final dio = _testDio(ekycStatus: 'APPROVED');
    addTearDown(dio.close);
    await tester.pumpWidget(
      ProviderScope(
        overrides: [dioProvider.overrideWithValue(dio)],
        child: const MaterialApp(
          home: GoogleWorkerOnboarding(
            userId: 'verified-google-worker',
            child: Text('Trang làm việc'),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Trang làm việc'), findsOneWidget);
    expect(find.byType(EkycVerificationScreen), findsNothing);
  });

  testWidgets('định danh vừa được duyệt vẫn tiếp tục tới bước cài đặt', (
    tester,
  ) async {
    const storage = FlutterSecureStorage();
    await storage.write(
      key: 'cani_google_onboarding_worker-google',
      value: 'identity',
    );
    final dio = _testDio(ekycStatus: 'APPROVED');
    addTearDown(dio.close);
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          authRepositoryProvider.overrideWithValue(_GoogleAuthRepository()),
          dioProvider.overrideWithValue(dio),
        ],
        child: const MaterialApp(
          home: GoogleWorkerOnboarding(
            userId: 'worker-google',
            child: Text('Trang làm việc'),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Kết quả xác thực danh tính'), findsOneWidget);
    final continueButton = find.text('Tiếp tục: Tiêu chí & Lịch rảnh');
    await tester.ensureVisible(continueButton);
    await tester.tap(continueButton);
    await tester.pumpAndSettle();
    expect(find.byType(WorkerSettingsScreen), findsOneWidget);
    expect(find.text('Trang làm việc'), findsNothing);
  });
}
