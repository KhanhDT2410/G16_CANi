import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { eoService } from '../../../services/eoService';
import { DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM } from '../../../utils/shiftRecruitmentRadius';
import { hasActiveMatchingQuota } from '../utils/eventHelpers';
import { formatSubscriptionPlanDisplay } from '../utils/subscriptionHelpers';

/**
 * PublishEventModal
 * Modal xác nhận xuất bản sự kiện & kích hoạt Matching Engine theo mô hình GÓI CƯỚC (Subscription Quota)
 * ĐÃ LOẠI BỎ hoàn toàn cơ chế tính phí lắt nhắt theo đầu người (3.000đ/slot).
 */
const PublishEventModal = ({
  isOpen,
  onClose,
  onExecutePublish,
  onSwitchToInvitePublish,
  event,
}) => {
  const navigate = useNavigate();
  const [currentSub, setCurrentSub] = useState(null);
  const [loadingSub, setLoadingSub] = useState(false);
  const [switchingInvite, setSwitchingInvite] = useState(false);

  useEffect(() => {
    if (isOpen) {
      setLoadingSub(true);
      eoService.getCurrentSubscription()
        .then((res) => {
          setCurrentSub(res || null);
        })
        .catch((err) => {
          console.warn('Không thể lấy thông tin gói cước hiện tại:', err);
          setCurrentSub(null);
        })
        .finally(() => {
          setLoadingSub(false);
        });
    }
  }, [isOpen]);

  if (!isOpen || !event) return null;

  const totalWorkers = event.totalRequiredWorkers || 0;
  const totalShifts = event.totalShifts || 0;
  const totalCost = event.totalEstimatedCost || 0;

  const isInviteMode = String(event.mode || '').toUpperCase() === 'INVITE';
  const remainingQuota = currentSub?.remainingEvents ?? 0;
  const hasActiveQuota = hasActiveMatchingQuota(currentSub);
  const isOutOfQuota = !isInviteMode && currentSub && currentSub.subscriptionId && (remainingQuota <= 0 || currentSub.status === 'EXPIRED');
  const hasNoPlan = !isInviteMode && (!currentSub || !currentSub.subscriptionId);
  const planName = formatSubscriptionPlanDisplay(currentSub);
  const wageReviewBlockedShifts = (event.shifts || []).filter(
    (s) => s?.status !== 'CANCELLED' && s?.status !== 'SUSPENDED' && s?.wageReview && s.wageReview.status !== 'APPROVED'
  );
  const isWageReviewBlocked = wageReviewBlockedShifts.length > 0;

  return (
    <div className="eo-modal-overlay">
      <div className="eo-modal-box publish-modal-box animate-fade-in-up" style={{ maxWidth: '620px' }}>
        <div className="publish-modal-header">
          <div>
            <h3 style={{ fontSize: '1.2rem', fontWeight: 700, color: '#0f172a', margin: '0 0 0.25rem' }}>
              Xác nhận đăng tuyển sự kiện
            </h3>
            <p style={{ margin: 0, fontSize: '0.875rem', color: '#64748b' }}>
              Hệ thống CANi sẽ tự động kết nối và đề xuất nhân sự phù hợp theo bán kính
            </p>
          </div>
        </div>

        {/* 1. Tóm tắt sự kiện */}
        <div style={{ marginBottom: '1.25rem' }}>
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              marginBottom: '0.75rem',
            }}
          >
            <span style={{ fontSize: '1.05rem', fontWeight: 700, color: '#1e293b' }}>
              {event.name}
            </span>
            <span
              style={{
                backgroundColor: '#f1f5f9',
                color: '#475569',
                padding: '0.2rem 0.5rem',
                borderRadius: '6px',
                fontSize: '0.75rem',
                fontWeight: 600,
              }}
            >
              {totalShifts} ca làm việc
            </span>
          </div>

          <div
            style={{
              backgroundColor: '#f8fafc',
              border: '1px solid #e2e8f0',
              borderRadius: '10px',
              padding: '1rem',
            }}
          >
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, 1fr)', gap: '1rem' }}>
              <div>
                <div style={{ fontSize: '0.8rem', color: '#64748b', marginBottom: '0.25rem' }}>
                  Tổng nhân sự cần tuyển:
                </div>
                <div style={{ fontSize: '1.1rem', fontWeight: 700, color: '#0f172a' }}>
                  {totalWorkers} <span style={{ fontSize: '0.85rem', fontWeight: 500, color: '#64748b' }}>người</span>
                </div>
              </div>
              <div>
                <div style={{ fontSize: '0.8rem', color: '#64748b', marginBottom: '0.25rem' }}>
                  Chi phí nhân sự dự kiến:
                </div>
                <div style={{ fontSize: '1.1rem', fontWeight: 700, color: '#2563eb' }}>
                  {new Intl.NumberFormat('vi-VN').format(totalCost)} <span style={{ fontSize: '0.85rem', fontWeight: 500 }}>VNĐ</span>
                </div>
              </div>
            </div>

            <div
              style={{
                marginTop: '0.75rem',
                paddingTop: '0.75rem',
                borderTop: '1px solid #f1f5f9',
                fontSize: '0.8rem',
                color: '#64748b',
                display: 'flex',
                alignItems: 'center',
                gap: '0.5rem',
              }}
            >
              <div style={{ color: '#64748b' }}>
                (Ban tổ chức thanh toán trực tiếp cho nhân sự sau khi kết thúc ca làm việc)
              </div>
            </div>
          </div>
        </div>

        {/* 2. Trạng thái Hạn mức Gói Cước & Chính sách Khuyến Mãi */}
        <div style={{ marginBottom: '1.5rem' }}>
          {loadingSub ? (
            <div style={{ padding: '1rem', textAlign: 'center', color: '#64748b', fontSize: '0.875rem' }}>
              Đang kiểm tra số lượt đăng tuyển còn lại...
            </div>
          ) : isInviteMode ? (
            /* TRƯỜNG HỢP 0: SỰ KIỆN CHẾ ĐỘ MỜI NGƯỜI -> 100% MIỄN PHÍ, KHÔNG TRỪ QUOTA */
            <div
              style={{
                backgroundColor: '#f0fdf4',
                border: '1px solid #bbf7d0',
                borderRadius: '12px',
                padding: '1.15rem',
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.5rem' }}>
                <span
                  style={{
                    backgroundColor: '#dcfce7',
                    color: '#166534',
                    fontSize: '0.775rem',
                    fontWeight: 700,
                    padding: '0.25rem 0.65rem',
                    borderRadius: '20px',
                    textTransform: 'uppercase',
                  }}
                >
                  CHẾ ĐỘ MỜI TRỰC TIẾP (MIỄN PHÍ)
                </span>
                <span style={{ fontSize: '0.85rem', color: '#15803d', fontWeight: 600 }}>
                  Không dùng lượt đăng tuyển trong gói
                </span>
              </div>
              <p style={{ margin: '0.5rem 0 0', fontSize: '0.85rem', color: '#374151', lineHeight: 1.5 }}>
                Với chế độ <strong>Mời trực tiếp</strong>, bạn tự gửi lời mời cho nhân sự mình chọn, hoàn toàn miễn phí và không trừ lượt trong gói.
              </p>
              <div style={{ marginTop: '0.5rem', fontSize: '0.775rem', color: '#16a34a', fontWeight: 600 }}>
                Miễn phí tìm kiếm và mời nhân sự không giới hạn.
              </div>
            </div>
          ) : hasActiveQuota ? (
            /* TRƯỜNG HỢP 1: ĐANG CÓ GÓI HỘI VIÊN VÀ CÒN LƯỢT */
            <div
              style={{
                backgroundColor: '#f0fdf4',
                border: '1px solid #bbf7d0',
                borderRadius: '12px',
                padding: '1.15rem',
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.5rem' }}>
                <span
                  style={{
                    backgroundColor: '#dcfce7',
                    color: '#166534',
                    fontSize: '0.775rem',
                    fontWeight: 700,
                    padding: '0.25rem 0.65rem',
                    borderRadius: '4px',
                    textTransform: 'uppercase',
                  }}
                >
                  Đang dùng: {planName}
                </span>
                <span style={{ fontSize: '0.85rem', color: '#15803d', fontWeight: 600 }}>
                  Còn {remainingQuota} lượt đăng tuyển
                </span>
              </div>
              <p style={{ margin: '0.5rem 0 0', fontSize: '0.85rem', color: '#374151', lineHeight: 1.5 }}>
                Khi bạn xác nhận, CANi dùng <strong>1 lượt đăng tuyển</strong> trong gói để tìm nhân sự theo bán kính của từng ca. Bán kính mặc định là {DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM} km.
              </p>
              <div style={{ marginTop: '0.5rem', fontSize: '0.775rem', color: '#16a34a', fontWeight: 600 }}>
                Bao gồm tự động tìm nhân sự phù hợp, hiển thị trên bản đồ việc làm và hỗ trợ tìm người thay thế.
              </div>
            </div>
          ) : isOutOfQuota ? (
            /* TRƯỜNG HỢP 2: HẾT LƯỢT SỰ KIỆN TRONG GÓI -> THÔNG BÁO VÀ CHUYỂN HƯỚNG MUA GÓI */
            <div
              style={{
                backgroundColor: '#fffbeb',
                border: '1px solid #fde68a',
                borderRadius: '12px',
                padding: '1.15rem',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', marginBottom: '0.5rem' }}>
                <span style={{ fontSize: '0.9rem', fontWeight: 700, color: '#b45309' }}>
                  Đã hết lượt đăng tuyển
                </span>
              </div>
              <p style={{ margin: '0.25rem 0 0.5rem', fontSize: '0.85rem', color: '#92400e', lineHeight: 1.5 }}>
                Bạn đã dùng hết lượt đăng tuyển trong gói ({currentSub?.eventsUsed || 0}/{currentSub?.maxEvents || 0} lượt). Vào mục <strong>Gói dịch vụ</strong> để nâng cấp và tiếp tục dùng tính năng ghép ca tự động.
              </p>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginTop: '0.75rem', paddingTop: '0.75rem', borderTop: '1px dashed #fcd34d' }}>
                <span style={{ fontSize: '0.8rem', color: '#78350f' }}>
                  Gói dịch vụ: <strong>{planName}</strong>
                </span>
                <span style={{ fontSize: '0.85rem', fontWeight: 700, color: '#dc2626' }}>
                  0 lượt khả dụng
                </span>
              </div>
            </div>
          ) : (
            /* TRƯỜNG HỢP 3: CHƯA CÓ GÓI DỊCH VỤ MATCHING */
            <div
              style={{
                backgroundColor: '#eff6ff',
                border: '1px solid #bfdbfe',
                borderRadius: '12px',
                padding: '1.15rem',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', marginBottom: '0.5rem' }}>
                <strong>Nhắc nhở:</strong>
                <span style={{ fontSize: '0.9rem', fontWeight: 700, color: '#1e40af' }}>
                  CẦN GÓI DỊCH VỤ TÌM NHÂN SỰ
                </span>
              </div>
              <p style={{ margin: '0.25rem 0 0.5rem', fontSize: '0.85rem', color: '#334155', lineHeight: 1.5 }}>
                Bạn cần một gói dịch vụ đang hoạt động để CANi tự tìm và đề xuất người phù hợp cho ca.
              </p>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginTop: '0.75rem', paddingTop: '0.75rem', borderTop: '1px dashed #cbd5e1' }}>
                <span style={{ fontSize: '0.8rem', color: '#64748b' }}>
                  Trạng thái: <strong>Chưa kích hoạt gói dịch vụ</strong>
                </span>
                <span style={{ fontSize: '0.85rem', fontWeight: 700, color: '#2563eb' }}>
                  Cần đăng ký gói
                </span>
              </div>
            </div>
          )}
        </div>

        {/* Footer Actions */}
        <div className="eo-modal-footer" style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.75rem', flexWrap: 'wrap' }}>
          <button
            type="button"
            className="eo-btn-secondary"
            onClick={onClose}
            disabled={switchingInvite}
            style={{ padding: '0.6rem 1.25rem', borderRadius: '8px', cursor: 'pointer' }}
          >
            Để sau
          </button>
          {!isInviteMode && (isOutOfQuota || hasNoPlan) ? (
            <>
              {onSwitchToInvitePublish && (
                <button
                  type="button"
                  className="eo-btn-secondary"
                  disabled={switchingInvite}
                  style={{
                    padding: '0.6rem 1.15rem',
                    borderRadius: '10px',
                    fontWeight: 600,
                    cursor: 'pointer',
                    color: '#15803d',
                    borderColor: '#86efac',
                    background: '#f0fdf4',
                  }}
                  onClick={async () => {
                    setSwitchingInvite(true);
                    try {
                      await onSwitchToInvitePublish(event);
                    } finally {
                      setSwitchingInvite(false);
                    }
                  }}
                >
                  <span>{switchingInvite ? 'Đang chuyển...' : 'Dùng Mời trực tiếp (Miễn phí)'}</span>
                </button>
              )}
              <button
                type="button"
                className="eo-btn-primary"
                disabled={switchingInvite}
                style={{
                  background: '#5B86E5',
                  color: '#ffffff',
                  padding: '0.6rem 1.4rem',
                  borderRadius: '10px',
                  fontWeight: 600,
                  cursor: 'pointer',
                  border: 'none',
                  display: 'flex',
                  alignItems: 'center',
                  gap: '0.5rem',
                }}
                onClick={() => {
                  onClose();
                  navigate('/eo?tab=subscription');
                }}
              >
                <span>{hasNoPlan ? 'Đăng ký gói ngay' : 'Nâng cấp gói'}</span>
              </button>
            </>
          ) : isWageReviewBlocked ? (
            <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-end', gap: '8px', width: '100%' }}>
              <div
                style={{
                  width: '100%',
                  padding: '10px 12px',
                  borderRadius: '8px',
                  background: '#fffbeb',
                  border: '1px solid #fde68a',
                  color: '#92400e',
                  fontSize: '0.84rem',
                }}
              >
                Sự kiện có ca làm việc đang chờ kiểm duyệt mức lương ({wageReviewBlockedShifts.map((s) => s.jobType).join(', ')}).
                Vui lòng hoàn tất kiểm duyệt trước khi đăng tuyển.
              </div>
              <button
                type="button"
                className="eo-btn-primary"
                disabled
                style={{
                  background: '#94a3b8',
                  color: '#ffffff',
                  padding: '0.6rem 1.4rem',
                  borderRadius: '10px',
                  fontWeight: 600,
                  cursor: 'not-allowed',
                  border: 'none',
                }}
              >
                <span>{isInviteMode ? 'Đăng tuyển (Miễn phí)' : 'Đăng tuyển (Dùng 1 lượt)'}</span>
              </button>
            </div>
          ) : (
            <button
              type="button"
              className="eo-btn-primary"
              style={{
                background: '#15803d',
                borderColor: '#166534',
                color: '#ffffff',
                padding: '0.6rem 1.4rem',
                borderRadius: '10px',
                fontWeight: 600,
                cursor: 'pointer',
                display: 'flex',
                alignItems: 'center',
                gap: '0.5rem',
              }}
              onClick={onExecutePublish}
            >
              <span>{isInviteMode ? 'Đăng tuyển (Miễn phí)' : 'Đăng tuyển (Dùng 1 lượt)'}</span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
};

export default PublishEventModal;
