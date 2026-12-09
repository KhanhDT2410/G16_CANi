import { useEffect } from 'react';
import { createPortal } from 'react-dom';
import { useSignedMediaUrl } from '../../../hooks/useSignedMediaUrl';
import PrivateMediaImage from '../../../components/common/PrivateMediaImage';
import { DISPUTE_EVIDENCE_LABELS, DISPUTE_OUTCOME_LABELS } from '../types/dispute.constants';

const isImageFile = (url, fileType) => {
  if (!url) return false;
  if (fileType === 'IMAGE') return true;
  const str = String(url);
  return /\.(jpeg|jpg|png|webp|gif|svg)/i.test(str) || str.startsWith('data:image') || str.startsWith('blob:') || str.includes('image');
};

const resolveEvidenceSubmitter = (ev, dispute) => {
  if (ev.party && dispute.complainantId && ev.party === dispute.complainantId) {
    const isEo = dispute.complainantRole === 'EVENT_ORGANIZER';
    return { name: dispute.complainantName || 'Người khiếu nại', role: isEo ? 'Ban tổ chức' : 'Nhân sự', isEo };
  }
  if (ev.party && dispute.respondentId && ev.party === dispute.respondentId) {
    const isEo = dispute.respondentRole === 'EVENT_ORGANIZER';
    return { name: dispute.respondentName || 'Đối tác liên quan', role: isEo ? 'Ban tổ chức' : 'Nhân sự', isEo };
  }
  return { name: ev.party ? `Mã #${String(ev.party).slice(0, 8)}` : 'Bên liên quan', role: '', isEo: false };
};

const ProofCard = ({ id, partyName, partyRole, isEo, badgeLabel, title, note, time, rawUrl, fileType }) => {
  const fileUrl = useSignedMediaUrl(rawUrl);
  const isImg = isImageFile(rawUrl, fileType);

  return (
    <div key={id} className="dispute-evidence-item">
      <div className="evidence-item-head">
        <div className="evidence-item-meta">
          <div className="evidence-item-title-row">
            <span className={`evidence-party-tag ${isEo ? 'eo' : 'worker'}`}>
              {partyRole ? `${partyRole}: ` : ''}{partyName}
            </span>
            <span className="evidence-type-pill">{badgeLabel}</span>
          </div>
          <div className="evidence-item-label">{title}</div>
          {note && <div className="evidence-item-note">{note}</div>}
          {time && (
            <div className="evidence-item-time">
              Thời gian: {new Date(time).toLocaleString('vi-VN')}
            </div>
          )}
        </div>
        {fileUrl && (
          <a href={fileUrl} target="_blank" rel="noreferrer" className="evidence-open-link">
            {isImg ? 'Mở ảnh gốc' : 'Mở tài liệu'}
          </a>
        )}
      </div>
      {isImg && rawUrl && (
        <a href={fileUrl || '#'} target="_blank" rel="noreferrer" className="evidence-preview-wrap">
          <PrivateMediaImage src={rawUrl} alt={title || 'Minh chứng'} className="evidence-preview-img" />
        </a>
      )}
    </div>
  );
};

/**
 * Modal xem mô tả chi tiết, toàn bộ ảnh/chứng từ trong ca làm và bằng chứng tranh chấp.
 * Tuân thủ < 200 dòng theo AGENTS.md.
 */
export const DisputeEvidencesModal = ({ isOpen, onClose, dispute }) => {
  useEffect(() => {
    if (!isOpen) return undefined;
    const prev = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => { document.body.style.overflow = prev; };
  }, [isOpen]);

  if (!isOpen || !dispute) return null;

  const shiftProofs = dispute.shiftProofs || [];
  const evidences = dispute.evidences || [];
  const disputeCode = dispute.id ? dispute.id.slice(0, 8).toUpperCase() : 'HỒ SƠ';

  return createPortal(
    <div className="dispute-modal-overlay" onClick={onClose}>
      <div className="dispute-modal dispute-evidences-modal" onClick={(e) => e.stopPropagation()}>
        <div className="dispute-modal-header">
          <div>
            <h3>Hồ sơ mô tả & Bằng chứng ca làm</h3>
            <span className="evidence-modal-sub">Hồ sơ #{disputeCode} · {dispute.title}</span>
          </div>
          <button type="button" className="dispute-modal-close" onClick={onClose}>✕</button>
        </div>

        <div className="dispute-modal-body">
          <div className="dispute-field-group">
            <label>Nội dung mô tả khiếu nại</label>
            <div className="evidence-description-box">{dispute.description || 'Chưa có nội dung mô tả.'}</div>
          </div>

          <div className="dispute-field-group">
            <label>Minh chứng phát sinh trong ca làm việc ({shiftProofs.length})</label>
            {shiftProofs.length === 0 ? (
              <div className="evidence-empty-note">Không có ảnh điểm danh, đầu việc, thanh toán hay chat trong ca.</div>
            ) : (
              <div className="evidence-items-stack">
                {shiftProofs.map((sp, idx) => {
                  const isEo = sp.submittedByRole === 'EVENT_ORGANIZER';
                  return (
                    <ProofCard
                      key={sp.id || `sp-${idx}`}
                      id={sp.id || `sp-${idx}`}
                      partyName={sp.submittedByName || (isEo ? 'Ban tổ chức' : 'Nhân sự')}
                      partyRole={isEo ? 'Ban tổ chức' : 'Nhân sự'}
                      isEo={isEo}
                      badgeLabel={sp.sourceLabel || sp.source}
                      title={sp.title || 'Minh chứng trong ca'}
                      note={sp.note}
                      time={sp.submittedAt}
                      rawUrl={sp.fileUrl}
                      fileType={null}
                    />
                  );
                })}
              </div>
            )}
          </div>

          <div className="dispute-field-group">
            <label>Bằng chứng nộp khiếu nại & đối soát ({evidences.length})</label>
            {evidences.length === 0 ? (
              <div className="evidence-empty-note">Chưa có tệp bằng chứng nào được nộp thêm khi tranh chấp.</div>
            ) : (
              <div className="evidence-items-stack">
                {evidences.map((ev, idx) => {
                  const sub = resolveEvidenceSubmitter(ev, dispute);
                  return (
                    <ProofCard
                      key={ev.id || `ev-${idx}`}
                      id={ev.id || `ev-${idx}`}
                      partyName={sub.name}
                      partyRole={sub.role}
                      isEo={sub.isEo}
                      badgeLabel={DISPUTE_EVIDENCE_LABELS[ev.fileType] || ev.fileType || 'Tài liệu'}
                      title={ev.label || 'Tài liệu minh chứng'}
                      note={null}
                      time={ev.createdAt}
                      rawUrl={ev.fileUrl}
                      fileType={ev.fileType}
                    />
                  );
                })}
              </div>
            )}
          </div>

          {dispute.outcome && (
            <div className="evidence-outcome-box">
              <div className="evidence-outcome-title">
                Kết luận: {DISPUTE_OUTCOME_LABELS[dispute.outcome] || dispute.outcome}
              </div>
              {dispute.decisionRationale && <div className="evidence-outcome-text">{dispute.decisionRationale}</div>}
              {dispute.escalationReason && (
                <div className="evidence-escalation-note"><strong>Lý do kháng nghị:</strong> {dispute.escalationReason}</div>
              )}
              {dispute.finalDecisionRationale && (
                <div className="evidence-escalation-note"><strong>Phán quyết Admin:</strong> {dispute.finalDecisionRationale}</div>
              )}
            </div>
          )}
        </div>

        <div className="dispute-modal-footer">
          <button type="button" className="btn-cancel" onClick={onClose}>Đóng</button>
        </div>
      </div>
    </div>,
    document.body
  );
};

export default DisputeEvidencesModal;
