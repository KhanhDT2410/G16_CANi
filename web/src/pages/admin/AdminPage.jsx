import { useState, useMemo, useEffect, lazy, Suspense } from 'react';
import AdminSidebar from './components/AdminSidebar';
import './AdminPage.css';

const UserManagementView = lazy(() =>
  import('../../features/admin-users').then((m) => ({ default: m.UserManagementView }))
);
const AdminShiftView = lazy(() =>
  import('../../features/admin-shifts').then((m) => ({ default: m.AdminShiftView }))
);
const AdminDashboardView = lazy(() =>
  import('../../features/admin-dashboard').then((m) => ({ default: m.AdminDashboardView }))
);
const DisputeCenterView = lazy(() =>
  import('../../features/disputes').then((m) => ({ default: m.DisputeCenterView }))
);
const SupportTicketsCenterView = lazy(() =>
  import('../../features/support-tickets').then((m) => ({ default: m.SupportTicketsCenterView }))
);
const SystemConfigView = lazy(() =>
  import('../../features/system-configs').then((m) => ({ default: m.SystemConfigView }))
);
const FaqView = lazy(() =>
  import('../../features/faqs').then((m) => ({ default: m.FaqView }))
);
const RevenueDashboardView = lazy(() =>
  import('../../features/revenue-dashboard').then((m) => ({ default: m.RevenueDashboardView }))
);
const RsAppealsView = lazy(() =>
  import('../../features/rs-appeals').then((m) => ({ default: m.RsAppealsView }))
);
const AdminAccountAppealsTable = lazy(() =>
  import('../../features/account-appeals').then((m) => ({ default: m.AdminAccountAppealsTable }))
);
const NoShowView = lazy(() =>
  import('../../features/no-shows').then((m) => ({ default: m.NoShowView }))
);
const AdminPlansView = lazy(() =>
  import('../../features/admin-plans').then((m) => ({ default: m.AdminPlansView }))
);
const WageMatrixView = lazy(() =>
  import('../../features/admin-wage-matrix').then((m) => ({ default: m.WageMatrixView }))
);
const AdminSkillView = lazy(() =>
  import('../../features/admin-skills').then((m) => ({ default: m.AdminSkillView }))
);
const AdminReviewView = lazy(() =>
  import('../../features/admin-reviews').then((m) => ({ default: m.AdminReviewView }))
);
const AdminDisputeRulesView = lazy(() =>
  import('../../features/admin-dispute-rules').then((m) => ({ default: m.AdminDisputeRulesView }))
);

const AdminTabFallback = () => (
  <div className="page-loading-fallback">
    <div className="cani-spinner" />
    <span>Đang tải dữ liệu quản trị...</span>
  </div>
);

const TAB_METADATA = {
  dashboard: {
    title: 'Bảng Điều Khiển & Chỉ Số',
    subtitle: 'Tổng hợp số liệu người dùng và hoạt động vận hành thời gian thực',
  },
  revenue: {
    title: 'Doanh Thu & Tài Chính',
    subtitle: 'Theo dõi dòng tiền, phân tích gói đăng ký doanh nghiệp và lịch sử giao dịch',
  },
  users: {
    title: 'Quản Trị Người Dùng',
    subtitle: 'Tra cứu danh sách, kiểm tra hồ sơ chi tiết và phân quyền khóa hoặc mở tài khoản',
  },
  shifts: {
    title: 'Danh Sách Ca Làm Việc',
    subtitle: 'Xem sự kiện, ca làm và danh sách nhân sự tham gia',
  },
  reviews: {
    title: 'Kiểm Duyệt Đánh Giá & Ghép Ca Tự Động',
    subtitle: 'Quản trị đánh giá hai chiều, phát hiện gian lận bơm/kéo điểm và gỡ bỏ đánh giá sai lệch',
  },
  noshows: {
    title: 'Xử Lý Vi Phạm Vắng Mặt',
    subtitle: 'Giám sát vắng mặt không phép, tự động trừ điểm uy tín và điều động nhân sự thay thế',
  },
  appeals: {
    title: 'Kháng Cáo Điểm Uy Tín',
    subtitle: 'Xem bằng chứng và xét yêu cầu trả lại điểm uy tín của nhân sự',
  },
  account_appeals: {
    title: 'Giải Trình Khóa Tài Khoản',
    subtitle: 'Xem lý do và bằng chứng trong yêu cầu mở khóa tài khoản',
  },
  tickets: {
    title: 'Phiếu Hỗ Trợ Khách Hàng',
    subtitle: 'Hàng đợi tiếp nhận phiếu, phản hồi trực tiếp và ghi chú nội bộ bảo mật',
  },
  disputes: {
    title: 'Tranh Chấp & Khiếu Nại',
    subtitle: 'Nhận khiếu nại về ca làm, giao người xử lý và đưa ra quyết định cuối cùng',
  },
  dispute_rules: {
    title: 'Quy Tắc Xử Lý Khiếu Nại',
    subtitle: 'Thiết lập quy tắc xử lý vi phạm, điều kiện áp dụng và mức phạt',
  },
  faqs: {
    title: 'Câu Hỏi Thường Gặp',
    subtitle: 'Quản lý kho tri thức trợ giúp, kiểm soát trạng thái xuất bản và đo lường giảm tải',
  },
  config_matching: {
    title: 'Thuật Toán Ghép Ca Tự Động',
    subtitle: 'Tinh chỉnh trọng số khoảng cách, đánh giá sao, kinh nghiệm và công thức phân phối đề xuất ca',
  },
  config_operation: {
    title: 'Vận Hành & Điểm Uy Tín',
    subtitle: 'Thiết lập ngưỡng thời gian vắng mặt, mức trừ điểm uy tín và thời hạn đánh giá',
  },
  config_financial: {
    title: 'Tài Chính & Hoa Hồng',
    subtitle: 'Cài đặt tỷ lệ hoa hồng và thời hạn kiểm tra khoản chuyển tiền công',
  },
  plans: {
    title: 'Thiết Lập Giá & Hạn Mức Gói Dịch Vụ',
    subtitle: 'Cài đặt giá gói, số lượt đăng tuyển, giới hạn ca và nhân sự, cùng tính năng ghép ca tự động',
  },
  wage_matrix: {
    title: 'Biểu Ma Trận Thù Lao Chuẩn',
    subtitle: 'Thiết lập định mức thù lao thị trường theo khu vực, thời điểm ca và mức độ khẩn cấp',
  },
  skills: {
    title: 'Danh Mục Kỹ Năng Hệ Thống',
    subtitle: 'Quản lý danh sách kỹ năng chuẩn, phân nhóm nghiệp vụ và kiểm soát trạng thái hiển thị cho sự kiện',
  },
  config_general: {
    title: 'Hệ Thống & Tài Khoản',
    subtitle: 'Quy định độ tuổi lao động tối thiểu, phiên bản ứng dụng di động bắt buộc và hộp thư CSKH',
  },
  configs: {
    title: 'Tham Số Hệ Thống',
    subtitle: 'Cấu hình linh hoạt các tham số thuật toán ghép ca, ngưỡng vi phạm và quy tắc nền tảng',
  },
};

const AdminPage = () => {
  const [activeTab, setActiveTab] = useState('dashboard');
  const [ticketFilter, setTicketFilter] = useState('ALL');
  const [ticketRefreshKey, setTicketRefreshKey] = useState(0);
  const [collapsed, setCollapsed] = useState(() => {
    try {
      return localStorage.getItem('cani_admin_sidebar_collapsed') === 'true';
    } catch {
      return false;
    }
  });

  // Xử lý sự kiện click vào User block trên Header để trở về Bảng điều khiển chính, mở chat hoặc deep-link thông báo
  useEffect(() => {
    const handleNavHome = () => setActiveTab('dashboard');
    const handleOpenStaffChat = () => {
      setActiveTab('tickets');
      setTicketFilter('CHAT');
    };
    const handleSwitchTab = (e) => {
      const tab = e.detail?.tab;
      if (tab === 'support' || tab === 'tickets') {
        setActiveTab('tickets');
      } else if (tab === 'disputes') {
        setActiveTab('disputes');
      } else if (tab === 'dispute_rules') {
        setActiveTab('dispute_rules');
      } else if (tab === 'events' || tab === 'shifts') {
        setActiveTab('shifts');
      } else if (tab === 'payments' || tab === 'revenue') {
        setActiveTab('revenue');
      } else if (tab === 'appeals') {
        setActiveTab('appeals');
      } else if (tab === 'noshows') {
        setActiveTab('noshows');
      }
    };
    if (window.__cani_pending_chat) {
      setActiveTab('tickets');
      setTicketFilter('CHAT');
    }
    window.addEventListener('cani_admin_navigate_home', handleNavHome);
    window.addEventListener('cani_open_staff_chat', handleOpenStaffChat);
    window.addEventListener('cani_switch_tab', handleSwitchTab);
    return () => {
      window.removeEventListener('cani_admin_navigate_home', handleNavHome);
      window.removeEventListener('cani_open_staff_chat', handleOpenStaffChat);
      window.removeEventListener('cani_switch_tab', handleSwitchTab);
    };
  }, []);

  const handleToggleCollapse = () => {
    setCollapsed((prev) => {
      const next = !prev;
      try {
        localStorage.setItem('cani_admin_sidebar_collapsed', String(next));
      } catch {
        // ignore storage errors
      }
      return next;
    });
  };

  const currentMeta = useMemo(() => {
    if (activeTab === 'tickets' && ticketFilter === 'CHAT') {
      return {
        title: 'Tin Nhắn Trực Tiếp',
        subtitle: 'Hộp thư hội thoại trực tiếp với Ban tổ chức và Nhân sự',
      };
    }
    return TAB_METADATA[activeTab] || {
      title: 'Cổng Quản Trị Hệ Thống',
      subtitle: 'Giám sát vận hành, quản trị người dùng và cấu hình hệ thống',
    };
  }, [activeTab, ticketFilter]);

  return (
    <div className="admin-layout animate-fade-in">
      {/* Sidebar bên trái thu gọn/mở rộng */}
      <AdminSidebar
        activeTab={activeTab}
        onSelectTab={setActiveTab}
        activeTicketFilter={ticketFilter}
        onSelectTicketFilter={setTicketFilter}
        collapsed={collapsed}
        onToggleCollapse={handleToggleCollapse}
      />

      {/* Khu vực nội dung chính */}
      <main className="admin-main-wrapper">
        <header className="admin-topbar">
          <div className="admin-topbar-left">
            <h1 className="admin-topbar-title">{currentMeta.title}</h1>
            <p className="admin-topbar-subtitle">{currentMeta.subtitle}</p>
          </div>
          {activeTab === 'tickets' && (
            <button
              type="button"
              className="ticket-btn ticket-btn-secondary"
              onClick={() => setTicketRefreshKey((k) => k + 1)}
            >
              Làm Mới
            </button>
          )}
        </header>

        <section className="admin-content-card">
          <Suspense fallback={<AdminTabFallback />}>
          {activeTab === 'dashboard' && <AdminDashboardView onNavigateTab={setActiveTab} />}
          {activeTab === 'revenue' && <RevenueDashboardView />}
          {activeTab === 'appeals' && <RsAppealsView />}
          {activeTab === 'noshows' && <NoShowView onNavigateAppeal={() => setActiveTab('appeals')} />}
          {activeTab === 'users' && <UserManagementView />}
          {activeTab === 'account_appeals' && <AdminAccountAppealsTable />}
          {activeTab === 'shifts' && <AdminShiftView />}
          {activeTab === 'reviews' && <AdminReviewView />}
          {activeTab === 'disputes' && <DisputeCenterView />}
          {activeTab === 'dispute_rules' && <AdminDisputeRulesView />}
          {activeTab === 'tickets' && (
            <SupportTicketsCenterView
              activeFilter={ticketFilter}
              onFilterChange={setTicketFilter}
              refreshKey={ticketRefreshKey}
            />
          )}
          {activeTab === 'faqs' && <FaqView />}
          {activeTab === 'config_matching' && <SystemConfigView activeCategory="MATCHING" />}
          {activeTab === 'config_operation' && <SystemConfigView activeCategory="OPERATION" />}
          {activeTab === 'config_financial' && <SystemConfigView activeCategory="FINANCIAL" />}
          {activeTab === 'plans' && <AdminPlansView />}
          {activeTab === 'wage_matrix' && <WageMatrixView />}
          {activeTab === 'skills' && <AdminSkillView />}
          {activeTab === 'config_general' && <SystemConfigView activeCategory="GENERAL" />}
          {activeTab === 'configs' && <SystemConfigView activeCategory="ALL" />}
          </Suspense>
        </section>
      </main>
    </div>
  );
};

export default AdminPage;
