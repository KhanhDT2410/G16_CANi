import { useState, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { X } from 'lucide-react';

const UserStatusModal = ({ user, submitting, onClose, onConfirm }) => {
  const [reason, setReason] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (!user) return;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleKeyDown);
    const originalOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      document.removeEventListener('keydown', handleKeyDown);
      document.body.style.overflow = originalOverflow;
    };
  }, [user, onClose]);

  if (!user) return null;

  const isCurrentlyLocked = user.status === 'LOCKED';
  const targetStatus = isCurrentlyLocked ? 'ACTIVE' : 'LOCKED';
  const actionTitle = isCurrentlyLocked ? 'Mở Khóa Tài Khoản' : 'Khóa Tài Khoản';

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!reason.trim()) {
      setError('Vui lòng nhập lý do thay đổi trạng thái.');
      return;
    }
    setError('');
    onConfirm(targetStatus, reason.trim());
  };

  const modalNode = (
    <div className="user-modal-overlay" onClick={onClose} role="dialog" aria-modal="true">
      <div
        className="user-modal-box is-compact"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="user-modal-header">
          <h3 className={isCurrentlyLocked ? 'is-success' : 'is-danger'}>
            {actionTitle}
          </h3>
          <button type="button" className="btn-modal-close" onClick={onClose} aria-label="Đóng cửa sổ">
            <X size={16} />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="user-status-form">
          <div className="user-modal-body">
            <p className="user-status-desc">
              Bạn đang thực hiện {actionTitle.toLowerCase()} cho người dùng{' '}
              <strong>{user.fullName}</strong> ({user.email}).
            </p>

            <div className="user-status-field">
              <label htmlFor="status-reason-input" className="user-status-label">
                Lý do thay đổi <span className="user-status-required">*</span>
              </label>
              <textarea
                id="status-reason-input"
                rows={3}
                className="user-filter-input user-status-textarea"
                placeholder={
                  isCurrentlyLocked
                    ? 'Ví dụ: Đã giải trình thỏa đáng và hoàn tất bồi thường vi phạm...'
                    : 'Ví dụ: Hủy ca liên tiếp không báo trước, vi phạm quy định nền tảng...'
                }
                value={reason}
                onChange={(e) => {
                  setReason(e.target.value);
                  if (error) setError('');
                }}
              />
              {error && <span className="user-status-error">{error}</span>}
            </div>
          </div>

          <div className="user-modal-footer">
            <button
              type="button"
              className="btn-filter-reset"
              onClick={onClose}
              disabled={submitting}
            >
              Hủy
            </button>
            <button
              type="submit"
              className={isCurrentlyLocked ? 'btn-admin-approve' : 'btn-admin-danger'}
              disabled={submitting}
            >
              {submitting ? 'Đang xử lý...' : `Xác nhận ${actionTitle}`}
            </button>
          </div>
        </form>
      </div>
    </div>
  );

  return typeof document !== 'undefined' ? createPortal(modalNode, document.body) : modalNode;
};

export default UserStatusModal;
