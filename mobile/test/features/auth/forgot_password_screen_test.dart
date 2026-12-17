import 'package:cani/features/auth/data/auth_api.dart';
import 'package:cani/features/auth/screens/forgot_password_screen.dart';
import 'package:cani/features/auth/widgets/otp_pin_input_row.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  testWidgets(
    'OTP has its own screen and a server rejection blocks password entry',
    (tester) async {
      await tester.binding.setSurfaceSize(const Size(390, 760));
      addTearDown(() => tester.binding.setSurfaceSize(null));
      final requests = <RequestOptions>[];
      final dio = Dio()
        ..interceptors.add(
          InterceptorsWrapper(
            onRequest: (options, handler) {
              requests.add(options);
              if (options.path == '/auth/verify-reset-password-otp' &&
                  (options.data as Map<String, String>)['token'] == '000000') {
                handler.reject(
                  DioException(
                    requestOptions: options,
                    type: DioExceptionType.badResponse,
                    response: Response(
                      requestOptions: options,
                      statusCode: 400,
                      data: {'message': 'Mã xác thực OTP không chính xác.'},
                    ),
                  ),
                );
                return;
              }
              handler.resolve(
                Response(requestOptions: options, statusCode: 200),
              );
            },
          ),
        );
      addTearDown(dio.close);

      await tester.pumpWidget(
        ProviderScope(
          overrides: [authApiProvider.overrideWithValue(AuthApi(dio))],
          child: MaterialApp(
            home: Builder(
              builder: (context) => Scaffold(
                body: TextButton(
                  onPressed: () => Navigator.of(context).push<String>(
                    MaterialPageRoute(
                      builder: (_) => const ForgotPasswordScreen(
                        initialEmail: 'worker@cani.test',
                      ),
                    ),
                  ),
                  child: const Text('Mở quên mật khẩu'),
                ),
              ),
            ),
          ),
        ),
      );
      await tester.tap(find.text('Mở quên mật khẩu'));
      await tester.pumpAndSettle();
      expect(find.text('Bước 1/3'), findsOneWidget);
      await tester.tap(find.text('Gửi mã xác thực'));
      await tester.pumpAndSettle();
      expect(find.text('Bước 2/3'), findsOneWidget);
      expect(find.text('Mật khẩu mới'), findsNothing);

      Future<void> enterCode(String otp) async {
        final fields = find.descendant(
          of: find.byType(OtpPinInputRow),
          matching: find.byType(TextFormField),
        );
        for (var index = 0; index < otp.length; index++) {
          await tester.enterText(fields.at(index), otp[index]);
        }
        await tester.tap(find.text('Xác minh OTP'));
        await tester.pumpAndSettle();
      }

      await enterCode('000000');
      expect(find.textContaining('OTP không chính xác'), findsOneWidget);
      expect(find.text('Bước 2/3'), findsOneWidget);
      expect(find.text('Mật khẩu mới'), findsNothing);

      await enterCode('123456');
      expect(find.text('Bước 3/3'), findsOneWidget);
      expect(find.byType(OtpPinInputRow), findsNothing);
      expect(requests.map((request) => request.path), [
        '/auth/send-otp',
        '/auth/verify-reset-password-otp',
        '/auth/verify-reset-password-otp',
      ]);

      await tester.binding.handlePopRoute();
      await tester.pumpAndSettle();
      expect(find.text('Bước 2/3'), findsOneWidget);
      expect(find.text('Mật khẩu mới'), findsNothing);
      await tester.tap(find.text('Xác minh OTP'));
      await tester.pumpAndSettle();
      expect(find.text('Bước 3/3'), findsOneWidget);
      expect(requests.last.path, '/auth/verify-reset-password-otp');

      const password = 'NewPassword1!';
      await tester.enterText(find.byType(TextFormField).at(0), password);
      await tester.enterText(find.byType(TextFormField).at(1), password);
      final submit = find.text('Đổi mật khẩu và về đăng nhập');
      await tester.ensureVisible(submit);
      await tester.tap(submit);
      await tester.pumpAndSettle();
      expect(requests.last.path, '/auth/confirm-reset-password');
      expect(requests.last.data, {
        'email': 'worker@cani.test',
        'otp': '123456',
        'newPassword': password,
      });
      expect(find.text('Mở quên mật khẩu'), findsOneWidget);
    },
  );
}
