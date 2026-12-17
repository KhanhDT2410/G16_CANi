import 'package:flutter/material.dart';

import 'auth_error_banner.dart';
import 'auth_text_field.dart';
import 'otp_pin_input_row.dart';
import 'otp_resend_countdown.dart';

class PasswordResetStep extends StatelessWidget {
  const PasswordResetStep({
    super.key,
    required this.number,
    required this.title,
    required this.icon,
    required this.actionLabel,
    required this.onContinue,
    required this.child,
    this.description,
    this.error,
    this.busy = false,
  });

  final int number;
  final String title;
  final IconData icon;
  final String actionLabel;
  final VoidCallback? onContinue;
  final Widget child;
  final String? description;
  final String? error;
  final bool busy;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(24, 12, 24, 24),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Center(
            child: DecoratedBox(
              decoration: BoxDecoration(
                color: colors.primaryContainer,
                borderRadius: BorderRadius.circular(20),
              ),
              child: Padding(
                padding: const EdgeInsets.all(18),
                child: Icon(icon, size: 32, color: colors.onPrimaryContainer),
              ),
            ),
          ),
          const SizedBox(height: 16),
          Text(
            'Bước $number/3',
            textAlign: TextAlign.center,
            style: theme.textTheme.labelLarge?.copyWith(color: colors.primary),
          ),
          const SizedBox(height: 6),
          Text(
            title,
            textAlign: TextAlign.center,
            style: theme.textTheme.headlineSmall,
          ),
          if (description != null) ...[
            const SizedBox(height: 8),
            Text(
              description!,
              textAlign: TextAlign.center,
              style: theme.textTheme.bodyMedium?.copyWith(
                color: colors.onSurfaceVariant,
              ),
            ),
          ],
          const SizedBox(height: 24),
          if (error != null) ...[
            AuthErrorBanner(errorMessage: error!),
            const SizedBox(height: 16),
          ],
          child,
          const SizedBox(height: 24),
          FilledButton(
            onPressed: busy ? null : onContinue,
            style: FilledButton.styleFrom(minimumSize: const Size(0, 52)),
            child: busy
                ? SizedBox.square(
                    dimension: 22,
                    child: CircularProgressIndicator(
                      strokeWidth: 2.5,
                      color: colors.primary,
                      semanticsLabel: 'Đang xử lý',
                    ),
                  )
                : Text(actionLabel),
          ),
        ],
      ),
    );
  }
}

class ResetEmailStep extends StatelessWidget {
  const ResetEmailStep({
    super.key,
    required this.formKey,
    required this.controller,
    required this.readOnly,
    required this.isChangePassword,
    required this.busy,
    required this.error,
    required this.onSend,
  });

  final GlobalKey<FormState> formKey;
  final TextEditingController controller;
  final bool readOnly;
  final bool isChangePassword;
  final bool busy;
  final String? error;
  final VoidCallback onSend;

  @override
  Widget build(BuildContext context) => PasswordResetStep(
    number: 1,
    title: isChangePassword ? 'Đổi mật khẩu' : 'Quên mật khẩu?',
    description: 'Mã xác thực sẽ được gửi đến email tài khoản của bạn.',
    icon: Icons.lock_reset_rounded,
    error: error,
    actionLabel: 'Gửi mã xác thực',
    busy: busy,
    onContinue: onSend,
    child: Form(
      key: formKey,
      child: AuthTextField(
        controller: controller,
        label: 'Địa chỉ email',
        hintText: 'nhansu@cani.vn',
        readOnly: readOnly || busy,
        keyboardType: TextInputType.emailAddress,
        prefixIcon: const Icon(Icons.email_outlined),
        validator: (value) {
          final email = value?.trim() ?? '';
          if (email.isEmpty) return 'Vui lòng nhập địa chỉ email';
          if (!email.contains('@') || !email.contains('.')) {
            return 'Email không đúng định dạng';
          }
          return null;
        },
      ),
    ),
  );
}

class ResetOtpStep extends StatelessWidget {
  const ResetOtpStep({
    super.key,
    required this.email,
    required this.controllers,
    required this.focusNodes,
    required this.secondsLeft,
    required this.busy,
    required this.resending,
    required this.error,
    required this.onVerify,
    required this.onResend,
  });

  final String email;
  final List<TextEditingController> controllers;
  final List<FocusNode> focusNodes;
  final int secondsLeft;
  final bool busy;
  final bool resending;
  final String? error;
  final VoidCallback onVerify;
  final VoidCallback onResend;

  @override
  Widget build(BuildContext context) => PasswordResetStep(
    number: 2,
    title: 'Xác minh mã OTP',
    description: 'Nhập mã 6 chữ số đã gửi đến $email.',
    icon: Icons.mark_email_read_outlined,
    error: error,
    actionLabel: 'Xác minh OTP',
    busy: busy,
    onContinue: resending ? null : onVerify,
    child: Column(
      children: [
        OtpPinInputRow(
          controllers: controllers,
          focusNodes: focusNodes,
          screenWidth: MediaQuery.sizeOf(context).width,
          enabled: !busy && !resending,
        ),
        const SizedBox(height: 16),
        OtpResendCountdown(
          countdown: secondsLeft,
          isSendingOtp: resending,
          onResend: busy ? null : onResend,
        ),
      ],
    ),
  );
}
