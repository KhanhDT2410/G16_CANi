import { useState, useMemo, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { ChevronLeft, ChevronRight, FileText, QrCode, RefreshCw, X } from 'lucide-react';
import DisputeResolutionDetailModal from './DisputeResolutionDetailModal';
import { resolveAssetUrl, buildWorkerVietQrUrl } from '../utils/resolveAssetUrl';
import { resolveMediaUrlAsync } from '../../../services/mediaService';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';
import { showConfirm } from '../../../components/common/PromptModal';
import { roundVndAmount } from '../utils/eventHelpers';

export default function EOPaymentsTab({
  payments = [],
  events = [],
  loading = false,
  error = null,
  onRefresh,
  onOpenPaymentModal,
  onOpenDisputeModal,
  onOpenVoucherModal,
  onNavigateToDisputes,
}) {
  const [selectedDisputePayment, setSelectedDisputePayment] = useState(null);
  const [previewImage, setPreviewImage] = useState(null);
  const [eventFilter, setEventFilter] = useState('ALL');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [currentPage, setCurrentPage] = useState(1);
  const [selectedIds, setSelectedIds] = useState([]);
  const [bulkPaying, setBulkPaying] = useState(null);
  const pageSize = 15;

  useEffect(() => {
    setCurrentPage(1);
    setSelectedIds([]);
  }, [eventFilter, statusFilter]);

  const filteredPayments = useMemo(() => {
    return payments.filter((p) => {
      if (eventFilter !== 'ALL' && p.eventId !== eventFilter) return false;
      if (statusFilter === 'ALL') return true;
      const isDisputeActive = p.status === 'DISPUTED' ||
        (p.disputeStatus && p.disputeStatus !== 'RESOLVED' && p.disputeStatus !== 'FINAL_RESOLVED');
      if (statusFilter === 'DISPUTED') return isDisputeActive;
      return p.status === statusFilter;
    });
  }, [payments, eventFilter, statusFilter]);

  const totalPages = Math.max(1, Math.ceil(filteredPayments.length / pageSize));
  const safePage = Math.min(Math.max(1, currentPage), totalPages);
  const paginatedPayments = filteredPayments.slice((safePage - 1) * pageSize, safePage * pageSize);

  const selectableOnPage = paginatedPayments.filter((p) => {
    const isDisputeActive =
      p.status === 'DISPUTED' ||
      (p.disputeStatus && p.disputeStatus !== 'RESOLVED' && p.disputeStatus !== 'FINAL_RESOLVED');
    return !isDisputeActive && p.status !== 'CONFIRMED_FULL';
  });

  const allSelectableChecked =
    selectableOnPage.length > 0 && selectableOnPage.every((p) => selectedIds.includes(p.assignmentId));

  const selectedCashItems = filteredPayments.filter((p) => selectedIds.includes(p.assignmentId));

  const handleBulkCashDeclare = async () => {
    if (selectedCashItems.length === 0) return;
    const ok = await showConfirm({
      title: `Khai báo tiền mặt hàng loạt (${selectedCashItems.length} khoản)`,
      description: `Hệ thống sẽ khai báo chi trả bằng tiền mặt theo đúng thù lao thỏa thuận cho ${selectedCashItems.length} nhân sự đã chọn.`,
      confirmText: `Xác nhận ${selectedCashItems.length} khoản`,
    });
    if (!ok) return;

    let successCount = 0;
    for (let i = 0; i < selectedCashItems.length; i += 1) {
      const target = selectedCashItems[i];
      setBulkPaying({ current: i + 1, total: selectedCashItems.length });
      try {
        await eoService.declarePayment({
          assignmentId: target.assignmentId,
          declaredAmount: roundVndAmount(target.agreedAmount ?? 200000),
          paymentMethod: 'CASH',
          externalRef: `CASH-BULK-${Date.now().toString().slice(-5)}-${i + 1}`,
          paymentProofUrl: '',
        });
        successCount += 1;
      } catch {
        // continue
      }
    }
    setBulkPaying(null);
    setSelectedIds([]);
    showToast(`Đã khai báo tiền mặt ${successCount}/${selectedCashItems.length} khoản.`, successCount > 0 ? 'success' : 'error');
    onRefresh?.();
  };

  const renderStatusBadge = (p) => {
    const isDisputeResolved = p.disputeStatus === 'RESOLVED' || p.disputeStatus === 'FINAL_RESOLVED';
    const isDisputeActive = p.status === 'DISPUTED' ||
      (p.disputeStatus && p.disputeStatus !== 'RESOLVED' && p.disputeStatus !== 'FINAL_RESOLVED');

    if (isDisputeResolved) {
      return (
        <div>
          <span className="payment-status-badge badge-resolved">Đã phân xử</span>
          {p.disputeOutcome === 'EO_FAULT' && <div className="dispute-outcome-pill pill-eo-fault">Lỗi Nhà tổ chức</div>}
          {p.disputeOutcome === 'WORKER_FAULT' && <div className="dispute-outcome-pill pill-worker-fault">Lỗi Nhân sự</div>}
          {p.disputeOutcome === 'PARTIAL' && <div className="dispute-outcome-pill pill-partial">Chia sẻ 2 bên</div>}
          {p.disputeOutcome === 'UNVERIFIED' && <div className="dispute-outcome-pill pill-unverified">Không xác minh</div>}
        </div>
      );
    }
    if (isDisputeActive) return <span className="payment-status-badge badge-disputed">Đang tranh chấp</span>;
    if (p.status === 'CONFIRMED_FULL') return <span className="payment-status-badge badge-confirmed">Đã hoàn tất</span>;
    if (p.status === 'DECLARED_PENDING_WORKER') return <span className="payment-status-badge badge-pending">Chờ Nhân sự xác nhận</span>;
    if (p.status === 'CONFIRMED_PARTIAL') return <span className="payment-status-badge badge-partial">Xác nhận một phần</span>;
    if (p.status === 'UNVERIFIED') return <span className="payment-status-badge badge-unverified">Chưa xác minh</span>;
    return <span className="payment-status-badge badge-unpaid">Chưa khai báo</span>;
  };

  const renderActions = (p, isDisputeActive, isDisputeResolved) => (
    <div className="eo-payments-actions-cell">
      {isDisputeActive && (
        <>
          <button type="button" className="btn-dispute-track" onClick={() => setSelectedDisputePayment(p)}>
            Theo Dõi Tranh Chấp
          </button>
          {onNavigateToDisputes && (
            <button type="button" className="btn-dispute-nav" onClick={() => onNavigateToDisputes(p.disputeId || p.assignmentId)}>
              Đến CSKH
            </button>
          )}
        </>
      )}
      {isDisputeResolved && (
        <>
          <button type="button" className="btn-dispute-result" onClick={() => setSelectedDisputePayment(p)}>
            Xem Phán Quyết
          </button>
          {p.disputeOutcome === 'EO_FAULT' && (
            <button type="button" className="btn-declare-payment" onClick={() => onOpenPaymentModal(p)}>
              Trả Lương Bổ Sung
            </button>
          )}
        </>
      )}
      {!isDisputeActive && !isDisputeResolved && (
        <>
          {p.status !== 'CONFIRMED_FULL' && (
            <button type="button" className="btn-declare-payment" onClick={() => onOpenPaymentModal(p)}>
              Khai Báo Trả Lương
            </button>
          )}
          <button
            type="button"
            className="eo-btn-claim-danger"
            onClick={() => onOpenDisputeModal && onOpenDisputeModal(p)}
          >
            Khiếu Nại
          </button>
        </>
      )}
    </div>
  );

  return (
    <section className="eo-payments-section animate-fade-in-up">
      <div className="eo-payments-header-card">
        <div>
          <h3 className="eo-payments-title">
            Khai Báo Lương &amp; Quyết Toán Thù Lao Nhân Sự
          </h3>
          <p className="eo-payments-subtitle">
            Đối soát chấm công GPS QR, khai báo thanh toán sau ca và xuất chứng từ chi chuẩn kế toán.
          </p>
        </div>
        <div className="eo-payments-toolbar">
          <select
            className="filter-select"
            value={eventFilter}
            onChange={(e) => setEventFilter(e.target.value)}
            aria-label="Lọc theo sự kiện"
          >
            <option value="ALL">Tất cả sự kiện ({payments.length})</option>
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
            <option value="DECLARED_PENDING_WORKER">Chờ Nhân sự xác nhận</option>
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
          <button
            type="button"
            className="eo-btn-primary"
            onClick={onOpenVoucherModal}
            disabled={filteredPayments.length === 0}
            title={filteredPayments.length === 0 ? 'Cần có ít nhất 1 khoản thanh toán để xuất phiếu chi' : 'Xuất Phiếu Chi Thù Lao (PDF / In)'}
          >
            <FileText size={15} />
            <span>Xuất Phiếu Chi Thù Lao</span>
          </button>
        </div>
      </div>

      {(selectedIds.length > 0 || bulkPaying) && (
        <div className="eo-payments-bulk-bar">
          {bulkPaying ? (
            <strong className="eo-payments-bulk-label">
              Đang khai báo tiền mặt: {bulkPaying.current}/{bulkPaying.total}...
            </strong>
          ) : (
            <>
              <span className="eo-payments-bulk-label">Đã chọn {selectedIds.length} khoản thanh toán</span>
              <div className="eo-payments-actions-cell">
                <button type="button" className="eo-btn-primary" onClick={handleBulkCashDeclare}>
                  Khai báo tiền mặt ({selectedCashItems.length})
                </button>
                <button type="button" className="eo-btn-secondary" onClick={() => setSelectedIds([])}>
                  Bỏ chọn
                </button>
              </div>
            </>
          )}
        </div>
      )}

      <div className="eo-table-container">
        <table className="eo-table">
          <thead>
            <tr>
              <th style={{ width: '36px', textAlign: 'center' }}>
                <input
                  type="checkbox"
                  checked={allSelectableChecked}
                  onChange={() => {
                    const pageIds = selectableOnPage.map((p) => p.assignmentId);
                    if (allSelectableChecked) {
                      setSelectedIds((prev) => prev.filter((id) => !pageIds.includes(id)));
                    } else {
                      setSelectedIds((prev) => Array.from(new Set([...prev, ...pageIds])));
                    }
                  }}
                  aria-label="Chọn các khoản có thể khai báo trên trang"
                  style={{ width: 15, height: 15, cursor: 'pointer' }}
                />
              </th>
              <th>Mã Phân Công</th>
              <th>Nhân Sự</th>
              <th>Vị Trí / Ca</th>
              <th>Thù Lao Thỏa Thuận</th>
              <th>Đã Khai Báo</th>
              <th>Phương Thức</th>
              <th>Mã GD / Biên Lai</th>
              <th>Trạng Thái</th>
              <th>Thao Tác</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr><td colSpan={10} style={{ textAlign: 'center', padding: '2.5rem 1rem', color: '#64748b' }}>Đang tải dữ liệu thanh toán...</td></tr>
            ) : error ? (
              <tr>
                <td colSpan={10} style={{ textAlign: 'center', padding: '2.5rem 1rem', color: '#dc2626', fontWeight: 600 }}>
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
                <td colSpan={10} style={{ textAlign: 'center', padding: '2.75rem 1rem', color: '#64748b' }}>
                  <div style={{ fontWeight: 700, color: '#334155', marginBottom: '0.35rem' }}>
                    {payments.length === 0
                      ? 'Chưa có khoản thanh toán nào được ghi nhận'
                      : 'Không có khoản thanh toán phù hợp bộ lọc'}
                  </div>
                  <div style={{ fontSize: '0.84rem' }}>
                    {payments.length === 0
                      ? 'Khoản thanh toán sẽ tự động được tạo khi Nhân sự xác nhận nhận ca hoặc điểm danh làm việc.'
                      : 'Thử chọn lại sự kiện hoặc trạng thái khác để xem các khoản thanh toán hiện có.'}
                  </div>
                </td>
              </tr>
            ) : (
              paginatedPayments.map((p) => {
                const isDisputeResolved = p.disputeStatus === 'RESOLVED' || p.disputeStatus === 'FINAL_RESOLVED';
                const isDisputeActive = p.status === 'DISPUTED' ||
                  (p.disputeStatus && p.disputeStatus !== 'RESOLVED' && p.disputeStatus !== 'FINAL_RESOLVED');
                const canBulkSelect = !isDisputeActive && p.status !== 'CONFIRMED_FULL';
                const isRowSelected = selectedIds.includes(p.assignmentId);
                return (
                  <tr key={p.paymentId}>
                    <td style={{ textAlign: 'center' }}>
                      {canBulkSelect && (
                        <input
                          type="checkbox"
                          checked={isRowSelected}
                          onChange={() =>
                            setSelectedIds((prev) =>
                              prev.includes(p.assignmentId)
                                ? prev.filter((id) => id !== p.assignmentId)
                                : [...prev, p.assignmentId]
                            )
                          }
                          aria-label={`Chọn khoản thanh toán của ${p.workerName}`}
                          style={{ width: 15, height: 15, cursor: 'pointer' }}
                        />
                      )}
                    </td>
                    <td style={{ fontWeight: 600, fontFamily: 'monospace', fontSize: '0.85rem' }} title={p.assignmentId}>
                      {p.assignmentId?.length > 14 ? `${p.assignmentId.substring(0, 8)}...` : p.assignmentId}
                    </td>
                    <td>{p.workerName}</td>
                    <td>
                      <div style={{ fontWeight: 600, color: '#0f172a' }}>{p.jobType || 'Nhân sự sự kiện'}</div>
                      {p.eventName && (
                        <div style={{ fontSize: '0.75rem', color: '#64748b', marginTop: 2 }}>{p.eventName}</div>
                      )}
                    </td>
                    <td style={{ fontWeight: 600 }}>{(p.agreedAmount != null ? p.agreedAmount : 0).toLocaleString()} đ</td>
                    <td style={{ color: p.declaredAmount > 0 ? '#15803d' : '#64748b', fontWeight: 600 }}>
                      <div>{p.declaredAmount > 0 ? `${(p.declaredAmount || 0).toLocaleString()} đ` : 'Chưa trả'}</div>
                      {(p.status === 'CONFIRMED_PARTIAL' || Number(p.confirmedReceivedAmount) > 0) && (
                        <div style={{ fontSize: '0.73rem', color: '#475569', fontWeight: 500, marginTop: 2 }}>
                          Thực nhận: {(p.confirmedReceivedAmount || 0).toLocaleString()} đ
                          {Number(p.remainingAmount) > 0 && (
                            <span style={{ color: '#b45309', fontWeight: 700 }}>
                              {' '}• Thiếu: {p.remainingAmount.toLocaleString()} đ
                            </span>
                          )}
                        </div>
                      )}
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
                        {buildWorkerVietQrUrl(p) && (
                          <button
                            type="button"
                            className="eo-btn-mini-outline"
                            onClick={() => setPreviewImage({
                              url: buildWorkerVietQrUrl(p),
                              title: `Mã VietQR nhận lương của ${p.workerName}`,
                            })}
                          >
                            <QrCode size={12} />
                            <span>QR</span>
                          </button>
                        )}
                      </div>
                    </td>
                    <td>{renderStatusBadge(p)}</td>
                    <td>{renderActions(p, isDisputeActive, isDisputeResolved)}</td>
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
        onOpenPaymentDeclaration={onOpenPaymentModal}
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
