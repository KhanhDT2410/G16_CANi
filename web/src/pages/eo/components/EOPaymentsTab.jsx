import { useState, useMemo, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { ChevronLeft, ChevronRight, RefreshCw, X } from 'lucide-react';
import DisputeResolutionDetailModal from './DisputeResolutionDetailModal';
import { resolveAssetUrl } from '../utils/resolveAssetUrl';
import { resolveMediaUrlAsync } from '../../../services/mediaService';
import { formatVndWhole } from '../utils/eventHelpers';

function PaymentStatusBadge({ payment, isDisputeActive, isDisputeResolved }) {
  if (isDisputeResolved) {
    return (
      <div>
        <span className="payment-status-badge badge-resolved">Đã phân xử</span>
        {payment.disputeOutcome === 'EO_FAULT' && <div className="dispute-outcome-pill pill-eo-fault">Lỗi Nhà tổ chức</div>}
        {payment.disputeOutcome === 'WORKER_FAULT' && <div className="dispute-outcome-pill pill-worker-fault">Lỗi Nhân sự</div>}
        {payment.disputeOutcome === 'PARTIAL' && <div className="dispute-outcome-pill pill-partial">Chia sẻ 2 bên</div>}
        {payment.disputeOutcome === 'UNVERIFIED' && <div className="dispute-outcome-pill pill-unverified">Không xác minh</div>}
        {payment.disputeOutcome === 'UPHOLD' && <div className="dispute-outcome-pill">Giữ nguyên kết quả</div>}
      </div>
    );
  }
  if (isDisputeActive) return <span className="payment-status-badge badge-disputed">Đang tranh chấp</span>;
  if (payment.status === 'CONFIRMED_FULL') return <span className="payment-status-badge badge-confirmed">Đã hoàn tất</span>;
  if (payment.status === 'DECLARED_PENDING_WORKER') return <span className="payment-status-badge badge-pending">Chờ nhân sự xác nhận</span>;
  if (payment.status === 'CONFIRMED_PARTIAL') return <span className="payment-status-badge badge-partial">Xác nhận một phần</span>;
  if (payment.status === 'UNVERIFIED') return <span className="payment-status-badge badge-unverified">Chưa xác minh</span>;
  return <span className="payment-status-badge badge-unpaid">Chưa khai báo</span>;
}

function PaymentActions({
  payment, isDisputeActive, isDisputeResolved, onViewDispute, onNavigateToDisputes, onOpenDisputeModal,
}) {
  const assignmentStatus = String(payment.assignmentStatus || '').toUpperCase();
  const isNoShowOrCancelled = assignmentStatus === 'NO_SHOW' || assignmentStatus === 'CANCELLED';
  const isNotDeclaredWithoutCheckin =
    (!payment.status || payment.status === 'NOT_DECLARED') &&
    (
      isNoShowOrCancelled ||
      (assignmentStatus && assignmentStatus !== 'CHECKED_IN' && assignmentStatus !== 'COMPLETED') ||
      (Object.prototype.hasOwnProperty.call(payment, 'checkinTime') && !payment.checkinTime)
    );
  const canOpenDispute = !isNoShowOrCancelled && !isNotDeclaredWithoutCheckin;

  return (
    <div className="eo-payments-actions-cell">
      {isDisputeActive && (
        <>
          <button type="button" className="btn-dispute-track" onClick={() => onViewDispute(payment)}>
            Theo dõi tranh chấp
          </button>
          {onNavigateToDisputes && (
            <button type="button" className="btn-dispute-nav" onClick={() => onNavigateToDisputes(payment.disputeId || payment.assignmentId)}>
              Nhắn hỗ trợ
            </button>
          )}
        </>
      )}
      {isDisputeResolved && (
        <>
          <button type="button" className="btn-dispute-result" onClick={() => onViewDispute(payment)}>
            Xem kết quả
          </button>
          {onNavigateToDisputes && payment.disputeId && (
            <button type="button" className="btn-dispute-nav" onClick={() => onNavigateToDisputes(payment.disputeId)}>
              Mở hồ sơ
            </button>
          )}
        </>
      )}
      {!isDisputeActive && !isDisputeResolved && canOpenDispute && (
        <button
          type="button"
          className="eo-btn-claim-danger"
          onClick={() => onOpenDisputeModal && onOpenDisputeModal(payment)}
        >
          Khiếu nại
        </button>
      )}
      {!isDisputeActive && !isDisputeResolved && !canOpenDispute && (
        <span style={{ fontSize: '0.78rem', color: '#94a3b8' }}>—</span>
      )}
    </div>
  );
}

export default function EOPaymentsTab({
  payments = [],
  events = [],
  loading = false,
  error = null,
  onRefresh,
  onOpenDisputeModal,
  onNavigateToDisputes,
}) {
  const [selectedDisputePayment, setSelectedDisputePayment] = useState(null);
  const [previewImage, setPreviewImage] = useState(null);
  const [eventFilter, setEventFilter] = useState('ALL');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [currentPage, setCurrentPage] = useState(1);
  const pageSize = 15;

  useEffect(() => {
    setCurrentPage(1);
  }, [eventFilter, statusFilter]);

  const filteredPayments = useMemo(() => {
    return payments.filter((p) => {
      if (eventFilter !== 'ALL' && p.eventId !== eventFilter) return false;
      if (statusFilter === 'ALL') return true;
      const isDisputeActive = p.status === 'DISPUTED' ||
        (p.disputeStatus && !['RESOLVED', 'UNVERIFIED', 'FINAL_RESOLVED'].includes(p.disputeStatus));
      if (statusFilter === 'DISPUTED') return isDisputeActive;
      return p.status === statusFilter;
    });
  }, [payments, eventFilter, statusFilter]);

  const totalPages = Math.max(1, Math.ceil(filteredPayments.length / pageSize));
  const safePage = Math.min(Math.max(1, currentPage), totalPages);
  const paginatedPayments = filteredPayments.slice((safePage - 1) * pageSize, safePage * pageSize);

  return (
    <section className="eo-payments-section animate-fade-in-up">
      <div className="eo-payments-header-card">
        <div>
          <h3 className="eo-payments-title">
            Danh sách trả lương
          </h3>
          <p className="eo-payments-subtitle">
            Trả lương trong chi tiết từng ca.
          </p>
        </div>
        <div className="eo-payments-toolbar">
          <select
            className="filter-select"
            value={eventFilter}
            onChange={(e) => setEventFilter(e.target.value)}
            aria-label="Lọc theo sự kiện"
          >
            <option value="ALL">Tất cả sự kiện</option>
            {events.map((evt) => (
              <option key={evt.eventId} value={evt.eventId}>
                {evt.name}
              </option>
            ))}
          </select>
          <select
            className="filter-select"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            aria-label="Lọc theo trạng thái thanh toán"
          >
            <option value="ALL">Tất cả trạng thái</option>
            <option value="NOT_DECLARED">Chưa khai báo</option>
            <option value="DECLARED_PENDING_WORKER">Chờ nhân sự xác nhận</option>
            <option value="CONFIRMED_FULL">Đã hoàn tất</option>
            <option value="CONFIRMED_PARTIAL">Xác nhận một phần</option>
            <option value="UNVERIFIED">Chưa xác minh (quá 7 ngày)</option>
            <option value="DISPUTED">Đang tranh chấp</option>
          </select>
          {onRefresh && (
            <button
              type="button"
              className="eo-btn-secondary"
              onClick={onRefresh}
              disabled={loading}
            >
              <RefreshCw size={14} />
              <span>{loading ? 'Đang tải...' : 'Làm mới'}</span>
            </button>
          )}
        </div>
      </div>

      <div className="eo-table-container">
        <table className="eo-table">
          <thead>
            <tr>
              <th>Nhân sự</th>
              <th>Vị trí / ca</th>
              <th>Lương đã khai báo</th>
              <th>Cách trả</th>
              <th>Mã giao dịch / biên lai</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr><td colSpan={7} style={{ textAlign: 'center', padding: '2.5rem 1rem', color: '#64748b' }}>Đang tải dữ liệu thanh toán...</td></tr>
            ) : error ? (
              <tr>
                <td colSpan={7} style={{ textAlign: 'center', padding: '2.5rem 1rem', color: '#dc2626', fontWeight: 600 }}>
                  <div>{error}</div>
                  {onRefresh && (
                    <button type="button" onClick={onRefresh} style={{ marginTop: '0.6rem', background: '#fee2e2', color: '#b91c1c', border: '1px solid #fca5a5', borderRadius: 6, padding: '0.35rem 0.9rem', fontWeight: 700, cursor: 'pointer' }}>
                      Thử lại
                    </button>
                  )}
                </td>
              </tr>
            ) : filteredPayments.length === 0 ? (
              <tr>
                <td colSpan={7} style={{ textAlign: 'center', padding: '2.75rem 1rem', color: '#64748b' }}>
                  <div style={{ fontWeight: 700, color: '#334155', marginBottom: '0.35rem' }}>
                    {payments.length === 0
                      ? 'Chưa có nhân sự trong danh sách trả lương'
                      : 'Không có khoản thanh toán phù hợp bộ lọc'}
                  </div>
                  <div style={{ fontSize: '0.84rem' }}>
                    {payments.length === 0
                      ? 'Khoản thanh toán sẽ tự động được tạo khi nhân sự điểm danh vào ca làm việc.'
                      : 'Thử chọn lại sự kiện hoặc trạng thái khác để xem các khoản thanh toán hiện có.'}
                  </div>
                </td>
              </tr>
            ) : (
              paginatedPayments.map((p) => {
                const isDisputeResolved = ['RESOLVED', 'UNVERIFIED', 'FINAL_RESOLVED'].includes(p.disputeStatus);
                const isDisputeActive = !isDisputeResolved && (p.status === 'DISPUTED' || Boolean(p.disputeStatus));
                return (
                  <tr key={p.paymentId}>
                    <td>{p.workerName}</td>
                    <td>
                      <div style={{ fontWeight: 600, color: '#0f172a' }}>{p.jobType || 'Nhân sự sự kiện'}</div>
                      {p.eventName && (
                        <div style={{ fontSize: '0.75rem', color: '#64748b', marginTop: 2 }}>{p.eventName}</div>
                      )}
                    </td>
                    <td>
                      {p.declaredAmount > 0 ? formatVndWhole(p.declaredAmount) : '—'}
                    </td>
                    <td>{p.paymentMethod === 'BANK_TRANSFER' ? 'Chuyển khoản' : p.paymentMethod === 'CASH' ? 'Tiền mặt' : 'Chưa xác định'}</td>
                    <td style={{ fontSize: '0.82rem', color: '#475569' }}>
                      <div>{p.externalRef || 'Chưa có'}</div>
                      <div style={{ display: 'flex', gap: 4, flexWrap: 'wrap', marginTop: 4 }}>
                        {p.paymentProofUrl && (
                          <button
                            type="button"
                            className="eo-btn-mini-outline is-info"
                            onClick={async () => {
                              const resolved = await resolveMediaUrlAsync(p.paymentProofUrl, resolveAssetUrl);
                              setPreviewImage({
                                url: resolved,
                                title: `Chứng từ thanh toán cho ${p.workerName}${p.externalRef ? ' (' + p.externalRef + ')' : ''}`,
                              });
                            }}
                          >
                            Xem chứng từ
                          </button>
                        )}
                      </div>
                    </td>
                    <td>
                      <PaymentStatusBadge payment={p} isDisputeActive={isDisputeActive} isDisputeResolved={isDisputeResolved} />
                    </td>
                    <td>
                      <PaymentActions
                        payment={p}
                        isDisputeActive={isDisputeActive}
                        isDisputeResolved={isDisputeResolved}
                        onViewDispute={setSelectedDisputePayment}
                        onNavigateToDisputes={onNavigateToDisputes}
                        onOpenDisputeModal={onOpenDisputeModal}
                      />
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>

      {filteredPayments.length > pageSize && (
        <div className="ev-pagination-bar eo-payments-pagination">
          <span className="ev-pagination-summary">
            Hiển thị <strong>{(safePage - 1) * pageSize + 1}–{Math.min(safePage * pageSize, filteredPayments.length)}</strong> / <strong>{filteredPayments.length}</strong> khoản thanh toán
          </span>
          <div className="ev-pagination-controls">
            <button type="button" className="ev-page-btn" disabled={safePage <= 1} onClick={() => setCurrentPage(safePage - 1)}>
              <ChevronLeft size={14} />
              <span>Trước</span>
            </button>
            <span style={{ fontSize: '0.8rem', color: '#475569', padding: '0 0.5rem', fontWeight: 600 }}>
              Trang {safePage} / {totalPages}
            </span>
            <button type="button" className="ev-page-btn" disabled={safePage >= totalPages} onClick={() => setCurrentPage(safePage + 1)}>
              <span>Sau</span>
              <ChevronRight size={14} />
            </button>
          </div>
        </div>
      )}

      <DisputeResolutionDetailModal
        isOpen={Boolean(selectedDisputePayment)}
        payment={selectedDisputePayment}
        onClose={() => setSelectedDisputePayment(null)}
        onNavigateToDisputes={onNavigateToDisputes}
      />

      {previewImage && typeof document !== 'undefined' && createPortal(
        <div className="eo-lightbox-overlay" onClick={() => setPreviewImage(null)}>
          <div className="eo-lightbox-title">{previewImage.title}</div>
          <img
            src={previewImage.url}
            alt={previewImage.title}
            className="eo-lightbox-img"
            onClick={(e) => e.stopPropagation()}
          />
          <button
            type="button"
            className="eo-lightbox-close"
            onClick={() => setPreviewImage(null)}
          >
            <X size={15} />
            <span>Đóng ảnh</span>
          </button>
        </div>,
        document.body
      )}
    </section>
  );
}
