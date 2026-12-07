import React, { useState, useEffect } from 'react';

/**
 * Modal đánh dấu No-show thủ công cho một ca làm việc cụ thể (< 200 dòng)
 */
export const ManualMarkNoShowModal = ({
  isOpen,
  onClose,
  onSubmit,
  submitting,
  candidates = [],
  initialAssignmentId = '',
}) => {
  const [assignmentId, setAssignmentId] = useState(initialAssignmentId || '');
  const [notes, setNotes] = useState('');

  useEffect(() => {
    if (isOpen) {
      setAssignmentId(initialAssignmentId || '');
      setNotes('');
    }
  }, [isOpen, initialAssignmentId]);

  if (!isOpen) return null;

  const handleSubmit = (e) => {
    e.preventDefault();
    if (!assignmentId.trim()) return;
    onSubmit(assignmentId.trim(), { notes: notes.trim() });
  };

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content" onClick={(e) => e.stopPropagation()}>
        <form onSubmit={handleSubmit}>
          <div className="modal-header">
            <h3>Xác Nhận Đánh Dấu Vắng Mặt Không Báo Trước</h3>
            <button type="button" className="modal-close-btn" onClick={onClose}>✕</button>
          </div>

          <div className="modal-body">
            <p style={{ fontSize: '0.875rem', color: '#6b7280', margin: 0 }}>
              Hành động này sẽ cập nhật trạng thái ca sang <b>Vắng mặt không báo trước</b>, trừ <b>25 điểm uy tín</b> của nhân sự,
              tự động khóa tài khoản nếu Điểm uy tín &lt; 20 và kích hoạt điều phối nhân sự thay thế.
            </p>

            {candidates.length > 0 && (
              <div>
                <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: 600, marginBottom: '6px' }}>
                  Chọn nhanh từ danh sách Phân công đã xác nhận (Chưa điểm danh)
                </label>
                <select
                  value={candidates.some((c) => c.assignmentId === assignmentId) ? assignmentId : ''}
                  onChange={(e) => {
                    if (e.target.value) setAssignmentId(e.target.value);
                  }}
                  style={{ width: '100%', padding: '10px 12px', borderRadius: '8px', border: '1px solid #d1d5db', fontSize: '0.875rem', boxSizing: 'border-box' }}
                >
                  <option value="">-- Chọn phân công nhân sự chưa điểm danh --</option>
                  {candidates.map((c) => (
                    <option key={c.assignmentId} value={c.assignmentId}>
                      {c.workerName} ({c.workerEmail}) — {c.eventName} / {c.shiftRole}
                    </option>
                  ))}
                </select>
              </div>
            )}

            <div>
              <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: 600, marginBottom: '6px' }}>
                Mã Phân Công Ca <span style={{ color: '#dc2626' }}>*</span>
              </label>
              <input
                type="text"
                placeholder="Chọn ở trên hoặc nhập mã phân công ca (UUID)..."
                value={assignmentId}
                onChange={(e) => setAssignmentId(e.target.value)}
                required
                style={{ width: '100%', padding: '10px 12px', borderRadius: '8px', border: '1px solid #d1d5db', fontSize: '0.875rem', boxSizing: 'border-box' }}
              />
            </div>

            <div>
              <label style={{ display: 'block', fontSize: '0.875rem', fontWeight: 600, marginBottom: '6px' }}>
                Ghi chú lý do / Biên bản kiểm tra
              </label>
              <textarea
                placeholder="Mô tả lý do xác nhận vắng mặt (ví dụ: Nhân sự không có mặt tại sự kiện)..."
                rows={3}
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                style={{ width: '100%', padding: '10px 12px', borderRadius: '8px', border: '1px solid #d1d5db', fontSize: '0.875rem', boxSizing: 'border-box' }}
              />
            </div>
          </div>

          <div className="modal-footer">
            <button type="button" className="btn-noshow-manual" onClick={onClose} disabled={submitting}>
              Hủy
            </button>
            <button
              type="submit"
              className="btn-noshow-scan"
              style={{ background: '#dc2626' }}
              disabled={submitting || !assignmentId.trim()}
            >
              {submitting ? 'Đang xử lý...' : 'Xác Nhận Vắng Mặt'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
