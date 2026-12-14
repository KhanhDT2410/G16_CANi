import { useEffect, useState } from 'react';
import { authApi } from '../api/authApi';
import { showToast } from '../../../components/common/Toast';

const RESEND_SECONDS = 60;
const EMPTY_RESET = { otp: '', newPassword: '', confirmPassword: '' };

export function useForgotPassword(initialEmail) {
  const [step, setStep] = useState(1);
  const [email, setEmail] = useState(initialEmail);
  const [sentEmail, setSentEmail] = useState('');
  const [fields, setFields] = useState(EMPTY_RESET);
  const [request, setRequest] = useState(null);
  const [errorMessage, setErrorMessage] = useState('');
  const [countdown, setCountdown] = useState(0);

  useEffect(() => {
    if (countdown === 0) return;

    const timeout = setTimeout(() => setCountdown(countdown - 1), 1000);
    return () => clearTimeout(timeout);
  }, [countdown]);

  const normalizedEmail = email.trim().toLowerCase();
  const canContinue = normalizedEmail === sentEmail && countdown > 0;

  async function sendCode(targetEmail, isResend = false) {
    setRequest(isResend ? 'resend' : 'send');
    setErrorMessage('');

    try {
      await authApi.resetPassword({ email: targetEmail });
      setSentEmail(targetEmail);
      setFields((current) => ({ ...current, otp: '' }));
      setCountdown(RESEND_SECONDS);
      setStep(2);
      if (isResend) showToast('Đã gửi lại mã xác minh.', 'success');
    } catch (error) {
      setErrorMessage(error.message || 'Không thể gửi mã xác minh. Vui lòng thử lại.');
    } finally {
      setRequest(null);
    }
  }

  function requestCode(event) {
    event.preventDefault();
    if (request) return;

    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedEmail)) {
      setErrorMessage('Vui lòng nhập địa chỉ email hợp lệ.');
      return;
    }

    if (canContinue) {
      setErrorMessage('');
      setStep(2);
      return;
    }
    void sendCode(normalizedEmail);
  }

  function resendCode() {
    if (!request && countdown === 0) void sendCode(sentEmail, true);
  }

  function changeField({ target: { name, value } }) {
    setFields((current) => ({
      ...current,
      [name]: name === 'otp' ? value.replace(/\D/g, '').slice(0, 6) : value,
    }));
  }

  async function confirmReset(event) {
    event.preventDefault();
    if (request) return;

    const { otp, newPassword, confirmPassword } = fields;
    if (otp.length !== 6) {
      setErrorMessage('Mã OTP phải có đúng 6 chữ số.');
      return;
    }
    if (newPassword.length < 8) {
      setErrorMessage('Mật khẩu mới phải có tối thiểu 8 ký tự.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setErrorMessage('Mật khẩu xác nhận không khớp.');
      return;
    }

    setRequest('confirm');
    setErrorMessage('');
    try {
      await authApi.confirmResetPassword({ email: sentEmail, otp, newPassword });
      setFields(EMPTY_RESET);
      setStep(3);
    } catch (error) {
      setErrorMessage(error.message || 'Không thể đặt lại mật khẩu. Vui lòng kiểm tra mã OTP.');
    } finally {
      setRequest(null);
    }
  }

  function changeEmail() {
    setFields(EMPTY_RESET);
    setErrorMessage('');
    setStep(1);
  }

  return {
    step, email, setEmail, sentEmail, fields, request, errorMessage, countdown, canContinue,
    requestCode, resendCode, changeField, confirmReset, changeEmail,
  };
}
