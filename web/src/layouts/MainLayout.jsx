import { useState, useEffect } from 'react';
import { Outlet, Link, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../features/auth';
import { ToastContainer } from '../components/common/Toast';
import CaniLogo from '../components/common/CaniLogo';
import { SupportChatWidget, SupportChatProvider } from '../features/support-tickets';
import HeaderUserMenu from './components/HeaderUserMenu';
import './MainLayout.css';

const MainLayout = () => {
  const location = useLocation();
  const navigate = useNavigate();
  const { user, isAuthenticated, logout } = useAuth();

  const isAdmin = location.pathname.startsWith('/admin') || user?.role === 'ADMIN';
  const isCustomerCare = location.pathname.startsWith('/customer-care') || user?.role === 'CUSTOMER_CARE';
  const isStaff = isAdmin || isCustomerCare;

  const [userAvatar, setUserAvatar] = useState(() => user?.avatarUrl || null);

  useEffect(() => {
    setUserAvatar(user?.avatarUrl || null);
  }, [user?.userId, user?.avatarUrl]);

  useEffect(() => {
    const handleAvatarUpdate = (e) => {
      setUserAvatar(e.detail?.avatarUrl ?? null);
    };
    window.addEventListener('cani_avatar_updated', handleAvatarUpdate);
    return () => window.removeEventListener('cani_avatar_updated', handleAvatarUpdate);
  }, []);

  const handleLogout = async () => {
    setUserAvatar(null);
    await logout();
    navigate('/login');
  };

  const handleHelpClick = () => {
    if (!location.pathname.startsWith('/eo')) {
      navigate('/eo?tab=support');
    }
    window.dispatchEvent(new CustomEvent('cani_switch_tab', { detail: { tab: 'support' } }));
  };

  const handleUserBlockClick = () => {
    if (isAdmin) {
      navigate('/admin');
      window.dispatchEvent(new CustomEvent('cani_admin_navigate_home'));
    } else if (isCustomerCare) {
      navigate('/customer-care');
    } else {
      navigate('/eo?tab=profile');
      window.dispatchEvent(new CustomEvent('cani_switch_tab', { detail: { tab: 'profile' } }));
    }
  };

  return (
    <SupportChatProvider>
      <div className="main-layout">
      <ToastContainer />
      <header className="main-header">
        <div className="main-header-left">
          <Link
            to={isAdmin ? '/admin' : isCustomerCare ? '/customer-care' : '/eo'}
            className="main-logo-group"
            title="Nền tảng Điều phối Nhân sự Sự kiện CANi - Cần Ai, Có CANi"
            onClick={() => {
              if (isAdmin) {
                window.dispatchEvent(new CustomEvent('cani_admin_navigate_home'));
              }
            }}
          >
            <CaniLogo variant="horizontal" height={36} />
          </Link>
        </div>

        <div className="main-header-right">
          <HeaderUserMenu
            isAuthenticated={isAuthenticated}
            user={user}
            userAvatar={userAvatar}
            isAdmin={isAdmin}
            isCustomerCare={isCustomerCare}
            onUserBlockClick={handleUserBlockClick}
            onHelpClick={handleHelpClick}
            onLogout={handleLogout}
          />
        </div>
      </header>

      <main className="main-content">
        <Outlet />
      </main>

      <footer className="main-footer">
        <div className="main-footer-inner">
          <span>Nền tảng Điều phối Nhân sự Sự kiện CANi — Cổng Dành Cho Ban Tổ Chức & Quản Trị</span>
        </div>
      </footer>

      {/* Bong bóng chat hỗ trợ trực tuyến toàn sàn - chỉ hiển thị cho Người dùng / EO, ẩn trên Admin và CSKH */}
      {!isStaff && <SupportChatWidget />}
      </div>
    </SupportChatProvider>
  );
};

export default MainLayout;
