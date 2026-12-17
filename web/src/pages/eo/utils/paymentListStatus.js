const CLOSED_DISPUTE_STATUSES = ['RESOLVED', 'UNVERIFIED', 'FINAL_RESOLVED'];

export const PAYMENT_LIST_STATUSES = {
  NOT_DECLARED: { label: 'Chưa khai báo', badge: 'badge-unpaid' },
  DECLARED_PENDING_WORKER: { label: 'Chờ nhân sự xác nhận', badge: 'badge-pending' },
  CONFIRMED_FULL: { label: 'Đã hoàn tất', badge: 'badge-confirmed' },
  CONFIRMED_PARTIAL: { label: 'Xác nhận một phần', badge: 'badge-partial' },
  UNVERIFIED: { label: 'Chưa xác minh', badge: 'badge-unverified' },
  DISPUTED: { label: 'Đang tranh chấp', badge: 'badge-disputed' },
  RESOLVED: { label: 'Đã phân xử', badge: 'badge-resolved' },
};

export function getPaymentListStatus({ status, disputeStatus }) {
  if (CLOSED_DISPUTE_STATUSES.includes(disputeStatus)) return 'RESOLVED';
  if (disputeStatus || status === 'DISPUTED') return 'DISPUTED';
  return Object.hasOwn(PAYMENT_LIST_STATUSES, status) ? status : 'NOT_DECLARED';
}
