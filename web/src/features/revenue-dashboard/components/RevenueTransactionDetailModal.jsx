import React from 'react';
import { createPortal } from 'react-dom';
import { formatCurrency, formatDateTime, TRANSACTION_STATUS_LABELS } from '../types/revenue.constants';

export const RevenueTransactionDetailModal = ({ transaction, payosSummary, vnpaySummary, onClose }) => {
  if (!transaction || typeof document === 'undefined') return null;

  const isPackage = transaction.transactionType === 'PACKAGE_SALE';
  const gateway = transaction.gatewayName || (isPackage ? 'PayOS' : 'Direct Transfer');

  return createPortal(
    <div
      style={{
        position: 'fixed',
        inset: 0,
        backgroundColor: 'rgba(15, 23, 42, 0.6)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        zIndex: 100000,
        padding: '1rem',
      }}
      onClick={onClose}
    >
      <div
        style={{
          width: '100%',
          maxWidth: '580px',
          background: '#fff',
          borderRadius: '14px',
          boxShadow: '0 20px 25px -5px rgba(0, 0, 0, 0.15)',
          overflow: 'hidden',
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ padding: '1.1rem 1.4rem', borderBottom: '1px solid #e2e8f0', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <h3 style={{ margin: 0, fontSize: '1.05rem', fontWeight: 800, color: '#0f172a' }}>
            Chi tiết kiểm tra giao dịch
          </h3>
          <button
            type="button"
            onClick={onClose}
            style={{ background: 'transparent', border: 'none', fontSize: '1.2rem', cursor: 'pointer', color: '#64748b' }}
          >
            ✕
          </button>
        </div>

        <div style={{ padding: '1.25rem 1.4rem', display: 'flex', flexDirection: 'column', gap: '0.65rem', fontSize: '0.88rem' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span style={{ color: '#64748b' }}>Mã giao dịch:</span>
            <strong style={{ color: '#0f172a', fontFamily: 'monospace' }}>{transaction.id}</strong>
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span style={{ color: '#64748b' }}>Loại giao dịch:</span>
            <strong>{isPackage ? 'Mua gói dịch vụ (Subscription)' : 'Chi trả thù lao trực tiếp'}</strong>
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span style={{ color: '#64748b' }}>Cổng / Kênh thanh toán:</span>
            <strong>{gateway} ({transaction.paymentMethod || 'Chuyển khoản'})</strong>
          </div>
          {transaction.externalRef && (
            <div style={{ display: 'flex', justifyContent: 'space-between' }}>
              <span style={{ color: '#64748b' }}>Mã tham chiếu (Reference / OrderCode):</span>
              <strong>{transaction.externalRef}</strong>
            </div>
          )}
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span style={{ color: '#64748b' }}>Ban tổ chức:</span>
            <strong>{transaction.organizerName || '—'}</strong>
          </div>
          {!isPackage && (
            <div style={{ display: 'flex', justifyContent: 'space-between' }}>
              <span style={{ color: '#64748b' }}>Nhân sự thụ hưởng:</span>
              <strong>{transaction.workerName || '—'}</strong>
            </div>
          )}
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span style={{ color: '#64748b' }}>Số tiền giao dịch:</span>
            <strong style={{ color: '#1d4ed8', fontSize: '1rem' }}>{formatCurrency(transaction.amount)}</strong>
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span style={{ color: '#64748b' }}>Trạng thái:</span>
            <span className="rev-badge status-disputed">
              {TRANSACTION_STATUS_LABELS[transaction.status] || transaction.status}
            </span>
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span style={{ color: '#64748b' }}>Thời gian ghi nhận:</span>
            <span>{formatDateTime(transaction.createdAt)}</span>
          </div>

          {transaction.flagReason && (
            <div style={{ marginTop: '0.4rem', padding: '0.75rem', background: '#fef2f2', border: '1px solid #fecaca', borderRadius: '8px', color: '#991b1b' }}>
              <strong>Cảnh báo về giao dịch:</strong> {transaction.flagReason}
            </div>
          )}

          {(payosSummary || vnpaySummary) && (
            <div style={{ marginTop: '0.5rem', padding: '0.75rem', background: '#f8fafc', border: '1px solid #e2e8f0', borderRadius: '8px', fontSize: '0.82rem' }}>
              <div style={{ fontWeight: 700, marginBottom: '4px', color: '#334155' }}>Tóm tắt Cổng Thanh Toán Kỳ Hiện Tại:</div>
              {payosSummary && (
                <div>
                  • <strong>PayOS:</strong> {payosSummary.totalTransactions} giao dịch ({formatCurrency(payosSummary.totalAmount)}) — Thành công: {payosSummary.confirmedCount}, Cảnh báo: {payosSummary.flaggedCount}
                </div>
              )}
              {vnpaySummary && (
                <div style={{ marginTop: '2px' }}>
                  • <strong>Kiểm tra giao dịch VNPay:</strong> {vnpaySummary.totalTransactions} giao dịch ({formatCurrency(vnpaySummary.totalAmount)}) — Xác nhận: {vnpaySummary.confirmedCount}, Cảnh báo: {vnpaySummary.flaggedCount}
                </div>
              )}
            </div>
          )}
        </div>

        <div style={{ padding: '0.9rem 1.4rem', borderTop: '1px solid #e2e8f0', display: 'flex', justifyContent: 'flex-end' }}>
          <button
            type="button"
            onClick={onClose}
            style={{ padding: '0.5rem 1.15rem', borderRadius: '8px', border: '1px solid #cbd5e1', background: '#fff', fontWeight: 600, cursor: 'pointer' }}
          >
            Đóng
          </button>
        </div>
      </div>
    </div>,
    document.body
  );
};

export default RevenueTransactionDetailModal;
