import { useState, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { showToast } from '../../../components/common/Toast';

const EscalateModal = ({ dispute, onClose, onSubmit }) => {
  const [reason, setReason] = useState('');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    const prev = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.body.style.overflow = prev;
    };
  }, []);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!reason.trim()) {
      showToast('Vui lòng nhập lý do kháng nghị lên Quản trị viên', 'warning');
      return;
    }

    setSubmitting(true);
    try {
      await onSubmit(dispute.id, { reason: reason.trim() });
      onClose();
    } catch {
      // Toast lỗi đã được hook xử lý
    } finally {
      setSubmitting(false);
    }
  };

  return createPortal(
    <div className="dispute-modal-overlay" onClick={onClose}>
      <div className="dispute-modal" onClick={(e) => e.stopPropagation()}>
        <div className="dispute-modal-header">
          <div>
            <h3>Kháng Nghị Lên Ban Quản Trị Viên</h3>
            <span className="dispute-modal-subtitle">
              Mã đơn: <code>{dispute.id}</code> (Thời hạn: Trong vòng 7 ngày kể từ quyết định của CSKH)
            </span>
          </div>
          <button type="button" className="dispute-modal-close" onClick={onClose}>✕</button>
        </div>

        <form onSubmit={handleSubmit}>
          <div className="dispute-modal-body">
            <div className="dispute-field-group">
              <label>Lý do khiếu nại / Kháng nghị phán quyết *</label>
              <textarea
                className="dispute-textarea"
                rows={4}
                maxLength={2000}
                placeholder="Nêu rõ căn cứ hoặc bằng chứng chứng minh kết luận của Chăm sóc khách hàng chưa thỏa đáng..."
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                required
              />
              <div className="char-counter valid">
                {reason.trim().length} / 2000 ký tự tối đa
              </div>
            </div>

            <div className="dispute-escalate-notice">
              Quản trị viên sẽ xem lại đơn của bạn và đưa ra <strong>quyết định cuối cùng</strong>.
            </div>
          </div>

          <div className="dispute-modal-footer">
            <button
              type="button"
              className="btn-cancel"
              onClick={onClose}
              disabled={submitting}
            >
              Hủy
            </button>
            <button
              type="submit"
              className="btn-escalate-submit"
              disabled={submitting || !reason.trim()}
            >
              {submitting ? 'Đang gửi...' : 'Gửi kháng nghị lên Ban Quản trị'}
            </button>
          </div>
        </form>
      </div>
    </div>,
    document.body
  );
};

export default EscalateModal;
