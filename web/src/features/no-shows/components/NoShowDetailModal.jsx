import React, { useState, useEffect } from 'react';
import {
  NO_SHOW_DETECTED_BY_LABELS,
  NO_SHOW_DETECTED_BY_BADGE,
  APPEAL_STATUS_LABELS,
  APPEAL_STATUS_BADGE,
} from '../types/noShow.constants';

/**
 * Modal hiển thị chi tiết & cập nhật 1 ca No-show (< 200 dòng)
 */
export const NoShowDetailModal = ({ item, onClose, onNavigateAppeal, onUpdate, submitting }) => {
  const [notes, setNotes] = useState(item?.notes || '');

  useEffect(() => {
    setNotes(item?.notes || '');
  }, [item]);

  if (!item) return null;

  const handleSaveNotes = () => {
    if (onUpdate) {
      onUpdate(item.id, { notes: notes.trim(), triggerReplacement: false });
    }
  };

  const handleRequestReplacement = () => {
    if (onUpdate) {
      onUpdate(item.id, { notes: notes.trim(), triggerReplacement: true });
    }
  };

  return (
    <div className="modal-overlay" onClick={onClose}>
      <div className="modal-content" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h3>Hồ Sơ Vi Phạm Vắng Mặt Không Báo Trước</h3>
          <button type="button" className="modal-close-btn" onClick={onClose}>✕</button>
        </div>

        <div className="modal-body">
          <div className="detail-row">
            <span className="label">Nhân sự vi phạm</span>
            <span className="value">{item.workerName} ({item.workerEmail})</span>
          </div>

          <div className="detail-row">
            <span className="label">Số điện thoại</span>
            <span className="value">{item.workerPhone || 'Chưa cập nhật'}</span>
          </div>

          <div className="detail-row">
            <span className="label">Sự kiện &amp; Ca trực</span>
            <span className="value">{item.eventName} — {item.shiftRole}</span>
          </div>

          <div className="detail-row">
            <span className="label">Thời gian bắt đầu ca</span>
            <span className="value">
              {item.shiftStartTime ? new Date(item.shiftStartTime).toLocaleString('vi-VN') : 'Chưa có'}
            </span>
          </div>

          <div className="detail-row">
            <span className="label">Thời điểm ghi nhận</span>
            <span className="value">
              {item.detectedAt ? new Date(item.detectedAt).toLocaleString('vi-VN') : 'Chưa có'}
            </span>
          </div>

          <div className="detail-row">
            <span className="label">Hình thức phát hiện</span>
            <span className="value">
              <span className={`noshow-badge ${NO_SHOW_DETECTED_BY_BADGE[item.detectedBy] || 'badge-sys'}`}>
                {NO_SHOW_DETECTED_BY_LABELS[item.detectedBy] || item.detectedBy}
              </span>
            </span>
          </div>

          <div className="detail-row">
            <span className="label">Mức phạt điểm uy tín</span>
            <span className="value">
              <span className="penalty-tag">-{item.penaltyAmount || 25} điểm uy tín</span>
              <span style={{ marginLeft: '8px', fontSize: '0.8125rem', color: '#64748b' }}>
                ({item.reliabilityScoreBefore} → {item.reliabilityScoreAfter})
              </span>
            </span>
          </div>

          <div className="detail-row">
            <span className="label">Khóa tài khoản</span>
            <span className="value">
              {item.isAccountLocked ? (
                <span className="badge-lock" style={{ margin: 0 }}>Đã tự động khóa tài khoản</span>
              ) : (
                <span className="noshow-badge badge-success">Bình thường</span>
              )}
            </span>
          </div>

          <div className="detail-row">
            <span className="label">Điều phối thay thế</span>
            <span className="value">
              {item.emergencyDispatched ? 'Đã kích hoạt gửi đề xuất tìm nhân sự mới' : 'Chưa điều phối'}
            </span>
          </div>

          <div className="detail-row">
            <span className="label">Trạng thái Kháng cáo</span>
            <span className="value">
              {item.appealId ? (
                <span className={`noshow-badge ${APPEAL_STATUS_BADGE[item.appealStatus] || 'badge-warning'}`}>
                  {APPEAL_STATUS_LABELS[item.appealStatus] || item.appealStatus}
                </span>
              ) : (
                <span style={{ fontSize: '0.8125rem', color: '#94a3b8' }}>Chưa nộp đơn kháng cáo</span>
              )}
            </span>
          </div>

          <div style={{ marginTop: '8px' }}>
            <label className="label" style={{ display: 'block', marginBottom: '4px', fontWeight: 600 }}>
              Ghi chú / Lý do xử lý vi phạm:
            </label>
            <textarea
              rows={3}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              placeholder="Nhập hoặc cập nhật lý do ghi nhận vắng mặt..."
              style={{ width: '100%', padding: '10px 12px', borderRadius: '8px', border: '1px solid #d1d5db', fontSize: '0.875rem', boxSizing: 'border-box' }}
            />
          </div>
        </div>

        <div className="modal-footer" style={{ flexWrap: 'wrap', gap: '8px' }}>
          {!item.emergencyDispatched && onUpdate && (
            <button
              type="button"
              className="btn-noshow-scan"
              style={{ background: '#d97706' }}
              disabled={submitting}
              onClick={handleRequestReplacement}
            >
              Yêu Cầu Thay Thế Khẩn Cấp
            </button>
          )}
          {onUpdate && (
            <button
              type="button"
              className="btn-noshow-scan"
              disabled={submitting}
              onClick={handleSaveNotes}
            >
              {submitting ? 'Đang lưu...' : 'Lưu Cập Nhật'}
            </button>
          )}
          {item.appealId && onNavigateAppeal && (
            <button
              type="button"
              className="btn-noshow-manual"
              style={{ background: '#4f46e5', color: '#fff', border: 'none' }}
              onClick={() => onNavigateAppeal(item.appealId)}
            >
              Xem Đơn Kháng Cáo
            </button>
          )}
          <button type="button" className="btn-noshow-manual" onClick={onClose} disabled={submitting}>
            Đóng
          </button>
        </div>
      </div>
    </div>
  );
};
