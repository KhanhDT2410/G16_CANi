import { useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { authApi } from '../api/authApi';
import { useAuth } from './useAuth';

export const useLogin = () => {
  const navigate = useNavigate();
  const { state } = useLocation();
  const { login } = useAuth();

  const [formData, setFormData] = useState({
    email: state?.email ?? '',
    password: '',
    rememberMe: false,
  });

  const [isLoading, setIsLoading] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');
  const [showPassword, setShowPassword] = useState(false);

  const handleChange = (e) => {
    const { name, value, type, checked } = e.target;
    setFormData((prev) => ({
      ...prev,
      [name]: type === 'checkbox' ? checked : value,
    }));
    if (errorMessage) setErrorMessage('');
  };

  const toggleShowPassword = () => {
    setShowPassword((prev) => !prev);
  };

  const handleSubmit = async (e) => {
    if (e) e.preventDefault();

    if (!formData.email.trim()) {
      setErrorMessage('Vui lòng nhập địa chỉ email.');
      return;
    }
    if (!formData.password) {
      setErrorMessage('Vui lòng nhập mật khẩu.');
      return;
    }

    setIsLoading(true);
    setErrorMessage('');

    try {
      const data = await authApi.login({
        email: formData.email,
        password: formData.password,
      });

      if (data.user && data.user.role === 'WORKER') {
        await authApi.logout();
        setErrorMessage('Tài khoản Nhân sự vui lòng đăng nhập trên ứng dụng di động CANi!');
        return;
      }

      login(data.user, data.token, data.refreshToken);

      switch (data.user?.role) {
        case 'ADMIN':
          navigate('/admin', { replace: true });
          break;
        case 'CUSTOMER_CARE':
          navigate('/customer-care', { replace: true });
          break;
        case 'EVENT_ORGANIZER':
        default:
          if (!data.user?.phone?.trim() || !data.user?.fullName?.trim()) {
            navigate('/complete-profile', { replace: true });
          } else {
            navigate('/eo', { replace: true });
          }
          break;
      }
    } catch (err) {
      const errData = err.response?.data?.data;
      const isLocked =
        errData?.code === 'ACCOUNT_LOCKED' ||
        err.message?.toLowerCase().includes('khóa') ||
        err.response?.data?.message?.toLowerCase().includes('khóa');

      if (isLocked) {
        navigate('/account-locked', {
          state: {
            email: formData.email,
            lockReason: errData?.lockReason || err.response?.data?.message || '',
            appealToken: errData?.appealToken || '',
            role: errData?.role || 'EVENT_ORGANIZER',
          },
        });
        return;
      }
      setErrorMessage(err.message || 'Đăng nhập không thành công.');
    } finally {
      setIsLoading(false);
    }
  };

  const handleGoogleLogin = async () => {
    setIsLoading(true);
    setErrorMessage('');
    try {
      await authApi.loginWithGoogle();
    } catch (err) {
      const errData = err.response?.data?.data;
      if (errData?.code === 'ACCOUNT_LOCKED' || err.response?.data?.message?.toLowerCase().includes('khóa')) {
        navigate('/account-locked', {
          state: {
            email: errData?.email || '',
            lockReason: errData?.lockReason || '',
            appealToken: errData?.appealToken || '',
          },
        });
        return;
      }
      setErrorMessage(err.message || 'Không thể đăng nhập bằng Google.');
      setIsLoading(false);
    }
  };

  return {
    formData,
    isLoading,
    errorMessage,
    showPassword,
    handleChange,
    handleSubmit,
    toggleShowPassword,
    handleGoogleLogin,
  };
};
