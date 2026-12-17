import 'package:flutter/material.dart';

import 'auth_text_field.dart';
import 'password_reset_step.dart';
import 'password_strength_checklist.dart';

class ResetPasswordForm extends StatefulWidget {
  const ResetPasswordForm({
    super.key,
    required this.isChangePassword,
    required this.busy,
    required this.onSubmit,
    this.error,
  });

  final bool isChangePassword;
  final bool busy;
  final ValueChanged<String> onSubmit;
  final String? error;

  @override
  State<ResetPasswordForm> createState() => _ResetPasswordFormState();
}

class _ResetPasswordFormState extends State<ResetPasswordForm> {
  final _form = GlobalKey<FormState>();
  final _password = TextEditingController();
  final _confirmation = TextEditingController();

  @override
  void dispose() {
    _password.dispose();
    _confirmation.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final checklist = PasswordStrengthChecklist(password: _password.text);
    return PasswordResetStep(
      number: 3,
      title: 'Thiết lập mật khẩu mới',
      icon: Icons.lock_outline,
      error: widget.error,
      busy: widget.busy,
      actionLabel: widget.isChangePassword
          ? 'Xác nhận đổi mật khẩu'
          : 'Đổi mật khẩu và về đăng nhập',
      onContinue: () {
        if (_form.currentState?.validate() ?? false) {
          widget.onSubmit(_password.text);
        }
      },
      child: Form(
        key: _form,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            _ResetPasswordField(
              controller: _password,
              label: 'Mật khẩu mới',
              hint: 'Tối thiểu 8 ký tự',
              readOnly: widget.busy,
              onChanged: (_) => setState(() {}),
              validator: (value) {
                if (value == null || value.isEmpty) {
                  return 'Vui lòng nhập mật khẩu mới';
                }
                if (!checklist.isStrongEnough) {
                  return 'Mật khẩu chưa đạt các yêu cầu bên dưới';
                }
                return null;
              },
            ),
            const SizedBox(height: 12),
            checklist,
            const SizedBox(height: 16),
            _ResetPasswordField(
              controller: _confirmation,
              label: 'Xác nhận mật khẩu mới',
              hint: 'Nhập lại mật khẩu mới',
              readOnly: widget.busy,
              validator: (value) {
                if (value == null || value.isEmpty) {
                  return 'Vui lòng xác nhận mật khẩu';
                }
                if (value != _password.text) {
                  return 'Mật khẩu xác nhận không khớp';
                }
                return null;
              },
            ),
          ],
        ),
      ),
    );
  }
}

class _ResetPasswordField extends StatefulWidget {
  const _ResetPasswordField({
    required this.controller,
    required this.label,
    required this.hint,
    required this.readOnly,
    required this.validator,
    this.onChanged,
  });

  final TextEditingController controller;
  final String label;
  final String hint;
  final bool readOnly;
  final FormFieldValidator<String> validator;
  final ValueChanged<String>? onChanged;

  @override
  State<_ResetPasswordField> createState() => _ResetPasswordFieldState();
}

class _ResetPasswordFieldState extends State<_ResetPasswordField> {
  bool _obscure = true;

  @override
  Widget build(BuildContext context) => AuthTextField(
    controller: widget.controller,
    label: widget.label,
    hintText: widget.hint,
    obscureText: _obscure,
    readOnly: widget.readOnly,
    prefixIcon: const Icon(Icons.lock_outline),
    suffixIcon: IconButton(
      tooltip: _obscure ? 'Hiện mật khẩu' : 'Ẩn mật khẩu',
      onPressed: () => setState(() => _obscure = !_obscure),
      icon: Icon(
        _obscure ? Icons.visibility_outlined : Icons.visibility_off_outlined,
      ),
    ),
    onChanged: widget.onChanged,
    validator: widget.validator,
  );
}
