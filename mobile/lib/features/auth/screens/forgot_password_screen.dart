import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/features/auth/data/auth_repository.dart';
import 'package:cani/features/auth/widgets/password_reset_step.dart';
import 'package:cani/features/auth/widgets/reset_password_form.dart';
import 'package:cani/shared/widgets/app_back_button.dart';
import 'package:cani/shared/widgets/cani_snackbar.dart';

enum _ResetStep { email, otp, password }

class ForgotPasswordScreen extends ConsumerStatefulWidget {
  const ForgotPasswordScreen({
    super.key,
    this.initialEmail,
    this.isChangePassword = false,
  });

  final String? initialEmail;
  final bool isChangePassword;

  @override
  ConsumerState<ForgotPasswordScreen> createState() =>
      _ForgotPasswordScreenState();
}

class _ForgotPasswordScreenState extends ConsumerState<ForgotPasswordScreen> {
  final _emailForm = GlobalKey<FormState>();
  late final _email = TextEditingController(text: widget.initialEmail);
  final _otpFields = List.generate(6, (_) => TextEditingController());
  final _otpFocus = List.generate(6, (_) => FocusNode());

  _ResetStep _step = _ResetStep.email;
  String? _sentEmail;
  String? _verifiedOtp;
  String? _error;
  bool _busy = false;
  bool _resending = false;
  int _secondsLeft = 0;
  Timer? _countdown;

  @override
  void dispose() {
    _countdown?.cancel();
    _email.dispose();
    for (final field in _otpFields) {
      field.dispose();
    }
    for (final node in _otpFocus) {
      node.dispose();
    }
    super.dispose();
  }

  void _clearOtp() {
    _verifiedOtp = null;
    for (final field in _otpFields) {
      field.clear();
    }
  }

  void _startCountdown() {
    _countdown?.cancel();
    _secondsLeft = 60;
    _countdown = Timer.periodic(const Duration(seconds: 1), (timer) {
      setState(() => _secondsLeft--);
      if (_secondsLeft == 0) timer.cancel();
    });
  }

  Future<void> _run(
    Future<void> Function() action, {
    bool resend = false,
  }) async {
    if (_busy || _resending) return;
    FocusScope.of(context).unfocus();
    setState(() {
      _busy = !resend;
      _resending = resend;
      _error = null;
    });
    try {
      await action();
    } catch (error) {
      if (mounted) {
        setState(
          () => _error = error.toString().replaceFirst('Exception: ', ''),
        );
      }
    } finally {
      if (mounted) {
        setState(() {
          _busy = false;
          _resending = false;
        });
      }
    }
  }

  Future<void> _sendCode({bool resend = false}) async {
    if (resend
        ? _secondsLeft > 0
        : !(_emailForm.currentState?.validate() ?? false)) {
      return;
    }
    final email = resend ? _sentEmail! : _email.text.trim().toLowerCase();
    await _run(() async {
      final reuseCode = !resend && email == _sentEmail && _secondsLeft > 0;
      if (!reuseCode) {
        await ref.read(authRepositoryProvider).sendResetPasswordOtp(email);
      }
      if (!mounted) return;
      setState(() {
        _clearOtp();
        _sentEmail = email;
        _step = _ResetStep.otp;
        if (!reuseCode) _startCountdown();
      });
    }, resend: resend);
  }

  Future<void> _verifyCode() async {
    final otp = _otpFields.map((field) => field.text).join();
    if (!RegExp(r'^\d{6}$').hasMatch(otp)) {
      setState(() => _error = 'Vui lòng nhập đủ 6 chữ số mã OTP.');
      return;
    }
    await _run(() async {
      await ref
          .read(authRepositoryProvider)
          .verifyResetPasswordOtp(_sentEmail!, otp);
      if (!mounted) return;
      setState(() {
        _verifiedOtp = otp;
        _step = _ResetStep.password;
      });
    });
  }

  Future<void> _resetPassword(String password) async {
    final otp = _verifiedOtp;
    if (otp == null) return;
    await _run(() async {
      await ref
          .read(authRepositoryProvider)
          .confirmResetPassword(
            email: _sentEmail!,
            otp: otp,
            newPassword: password,
          );
      if (!mounted) return;
      CaniSnackBar.show(
        context,
        message: widget.isChangePassword
            ? 'Đổi mật khẩu thành công!'
            : 'Đặt lại mật khẩu thành công! Vui lòng đăng nhập.',
        tone: CaniNoticeTone.success,
      );
      Navigator.of(context).pop(_sentEmail);
    });
  }

  void _goBack() {
    if (_busy || _resending) return;
    if (_step == _ResetStep.email) {
      Navigator.of(context).pop();
      return;
    }
    FocusScope.of(context).unfocus();
    setState(() {
      _verifiedOtp = null;
      _error = null;
      _step = _step == _ResetStep.password ? _ResetStep.otp : _ResetStep.email;
    });
  }

  @override
  Widget build(BuildContext context) {
    return PopScope<String>(
      canPop: _step == _ResetStep.email && !_busy,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) _goBack();
      },
      child: Scaffold(
        appBar: AppBar(
          leading: Center(child: AppBackButton(onTap: _goBack)),
        ),
        body: SafeArea(child: _buildStep()),
      ),
    );
  }

  Widget _buildStep() => switch (_step) {
    _ResetStep.email => ResetEmailStep(
      key: const ValueKey(_ResetStep.email),
      formKey: _emailForm,
      controller: _email,
      readOnly:
          widget.isChangePassword && (widget.initialEmail?.isNotEmpty ?? false),
      isChangePassword: widget.isChangePassword,
      error: _error,
      busy: _busy,
      onSend: () => _sendCode(),
    ),
    _ResetStep.otp => ResetOtpStep(
      key: const ValueKey(_ResetStep.otp),
      email: _sentEmail!,
      controllers: _otpFields,
      focusNodes: _otpFocus,
      secondsLeft: _secondsLeft,
      error: _error,
      busy: _busy,
      resending: _resending,
      onVerify: _verifyCode,
      onResend: () => _sendCode(resend: true),
    ),
    _ResetStep.password => ResetPasswordForm(
      key: const ValueKey(_ResetStep.password),
      error: _error,
      busy: _busy,
      isChangePassword: widget.isChangePassword,
      onSubmit: _resetPassword,
    ),
  };
}
