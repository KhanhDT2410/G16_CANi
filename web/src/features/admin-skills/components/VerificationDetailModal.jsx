import { useEffect, useState } from 'react';
import { API_BASE_URL } from '../../../config/env.js';
import { VERIFICATION_STATUS_LABELS } from '../hooks/useSkillVerificationAudit';

const resolveDocumentHref = (url) => {
  if (!url) return null;
  if (/^https?:\/\//i.test(url)) return url;
  return `${API_BASE_URL}${url.startsWith('/') ? url : `/${url}`}`;
};

const isPdfUrl = (url) => Boolean(url && /\.pdf(\?|$)/i.test(url));

const formatDateTime = (iso) => {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? String(iso) : d.toLocaleString('vi-VN');
};

export const VerificationDetailModal = ({
  detail,
  onClose,
  onRevoke,
  revoking,
}) => {
  const [reason, setReason] = useState('');

  useEffect(() => {
    setReason('');
  }, [detail?.id]);

  if (!detail) return null;

  const docHref = resolveDocumentHref(detail.documentUrl);
  const canRevoke = detail.status === 'APPROVED';
  const statusLabel = VERIFICATION_STATUS_LABELS[detail.status] || detail.status;

  const submitRevoke = async (e) => {
    e.preventDefault();
    const ok = await onRevoke(detail.id, reason);
    if (ok) setReason('');
  };

  return (
    <div className="skill-modal-backdrop" onClick={onClose}>
      <div
        className="skill-modal-dialog skill-audit-modal"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="skill-modal-header">
          <h3>Chi tiết hồ sơ chứng chỉ AI</h3>
          <button type="button" className="skill-modal-close-btn" onClick={onClose}>
            Đóng
          </button>
        </div>

        <div className="skill-modal-body">
          <div className="skill-audit-grid">
            <div><strong>Nhân sự:</strong> {detail.workerName || '—'}</div>
            <div><strong>Kỹ năng:</strong> {detail.skillName || detail.jobType || '—'}</div>
            <div><strong>Trạng thái:</strong> {statusLabel}</div>
            <div><strong>Điểm SP cấp:</strong> +{detail.spAwarded ?? 0} SP</div>
            <div><strong>Người nhận trên bằng:</strong> {detail.recipientName || '—'}</div>
            <div><strong>Đơn vị cấp:</strong> {detail.institution || '—'}</div>
            <div><strong>Số hiệu chứng chỉ:</strong> {detail.certificateNumber || '—'}</div>
            <div><strong>Hạn hiệu lực:</strong> {detail.expiryDate || 'Không ghi / Vô thời hạn'}</div>
            <div><strong>Nguồn thẩm định:</strong> {detail.verificationSource || '—'}</div>
            <div><strong>Thời gian nộp:</strong> {formatDateTime(detail.createdAt)}</div>
          </div>

          {detail.routingReason && (
            <div className="skill-audit-note-box">
              <strong>Kết quả phân tích hệ thống:</strong>
              <p>{detail.routingReason}</p>
            </div>
          )}

          {detail.reviewNotes && (
            <div className="skill-audit-note-box warning">
              <strong>Ghi chú hậu kiểm Admin:</strong>
              <p>{detail.reviewNotes}</p>
            </div>
          )}

          {docHref && (
            <div className="skill-audit-doc-section">
              <div className="skill-audit-doc-head">
                <strong>Tài liệu đính kèm (Signed URL có thời hạn)</strong>
                <a href={docHref} target="_blank" rel="noopener noreferrer" className="skill-action-btn edit">
                  Mở tab mới
                </a>
              </div>
              {!isPdfUrl(docHref) ? (
                <img
                  src={docHref}
                  alt="Chứng chỉ kỹ năng"
                  className="skill-audit-doc-preview"
                />
              ) : (
                <p className="skill-form-hint">
                  Tệp định dạng PDF — vui lòng bấm "Mở tab mới" để xem chi tiết tài liệu.
                </p>
              )}
            </div>
          )}

          {canRevoke && (
            <form onSubmit={submitRevoke} className="skill-audit-revoke-box">
              <label className="skill-form-label" htmlFor="revoke-reason-input">
                Thu hồi chứng nhận (hạ về Tự khai báo &amp; khấu trừ SP_verify)
                <span className="required-mark">*</span>
              </label>
              <textarea
                id="revoke-reason-input"
                className="skill-form-textarea"
                placeholder="Nhập lý do thu hồi (VD: Phát hiện chỉnh sửa tên người nhận, chứng chỉ giả mạo...)"
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                disabled={revoking}
                required
              />
              <div className="skill-audit-revoke-actions">
                <button
                  type="submit"
                  className="skill-action-btn toggle-hide"
                  disabled={revoking || reason.trim().length < 5}
                >
                  {revoking ? 'Đang thu hồi...' : 'Xác nhận thu hồi chứng chỉ'}
                </button>
              </div>
            </form>
          )}
        </div>

        <div className="skill-modal-footer">
          <button type="button" className="admin-skills-btn-secondary" onClick={onClose}>
            Đóng
          </button>
        </div>
      </div>
    </div>
  );
};
