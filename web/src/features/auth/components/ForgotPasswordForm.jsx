import { useEffect, useRef, useState } from 'react';
import { Check, Eye, EyeOff } from 'lucide-react';
import { Link, useLocation } from 'react-router-dom';
import CaniLogo from '../../../components/common/CaniLogo';
import { useForgotPassword } from '../hooks/useForgotPassword';
import AuthStepper from './AuthStepper';
import '../auth.css';
import './ForgotPasswordForm.css';

const STEP_LABELS = ['Nhập email', 'Đặt mật khẩu', 'Hoàn tất'];
const STEP_TITLES = ['Quên mật khẩu', 'Đặt lại mật khẩu', 'Đã đặt lại mật khẩu'];

function ResetDetailsForm({ flow }) {
  const [showPassword, setShowPassword] = useState(false);
  const { sentEmail, fields, request, countdown, changeField, resendCode, confirmReset, changeEmail } = flow;
  const passwordType = showPassword ? 'text' : 'password';

  return (
    <form className="auth-form" onSubmit={confirmReset} noValidate>
      <p className="otp-step-summary password-reset-email">
        Mã xác minh gồm 6 chữ số đã được gửi đến <strong>{sentEmail}</strong>.
      </p>
      <div className="form-group">
        <label className="form-label" htmlFor="reset-otp">Mã OTP</label>
        <input
          id="reset-otp" name="otp" className="form-input otp-input-large"
          inputMode="numeric" autoComplete="one-time-code" placeholder="••••••"
          value={fields.otp} onChange={changeField} disabled={Boolean(request)} required
        />
        <div className="otp-resend-row">
          <span>Chưa nhận được mã?</span>
          <button
            type="button" className="otp-resend-btn" onClick={resendCode}
            disabled={countdown > 0 || Boolean(request)}
          >
            {request === 'resend' ? 'Đang gửi…' : countdown > 0 ? `Gửi lại sau ${countdown} giây` : 'Gửi lại mã'}
          </button>
        </div>
      </div>
      <div className="form-group">
        <label className="form-label" htmlFor="reset-new-password">Mật khẩu mới</label>
        <div className="input-wrapper">
          <input
            id="reset-new-password" name="newPassword" type={passwordType} className="form-input with-eye"
            autoComplete="new-password" aria-describedby="reset-password-hint"
            value={fields.newPassword} onChange={changeField} disabled={Boolean(request)} required
          />
          <button
            type="button" className="toggle-password-btn" disabled={Boolean(request)}
            aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
            aria-controls="reset-new-password reset-confirm-password"
            onClick={() => setShowPassword(!showPassword)}
          >
            {showPassword ? <EyeOff size={18} aria-hidden="true" /> : <Eye size={18} aria-hidden="true" />}
          </button>
        </div>
        <span id="reset-password-hint" className="auth-subtitle">Tối thiểu 8 ký tự.</span>
      </div>
      <div className="form-group">
        <label className="form-label" htmlFor="reset-confirm-password">Nhập lại mật khẩu mới</label>
        <input
          id="reset-confirm-password" name="confirmPassword" type={passwordType} className="form-input"
          autoComplete="new-password"
          value={fields.confirmPassword} onChange={changeField} disabled={Boolean(request)} required
        />
      </div>
      <div className="register-step2-actions password-reset-actions">
        <button type="button" className="btn-demo" onClick={changeEmail} disabled={Boolean(request)}>
          Đổi email
        </button>
        <button type="submit" className="btn-submit" disabled={Boolean(request)}>
          {request === 'confirm' ? 'Đang cập nhật…' : 'Cập nhật mật khẩu'}
        </button>
      </div>
    </form>
  );
}

export function ForgotPasswordForm() {
  const { state } = useLocation();
  const flow = useForgotPassword(state?.email ?? '');
  const { step, email, setEmail, sentEmail, request, errorMessage, canContinue, requestCode } = flow;
  const headingRef = useRef(null);

  useEffect(() => {
    headingRef.current?.focus();
  }, [step]);

  return (
    <section className="auth-card password-reset-card" aria-labelledby="password-reset-title">
      <header className="auth-header">
        <CaniLogo variant="full" height={52} className="auth-logo-center" />
        <h1 id="password-reset-title" className="auth-title" ref={headingRef} tabIndex={-1}>
          {STEP_TITLES[step - 1]}
        </h1>
        {step === 1 && <p className="auth-subtitle">Nhập email đã đăng ký để nhận mã xác minh.</p>}
      </header>

      <AuthStepper labels={STEP_LABELS} step={step} />
      {errorMessage && <div className="auth-error-banner" role="alert">{errorMessage}</div>}

      {step === 1 && (
        <form className="auth-form" onSubmit={requestCode} noValidate>
          <div className="form-group">
            <label className="form-label" htmlFor="reset-email">Email đã đăng ký</label>
            <input
              id="reset-email" name="email" type="email" className="form-input"
              autoComplete="email" placeholder="ten@congty.vn"
              value={email} onChange={(event) => setEmail(event.target.value)}
              disabled={Boolean(request)} required
            />
          </div>
          <button type="submit" className="btn-submit" disabled={Boolean(request)}>
            {request === 'send' ? 'Đang gửi mã…' : canContinue ? 'Tiếp tục' : 'Gửi mã xác minh'}
          </button>
        </form>
      )}

      {step === 2 && <ResetDetailsForm flow={flow} />}

      {step === 3 ? (
        <div className="password-reset-success">
          <div className="password-reset-check"><Check size={28} aria-hidden="true" /></div>
          <p className="auth-subtitle">Bạn có thể đăng nhập lại bằng mật khẩu mới.</p>
          <Link to="/login" state={{ email: sentEmail }} replace className="btn-submit">
            Đăng nhập
          </Link>
        </div>
      ) : (
        <div className="auth-footer">
          <Link to="/login" state={{ email }}>Về trang đăng nhập</Link>
        </div>
      )}
    </section>
  );
}
