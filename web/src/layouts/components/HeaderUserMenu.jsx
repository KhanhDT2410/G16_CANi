import { useState, useRef, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { ChevronDown, LogOut, User } from 'lucide-react';
import { HelpIcon } from './HeaderIcons';
import { NotificationBell } from '../../features/notifications';
import { StaffMessageBell } from '../../features/support-tickets';
import { resolveAssetUrl } from '../../utils/assetUrl';

export const HeaderUserMenu = ({
  isAuthenticated,
  user,
  userAvatar,
  isAdmin,
  isCustomerCare,
  onUserBlockClick,
  onHelpClick,
  onLogout,
}) => {
  const [isOpen, setIsOpen] = useState(false);
  const menuRef = useRef(null);
  const isStaff = isAdmin || isCustomerCare;

  useEffect(() => {
    const handleClickOutside = (event) => {
      if (menuRef.current && !menuRef.current.contains(event.target)) {
        setIsOpen(false);
      }
    };
    const handleKeyDown = (event) => {
      if (event.key === 'Escape') {
        setIsOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, []);

  if (!isAuthenticated || !user) {
    return (
      <div className="auth-nav-actions">
        <Link to="/login" className="btn-login-link">
          Đăng nhập
        </Link>
        <Link to="/register" className="btn-register-link">
          Đăng ký Ban tổ chức
        </Link>
      </div>
    );
  }

  return (
    <div className="user-header-group">
      <NotificationBell />
      {isStaff && <StaffMessageBell />}

      {!isStaff && (
        <button
          type="button"
          className="header-help-btn"
          title="Trung tâm trợ giúp"
          onClick={onHelpClick}
        >
          <HelpIcon />
        </button>
      )}

      <div className="user-profile-menu-container" ref={menuRef}>
        <button
          type="button"
          className={`user-header-compact ${isOpen ? 'active' : ''}`}
          onClick={() => setIsOpen((prev) => !prev)}
          title="Mở menu tài khoản"
          aria-expanded={isOpen}
          aria-haspopup="true"
        >
          <div className="user-avatar-badge">
            {userAvatar ? (
              <img
                src={resolveAssetUrl(userAvatar)}
                alt="Ảnh đại diện"
                className="user-avatar-img-cover"
              />
            ) : (
              (user.fullName || user.username || (isAdmin ? 'Q' : isCustomerCare ? 'C' : 'N')).charAt(0).toUpperCase()
            )}
          </div>
          <div className="user-meta-info">
            <span className="user-meta-name">
              {user.fullName || user.username || (isAdmin ? 'Quản Trị Viên' : isCustomerCare ? 'Chuyên Viên CSKH' : 'Người Dùng')}
            </span>
            <span className="user-meta-email">
              {user.email || 'Chưa cập nhật email'}
            </span>
          </div>

          <ChevronDown
            size={15}
            className={`user-chevron ${isOpen ? 'is-open' : ''}`}
            aria-hidden="true"
          />
        </button>

        {isOpen && (
          <div className="user-profile-dropdown-menu" role="menu">
            <button
              type="button"
              className="user-dropdown-item"
              role="menuitem"
              onClick={() => {
                setIsOpen(false);
                onUserBlockClick();
              }}
            >
              <User size={16} className="user-dropdown-icon is-primary" aria-hidden="true" />
              <span>
                {isAdmin ? 'Bảng điều khiển quản trị' : isCustomerCare ? 'Cổng CSKH' : 'Thông tin cá nhân'}
              </span>
            </button>

            <div className="user-dropdown-divider" />

            <button
              type="button"
              className="user-dropdown-item item-logout"
              role="menuitem"
              onClick={() => {
                setIsOpen(false);
                onLogout();
              }}
            >
              <LogOut size={16} className="user-dropdown-icon is-danger" aria-hidden="true" />
              <span>Đăng xuất</span>
            </button>
          </div>
        )}
      </div>
    </div>
  );
};

export default HeaderUserMenu;
