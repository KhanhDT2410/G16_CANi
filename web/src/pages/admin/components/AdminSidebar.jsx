import { useState } from 'react';
import { CollapseToggleIcon, ChevronDownIcon } from './AdminSidebarIcons';
import { ADMIN_NAV_GROUPS, TICKET_SUB_ITEMS } from './adminSidebar.constants';
import { useStaffChatAlerts } from '../../../features/support-tickets';
import { usePendingAccountAppeals } from '../../../features/account-appeals';
import { useDisputeChatAlerts } from '../../../features/disputes';
import { useAdminSidebarAlerts } from '../hooks/useAdminSidebarAlerts';

export { ADMIN_NAV_GROUPS, TICKET_SUB_ITEMS };

/**
 * Sidebar quản trị đa chức năng với từng màn hình tham số độc lập và menu phiếu hỗ trợ (ADM-01).
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
export const AdminSidebar = ({
  activeTab,
  onSelectTab,
  activeTicketFilter = 'ALL',
  onSelectTicketFilter,
  collapsed,
  onToggleCollapse,
}) => {
  const [ticketsExpanded, setTicketsExpanded] = useState(true);
  const { totalUnread } = useStaffChatAlerts();
  const { pendingCount } = usePendingAccountAppeals();
  const { unreadDisputes } = useDisputeChatAlerts();
  const {
    pendingVerifications,
    pendingRsAppeals,
    openTickets,
    slaRiskTickets,
    actionableDisputes,
  } = useAdminSidebarAlerts();

  const hasTicketAlerts = openTickets > 0 || slaRiskTickets > 0 || totalUnread > 0;
  const totalDisputeAlerts = Math.max(actionableDisputes, unreadDisputes);

  const renderExpandableItem = (item, isExpanded, onToggleExpand, subItems, activeKey, onSubClick) => {
    const isActive = activeTab === item.id;
    return (
      <div key={item.id} className="sidebar-expandable-item-wrapper">
        <div
          className={`sidebar-nav-item ${isActive ? 'active' : ''}`}
          onClick={() => {
            onSelectTab(item.id);
            if (!collapsed) onToggleExpand();
          }}
        >
          <span className="sidebar-item-icon" style={{ position: 'relative' }}>
            {item.icon}
            {item.id === 'tickets' && hasTicketAlerts && (
              <span
                className="sidebar-item-dot-badge"
                title={`${openTickets} phiếu chờ tiếp nhận, ${slaRiskTickets} sắp/quá hạn, ${totalUnread} tin nhắn mới`}
              />
            )}
          </span>
          {!collapsed && (
            <>
              <span className="sidebar-item-label">{item.label}</span>
              <button
                type="button"
                className="sidebar-arrow-btn"
                onClick={(e) => {
                  e.stopPropagation();
                  onToggleExpand();
                }}
                title={isExpanded ? 'Thu gọn danh mục con' : 'Mở rộng danh mục con'}
                aria-label={`Mũi tên xổ xuống ${item.label}`}
              >
                <ChevronDownIcon expanded={isExpanded} />
              </button>
            </>
          )}
          {isActive && <span className="sidebar-active-indicator" />}
        </div>

        {!collapsed && isExpanded && (
          <div className="sidebar-submenu animate-fade-in">
            {subItems.map((sub) => {
              const isSubActive = isActive && activeKey === sub.key;
              let subBadge = 0;
              let subTitle = sub.label;
              if (sub.key === 'CHAT' && totalUnread > 0) {
                subBadge = totalUnread;
                subTitle = `${totalUnread} tin nhắn mới`;
              } else if (sub.key === 'OPEN' && openTickets > 0) {
                subBadge = openTickets;
                subTitle = `${openTickets} phiếu chờ tiếp nhận`;
              } else if (sub.key === 'SLA_RISK' && slaRiskTickets > 0) {
                subBadge = slaRiskTickets;
                subTitle = `${slaRiskTickets} phiếu sắp hết hạn / quá hạn`;
              }
              return (
                <button
                  key={sub.key}
                  type="button"
                  className={`sidebar-submenu-item ${isSubActive ? 'active' : ''}`}
                  onClick={() => onSubClick(sub.key)}
                  title={sub.label}
                >
                  <span className="submenu-bullet" />
                  <span className="submenu-label">{sub.label}</span>
                  {subBadge > 0 && (
                    <span className="sidebar-sub-badge" title={subTitle}>
                      {subBadge > 99 ? '99+' : subBadge}
                    </span>
                  )}
                </button>
              );
            })}
          </div>
        )}
      </div>
    );
  };

  return (
    <aside className={`admin-sidebar ${collapsed ? 'collapsed' : ''}`} aria-label="Menu chức năng quản trị">
      <div className="admin-sidebar-header">
        {!collapsed && (
          <div className="admin-sidebar-brand">
            <span className="sidebar-brand-title">Cổng Quản Trị</span>
          </div>
        )}
        <button
          type="button"
          className="sidebar-collapse-btn"
          onClick={onToggleCollapse}
          title={collapsed ? 'Mở rộng thanh menu' : 'Thu gọn thanh menu'}
          aria-label={collapsed ? 'Mở rộng thanh menu' : 'Thu gọn thanh menu'}
        >
          <CollapseToggleIcon collapsed={collapsed} />
        </button>
      </div>

      <nav className="admin-sidebar-nav">
        {ADMIN_NAV_GROUPS.map((group) => (
          <div key={group.groupKey} className="sidebar-nav-group">
            {!collapsed ? (
              <div className="sidebar-group-title">{group.groupLabel}</div>
            ) : (
              <div className="sidebar-group-divider" />
            )}

            <div className="sidebar-group-items">
              {group.items.map((item) => {
                if (item.id === 'tickets') {
                  return renderExpandableItem(
                    item,
                    ticketsExpanded,
                    () => setTicketsExpanded((p) => !p),
                    TICKET_SUB_ITEMS,
                    activeTicketFilter,
                    (filter) => {
                      onSelectTab('tickets');
                      if (onSelectTicketFilter) onSelectTicketFilter(filter);
                    }
                  );
                }

                const isActive = activeTab === item.id;
                let badgeCount = 0;
                let badgeTitle = item.label;
                if (item.id === 'account_appeals' && pendingCount > 0) {
                  badgeCount = pendingCount;
                  badgeTitle = `${pendingCount} đơn giải trình đang chờ Quản trị viên xét duyệt`;
                } else if (item.id === 'disputes' && totalDisputeAlerts > 0) {
                  badgeCount = totalDisputeAlerts;
                  badgeTitle = `${totalDisputeAlerts} tranh chấp mới / kháng nghị / có tin nhắn mới`;
                } else if (item.id === 'appeals' && pendingRsAppeals > 0) {
                  badgeCount = pendingRsAppeals;
                  badgeTitle = `${pendingRsAppeals} đơn kháng cáo điểm uy tín chờ duyệt`;
                } else if (item.id === 'users' && pendingVerifications > 0) {
                  badgeCount = pendingVerifications;
                  badgeTitle = `${pendingVerifications} hồ sơ eKYC / chứng chỉ chờ thẩm định`;
                }
                const hasBadge = badgeCount > 0;

                return (
                  <button
                    key={item.id}
                    type="button"
                    className={`sidebar-nav-item ${isActive ? 'active' : ''}`}
                    onClick={() => onSelectTab(item.id)}
                    title={hasBadge ? `${item.label} (${badgeTitle})` : item.label}
                  >
                    <span className="sidebar-item-icon" style={{ position: 'relative' }}>
                      {item.icon}
                      {hasBadge && (
                        <span className="sidebar-item-dot-badge" title={badgeTitle} />
                      )}
                    </span>
                    {!collapsed && (
                      <>
                        <span className="sidebar-item-label">{item.label}</span>
                        {hasBadge && (
                          <span className="sidebar-sub-badge" title={badgeTitle}>
                            {badgeCount > 99 ? '99+' : badgeCount}
                          </span>
                        )}
                      </>
                    )}
                    {isActive && <span className="sidebar-active-indicator" />}
                  </button>
                );
              })}
            </div>
          </div>
        ))}
      </nav>
    </aside>
  );
};

export default AdminSidebar;
