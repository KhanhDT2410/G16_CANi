import React, { useEffect, useMemo } from 'react';
import { createPortal } from 'react-dom';
import { formatVndWhole, getDynamicShiftStatus } from '../utils/eventHelpers';
import { computeShiftEndSummary, formatHoursVi } from '../utils/wageCalculationHelpers';
import { formatTimeShort } from './shift-workspace/shiftWorkspaceHelpers';

const cardStyle = {
  background: '#f8fafc',
  border: '1px solid #e2e8f0',
  borderRadius: '10px',
  padding: '0.75rem 0.9rem',
  display: 'flex',
  flexDirection: 'column',
  gap: '0.25rem',
};

/**
 * Màn hình / Modal Tổng kết Kết thúc Ca cho Ban tổ chức.
 */
export default function ShiftEndSummaryModal({
  isOpen,
  onClose,
  shift,
  event,
  attendanceList = [],
  onOpenWorkerDetail,
  onOpenPaymentQueue,
}) {
  useEffect(() => {
    if (!isOpen) return undefined;
    const prev = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const onKeyDown = (e) => {
      if (e.key === 'Escape') onClose?.();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.body.style.overflow = prev;
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [isOpen, onClose]);

  const summary = useMemo(
    () => computeShiftEndSummary({ shift, attendanceList }),
    [shift, attendanceList]
  );

  if (!isOpen || !shift) return null;

  const dynStatus = getDynamicShiftStatus(shift, event?.status);
  const kpiCards = [
    {
      label: 'Nhân sự hoàn thành / Tổng chốt',
      value: `${summary.completedCount}/${summary.totalConfirmed}`,
      sub:
        summary.notCheckedInCount > 0
          ? `Vắng / hủy: ${summary.noShowCount} · Chưa vào ca: ${summary.notCheckedInCount}`
          : `Vắng mặt không báo trước: ${summary.noShowCount}`,
    },
    {
      label: 'Tổng giờ làm thực tế',
      value: `${formatHoursVi(summary.totalActualHours)} giờ`,
      sub: `Kế hoạch: ${formatHoursVi(summary.totalPlannedHours)} giờ`,
    },
    {
      label: 'Tổng thù lao thực tính theo giờ',
      value: formatVndWhole(summary.totalActualPay),
      sub: `Dự kiến: ${formatVndWhole(summary.totalPlannedPay)}`,
    },
    {
      label: 'Đã thanh toán / Đã đánh giá',
      value: `${summary.paidCount}/${summary.eligibleCount} trả · ${summary.reviewedCount}/${summary.eligibleCount} đánh giá`,
      sub: `Đã ghi nhận số tiền trả: ${formatVndWhole(summary.totalDeclaredPay)}`,
    },
  ];

  return createPortal(
    <div
      className="eo-modal-overlay"
      onClick={onClose}
      style={{ position: 'fixed', inset: 0, backgroundColor: 'rgba(15, 23, 42, 0.65)', backdropFilter: 'blur(4px)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 10020, padding: '1rem' }}
    >
      <div
        className="eo-modal-box animate-scale-up"
        onClick={(e) => e.stopPropagation()}
        style={{ maxWidth: '880px', width: '100%', maxHeight: '90vh', display: 'flex', flexDirection: 'column', padding: '1.35rem', background: '#ffffff', borderRadius: '16px' }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '0.75rem', paddingBottom: '0.85rem', borderBottom: '1px solid #e2e8f0' }}>
          <div>
            <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem', flexWrap: 'wrap' }}>
              <h3 style={{ margin: 0, fontSize: '1.15rem', fontWeight: 800, color: '#0f172a' }}>
                Tổng kết ca làm: {shift.jobType}
              </h3>
              <span className={`table-status-pill ${dynStatus.colorClass || 'blue'}`}>
                <span className="status-dot-solid" />
                {dynStatus.label}
              </span>
            </div>
            <div style={{ fontSize: '0.82rem', color: '#475569', marginTop: '0.3rem' }}>
              Sự kiện: <strong>{event?.name || 'Sự kiện'}</strong> • Khung giờ ca:{' '}
              <strong>{formatTimeShort(shift.startTime)} – {formatTimeShort(shift.endTime)}</strong>
            </div>
          </div>
          <button type="button" onClick={onClose} aria-label="Đóng tổng kết ca" style={{ background: '#f1f5f9', border: 'none', borderRadius: '8px', width: 32, height: 32, cursor: 'pointer', color: '#475569', fontSize: '1rem' }}>
            ✕
          </button>
        </div>

        <div style={{ overflowY: 'auto', flex: 1, padding: '1rem 0', display: 'flex', flexDirection: 'column', gap: '1rem' }}>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(185px, 1fr))', gap: '0.75rem' }}>
            {kpiCards.map((card) => (
              <div key={card.label} style={cardStyle}>
                <span style={{ fontSize: '0.75rem', color: '#64748b', fontWeight: 600 }}>{card.label}</span>
                <strong style={{ fontSize: '1.05rem', color: '#0f172a', fontWeight: 800 }}>{card.value}</strong>
                <span style={{ fontSize: '0.73rem', color: '#475569' }}>{card.sub}</span>
              </div>
            ))}
          </div>

          <div className="table-responsive-wrapper" style={{ border: '1px solid #e2e8f0', borderRadius: '10px' }}>
            <table className="cani-modern-table" style={{ fontSize: '0.8rem' }}>
              <thead>
                <tr>
                  <th>Nhân sự</th>
                  <th>Vào → Ra</th>
                  <th>Giờ thực tế</th>
                  <th>Thực tính / Đã trả</th>
                  <th style={{ textAlign: 'right' }}>Đánh giá &amp; Xử lý</th>
                </tr>
              </thead>
              <tbody>
                {summary.rows.length === 0 ? (
                  <tr>
                    <td colSpan={5} style={{ textAlign: 'center', color: '#64748b', padding: '1.5rem' }}>
                      Chưa có dữ liệu điểm danh nhân sự cho ca làm việc này.
                    </td>
                  </tr>
                ) : (
                  summary.rows.map(({
                    assignment,
                    breakdown,
                    isNoShow,
                    isCancelled,
                    notCheckedIn,
                    hasAttended,
                    isCompleted,
                    hasDeclaredPayment,
                    declaredPay,
                    isReviewed,
                  }) => (
                    <tr key={assignment.assignmentId}>
                      <td>
                        <div style={{ fontWeight: 700, color: '#0f172a' }}>{assignment.workerName}</div>
                        {isCancelled && <span style={{ fontSize: '0.7rem', color: '#64748b', fontWeight: 600 }}>Đã hủy ca</span>}
                        {!isCancelled && isNoShow && <span style={{ fontSize: '0.7rem', color: '#dc2626', fontWeight: 600 }}>Vắng mặt không báo trước</span>}
                        {notCheckedIn && <span style={{ fontSize: '0.7rem', color: '#64748b', fontWeight: 600 }}>Chưa điểm danh vào ca</span>}
                        {hasAttended && !isCompleted && <span style={{ fontSize: '0.7rem', color: '#b45309', fontWeight: 600 }}>Chưa điểm danh kết ca</span>}
                      </td>
                      <td>{formatTimeShort(assignment.checkinTime)} → {formatTimeShort(assignment.checkoutTime)}</td>
                      <td>
                        {!hasAttended ? '0 giờ' : `${formatHoursVi(breakdown.actualHours)} giờ`}
                        {hasAttended && breakdown.isEstimatedFromCheckin && <span style={{ display: 'block', fontSize: '0.69rem', color: '#b45309' }}>Tạm tính đến hiện tại</span>}
                      </td>
                      <td>
                        {!hasAttended && !hasDeclaredPayment ? (
                          <>
                            <div style={{ fontWeight: 700, color: '#64748b' }}>{formatVndWhole(0)}</div>
                            <div style={{ fontSize: '0.72rem', color: '#94a3b8' }}>Không phát sinh</div>
                          </>
                        ) : (
                          <>
                            <div style={{ fontWeight: 700, color: '#0f172a' }}>{formatVndWhole(breakdown.actualPay)}</div>
                            <div style={{ fontSize: '0.72rem', color: declaredPay != null ? '#059669' : '#64748b' }}>
                              Đã trả: {declaredPay != null ? formatVndWhole(declaredPay) : 'Chưa trả'}
                            </div>
                          </>
                        )}
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <div style={{ display: 'inline-flex', alignItems: 'center', gap: '0.45rem', flexWrap: 'wrap', justifyContent: 'flex-end' }}>
                          <span className={`table-status-pill ${!hasAttended ? 'gray' : isReviewed ? 'green' : 'yellow'}`}>
                            <span className="status-dot-solid" />
                            {isNoShow ? 'Miễn đánh giá' : notCheckedIn ? 'Chưa vào ca' : isReviewed ? 'Đã đánh giá' : 'Chưa đánh giá'}
                          </span>
                          {onOpenWorkerDetail && hasAttended && (!isReviewed || !hasDeclaredPayment) && (
                            <button type="button" className="eo-btn-secondary" style={{ fontSize: '0.72rem', padding: '0.25rem 0.6rem' }} onClick={() => onOpenWorkerDetail(assignment)}>
                              Xử lý nhanh
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>

        <div className="eo-modal-footer" style={{ paddingTop: '0.85rem', borderTop: '1px solid #e2e8f0', display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', flexWrap: 'wrap' }}>
          <button type="button" className="eo-btn-secondary" onClick={onClose}>Đóng</button>
          {summary.unpaidEligibleAssignments.length > 0 && onOpenPaymentQueue && (
            <button type="button" className="eo-btn-secondary" style={{ color: '#1d4ed8', borderColor: '#bfdbfe' }} onClick={() => onOpenPaymentQueue(summary.unpaidEligibleAssignments)}>
              Thanh toán nối tiếp ({summary.unpaidEligibleAssignments.length})
            </button>
          )}
        </div>
      </div>
    </div>,
    document.body
  );
}
