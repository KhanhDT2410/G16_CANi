import { useState } from 'react';
import {
  Calendar,
  ChevronDown,
  ChevronUp,
  ChevronsLeft,
  ChevronsRight,
  CreditCard,
  HelpCircle,
  LayoutGrid,
  MessageSquare,
  ShieldAlert,
  Star,
  User,
  Users,
} from 'lucide-react';
import { useDisputeChatAlerts } from '../../../features/disputes';

export default function EOSidebar({
  activeNav,
  activeEventSubTab = 'list',
  onNavClick,
  onEventSubTabClick,
  isCollapsed = false,
  onToggleCollapse,
  unreadMessagesCount = 0,
}) {
  const [isEventsSubMenuOpen, setIsEventsSubMenuOpen] = useState(true);
  const { unreadDisputes } = useDisputeChatAlerts();

  const navSections = [
    {
      id: 'ops',
      title: 'Điều hành',
      items: [
        {
          key: 'overview',
          label: 'Tổng quan',
          icon: <LayoutGrid size={18} strokeWidth={2} />,
        },
        {
          key: 'events',
          label: 'Quản lý sự kiện',
          hasSubMenu: true,
          icon: <Calendar size={18} strokeWidth={2} />,
          subItems: [
            { key: 'list', label: 'Danh sách sự kiện' },
            { key: 'cancelled', label: 'Sự kiện đã hủy' },
          ],
        },
      ],
    },
    {
      id: 'finance',
      title: 'Thanh toán và gói dịch vụ',
      items: [
        {
          key: 'payments',
          label: 'Danh sách trả lương',
          icon: <CreditCard size={18} strokeWidth={2} />,
        },
        {
          key: 'disputes',
          label: 'Tranh chấp & khiếu nại',
          badge: unreadDisputes > 0 ? unreadDisputes : null,
          icon: <ShieldAlert size={18} strokeWidth={2} />,
        },
      ],
    },
    {
      id: 'workforce',
      title: 'Nhân sự',
      items: [
        {
          key: 'messages',
          label: 'Tin nhắn nhân sự',
          badge: unreadMessagesCount,
          icon: <MessageSquare size={18} strokeWidth={2} />,
        },
        {
          key: 'my-team',
          label: 'Nhân sự quen thuộc',
          icon: <Users size={18} strokeWidth={2} />,
        },
      ],
    },
    {
      id: 'account',
      title: 'Tài khoản',
      items: [
        {
          key: 'profile',
          label: 'Hồ sơ và xác minh danh tính',
          icon: <User size={18} strokeWidth={2} />,
        },
        {
          key: 'subscription',
          label: 'Gói dịch vụ',
          icon: <Star size={18} strokeWidth={2} />,
        },
        {
          key: 'support',
          label: 'Trợ giúp & Câu hỏi thường gặp',
          icon: <HelpCircle size={18} strokeWidth={2} />,
        },
      ],
    },
  ];

  return (
    <aside className={`eo-sidebar ${isCollapsed ? 'collapsed' : ''}`}>
      <nav className="eo-sidebar-nav" aria-label="Điều hướng ban tổ chức">
        <div className="eo-sidebar-toggle-header">
          {!isCollapsed && <span className="eo-sidebar-heading">Ban tổ chức</span>}
          <button
            type="button"
            className="eo-collapse-btn"
            onClick={onToggleCollapse}
            aria-label={isCollapsed ? 'Mở rộng thanh điều hướng' : 'Thu gọn thanh điều hướng'}
            aria-expanded={!isCollapsed}
          >
            {isCollapsed ? (
              <ChevronsRight size={16} strokeWidth={2.2} aria-hidden="true" />
            ) : (
              <ChevronsLeft size={16} strokeWidth={2.2} aria-hidden="true" />
            )}
          </button>
        </div>

        {navSections.map((section) => (
          <div className="eo-sidebar-section" key={section.id}>
            {!isCollapsed && (
              <div className="eo-sidebar-section-label">{section.title}</div>
            )}
            {section.items.map((item) => {
              const isActive = activeNav === item.key;
              const showSubmenu = !isCollapsed && item.hasSubMenu && isActive && isEventsSubMenuOpen;
              return (
                <div className="eo-nav-group" key={item.key}>
                  <div className="eo-nav-row">
                    <button
                      type="button"
                      className={`eo-nav-item ${isActive ? 'active' : ''}`}
                      onClick={() => {
                        onNavClick(item.key);
                        if (item.hasSubMenu) setIsEventsSubMenuOpen(true);
                      }}
                      aria-current={isActive ? 'page' : undefined}
                      aria-label={item.badge > 0 ? `${item.label}, ${item.badge} chưa đọc` : item.label}
                      title={isCollapsed ? item.label : undefined}
                    >
                      <span className="nav-svg-icon" aria-hidden="true">{item.icon}</span>
                      <span className="nav-label">{item.label}</span>
                      {item.badge > 0 && <span className="eo-nav-badge" aria-hidden="true">{item.badge}</span>}
                    </button>

                    {!isCollapsed && item.hasSubMenu && isActive && (
                      <button
                        type="button"
                        className="eo-nav-submenu-toggle"
                        onClick={() => setIsEventsSubMenuOpen((open) => !open)}
                        aria-expanded={showSubmenu}
                        aria-controls="eo-event-nav"
                        aria-label={showSubmenu ? 'Thu gọn mục sự kiện' : 'Mở rộng mục sự kiện'}
                      >
                        {showSubmenu ? (
                          <ChevronUp size={15} strokeWidth={2.2} aria-hidden="true" />
                        ) : (
                          <ChevronDown size={15} strokeWidth={2.2} aria-hidden="true" />
                        )}
                      </button>
                    )}
                  </div>

                  {!isCollapsed && item.hasSubMenu && isActive && (
                    <div className="eo-nav-submenu" id="eo-event-nav" hidden={!showSubmenu}>
                      {item.subItems.map((sub) => (
                        <button
                          key={sub.key}
                          type="button"
                          aria-current={activeEventSubTab === sub.key ? 'page' : undefined}
                          onClick={() => onEventSubTabClick(sub.key)}
                        >
                          {sub.label}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        ))}
      </nav>
    </aside>
  );
}
