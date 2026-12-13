import React from 'react';
import './EkycRequiredModal.css';

export default function EkycRequiredModal({
  isOpen,
  onClose,
  onNavigateToEkyc,
  ekycStatus = 'NOT_SUBMITTED',
  context = 'event',
}) {
  if (!isOpen) return null;

  const isSubscriptionContext = context === 'subscription';

  const getStatusText = () => {
    switch (ekycStatus) {
      case 'PENDING_REVIEW':
        return {
          title: 'Hồ sơ xác thực danh tính chưa hoàn tất',
          desc: 'Hồ sơ cũ của bạn chưa hoàn tất xác thực tự động. Vui lòng mở mục Xác thực danh tính để chụp và gửi lại hồ sơ mới.',
          badgeColor: '#b45309',
          badgeBg: '#fef3c7',
        };
      case 'PROCESSING':
      case 'PENDING':
        return {
          title: 'Hồ sơ xác thực danh tính đang xử lý',
          desc: 'Hồ sơ của bạn đang được hệ thống xử lý xác thực danh tính. Vui lòng kiểm tra lại sau giây lát.',
          badgeColor: '#1d4ed8',
          badgeBg: '#dbeafe',
        };
      case 'TECHNICAL_FAILURE':
        return {
          title: 'Lỗi kết nối hệ thống xác thực danh tính tạm thời',
          desc: 'Hệ thống xác thực gặp sự cố kết nối tạm thời. Hồ sơ của bạn chưa bị từ chối — vui lòng mở mục Xác thực danh tính để thử lại.',
          badgeColor: '#c2410c',
          badgeBg: '#ffedd5',
        };
      case 'REJECTED':
        return {
          title: 'Hồ sơ xác thực danh tính trước đó bị từ chối',
          desc: 'Hình ảnh CCCD hoặc chân dung chưa đạt yêu cầu rõ nét. Vui lòng chụp lại ảnh mới để tiếp tục mở khóa tạo sự kiện.',
          badgeColor: '#b91c1c',
          badgeBg: '#fee2e2',
        };
      case 'NOT_SUBMITTED':
      default:
        return {
          title: 'Chưa nộp hồ sơ xác thực danh tính',
          desc: isSubscriptionContext
            ? 'Theo Nghị định 13/2023/NĐ-CP, Ban tổ chức cần hoàn tất xác thực danh tính trước khi đăng ký gói dịch vụ và thanh toán trên CANi.'
            : 'Theo Nghị định 13/2023/NĐ-CP và bảo vệ an toàn cho nhân sự, Ban tổ chức cần hoàn tất xác thực danh tính trước khi tạo sự kiện và đăng tuyển.',
          badgeColor: '#475569',
          badgeBg: '#f1f5f9',
        };
    }
  };

  const statusInfo = getStatusText();

  return (
    <div className="ekyc-required-backdrop" onClick={onClose}>
      <div className="ekyc-required-card" onClick={(e) => e.stopPropagation()}>
        <button
          type="button"
          className="ekyc-required-close"
          onClick={onClose}
          title="Đóng"
        >
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5">
            <line x1="18" y1="6" x2="6" y2="18"></line>
            <line x1="6" y1="6" x2="18" y2="18"></line>
          </svg>
        </button>

        <h3 className="ekyc-required-title">Yêu Cầu Xác Thực Danh Tính</h3>
        <p className="ekyc-required-desc">
          {isSubscriptionContext
            ? 'Để đăng ký gói dịch vụ và thanh toán trên CANi, bạn cần hoàn tất xác thực danh tính (CCCD & khuôn mặt).'
            : 'Để tạo sự kiện, điều phối ca làm và đăng tuyển nhân sự trên CANi, bạn cần hoàn tất xác thực danh tính (CCCD & khuôn mặt).'}
        </p>

        <div className="ekyc-status-pill-box">
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '0.35rem' }}>
            <strong style={{ margin: 0 }}>Trạng thái tài khoản:</strong>
            <span style={{
              fontSize: '0.75rem',
              fontWeight: 700,
              padding: '0.2rem 0.55rem',
              borderRadius: '9999px',
              backgroundColor: statusInfo.badgeBg,
              color: statusInfo.badgeColor,
            }}>
              {statusInfo.title}
            </span>
          </div>
          <span>{statusInfo.desc}</span>
        </div>

        <div className="ekyc-required-actions">
          <button
            type="button"
            className="ekyc-btn-dismiss"
            onClick={onClose}
          >
            Để sau
          </button>
          <button
            type="button"
            className="ekyc-btn-primary"
            onClick={() => {
              onClose();
              if (onNavigateToEkyc) onNavigateToEkyc();
            }}
          >
            <span>Xác Thực Danh Tính Ngay</span>
          </button>
        </div>
      </div>
    </div>
  );
}

