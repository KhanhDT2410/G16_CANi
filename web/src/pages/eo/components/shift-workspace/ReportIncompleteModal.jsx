import { useState, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { eoService } from '../../../../services/eoService';
import { showToast } from '../../../../components/common/Toast';
import PrivateMediaImage from '../../../../components/common/PrivateMediaImage';

/**
 * Modal Báo cáo chưa hoàn thành công việc (UC-83 / BR-46):
 * Hỗ trợ nhập lý do (20–3000 ký tự), chọn đầu việc chưa đạt và tải ảnh/tệp minh chứng.
 */
export default function ReportIncompleteModal({
  isOpen,
  item,
  shiftChecklistTasks = [],
  onClose,
  onSuccess,
}) {
  const [reason, setReason] = useState('');
  const [selectedItems, setSelectedItems] = useState([]);
  const [proofUrls, setProofUrls] = useState([]);
  const [uploading, setUploading] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!isOpen) return undefined;
    setReason('');
    setSelectedItems([]);
    setProofUrls([]);
    const prev = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => { document.body.style.overflow = prev; };
  }, [isOpen, item?.assignmentId]);

  if (!isOpen || !item) return null;

  const trimmedReason = reason.trim();
  const isReasonValid = trimmedReason.length >= 20 && trimmedReason.length <= 3000;

  const toggleItem = (label) => {
    setSelectedItems((prev) =>
      prev.includes(label) ? prev.filter((x) => x !== label) : [...prev, label]
    );
  };

  const handleUploadProof = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (file.size > 10 * 1024 * 1024) {
      showToast('Dung lượng tệp minh chứng tối đa là 10MB', 'warning');
      return;
    }
    setUploading(true);
    try {
      const url = await eoService.uploadDisputeEvidence(file);
      if (url) {
        setProofUrls((prev) => [...prev, url]);
        showToast('Đã tải tệp minh chứng lên thành công', 'success');
      }
    } catch (err) {
      showToast(err.response?.data?.message || 'Lỗi tải tệp minh chứng', 'error');
    } finally {
      setUploading(false);
      e.target.value = '';
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!isReasonValid) {
      showToast('Lý do báo cáo phải có độ dài từ 20 đến 3000 ký tự', 'warning');
      return;
    }
    setSubmitting(true);
    try {
      await eoService.reportIncompleteWork(item.assignmentId, {
        reason: trimmedReason,
        proofUrls,
        incompleteChecklistItems: selectedItems,
      });
      showToast(`Đã gửi báo cáo chất lượng công việc đối với "${item.workerName}".`, 'success');
      onSuccess?.();
      onClose?.();
    } catch (err) {
      showToast(err.response?.data?.message || err.message || 'Lỗi gửi báo cáo', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  return createPortal(
    <div
      className="eo-modal-overlay"
      onClick={onClose}
      style={{
        position: 'fixed', inset: 0, width: '100vw', height: '100vh',
        backgroundColor: 'rgba(15, 23, 42, 0.65)', backdropFilter: 'blur(4px)',
        display: 'flex', alignItems: 'center', justifyContent: 'center',
        zIndex: 10070, padding: '1rem', boxSizing: 'border-box',
      }}
    >
      <div
        className="eo-modal-box animate-scale-up"
        onClick={(e) => e.stopPropagation()}
        style={{ maxWidth: 560, maxHeight: '90vh', overflowY: 'auto', margin: 'auto' }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.75rem' }}>
          <h3 style={{ margin: 0, fontSize: '1.1rem', color: '#0f172a' }}>Báo cáo chưa hoàn thành công việc</h3>
          <button type="button" onClick={onClose} style={{ background: 'none', border: 'none', fontSize: '1.2rem', cursor: 'pointer', color: '#64748b' }}>✕</button>
        </div>

        <p style={{ fontSize: '0.84rem', color: '#475569', marginTop: 0 }}>
          Nhân sự: <strong>{item.workerName}</strong>. Hệ thống sẽ đặt lại xác nhận hoàn thành và mở hồ sơ tranh chấp chất lượng công việc để CSKH phân xử.
        </p>

        <form onSubmit={handleSubmit}>
          {shiftChecklistTasks.length > 0 && (
            <div className="eo-form-group">
              <label>Đầu việc chưa đạt (tùy chọn)</label>
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.35rem', maxHeight: 130, overflowY: 'auto', padding: '0.5rem', background: '#f8fafc', border: '1px solid #e2e8f0', borderRadius: 8 }}>
                {shiftChecklistTasks.map((t) => {
                  const checked = selectedItems.includes(t.label);
                  return (
                    <label key={t.id} style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', fontSize: '0.82rem', fontWeight: 500, margin: 0, cursor: 'pointer' }}>
                      <input type="checkbox" checked={checked} onChange={() => toggleItem(t.label)} />
                      <span>{t.label}</span>
                    </label>
                  );
                })}
              </div>
            </div>
          )}

          <div className="eo-form-group">
            <label>Lý do chi tiết (20 – 3.000 ký tự) *</label>
            <textarea
              rows={4}
              maxLength={3000}
              required
              className="eo-form-textarea"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Mô tả cụ thể đầu việc bị thiếu, tình trạng thực tế và thiệt hại phát sinh..."
            />
            <span className="eo-field-helper" style={{ color: isReasonValid ? '#059669' : '#64748b' }}>
              {trimmedReason.length} / 3.000 ký tự (tối thiểu 20 ký tự)
            </span>
          </div>

          <div className="eo-form-group">
            <label>Bằng chứng kèm theo (tùy chọn, tối đa 10 MB)</label>
            <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem', flexWrap: 'wrap' }}>
              <label className="eo-btn-secondary" style={{ margin: 0, cursor: 'pointer', fontSize: '0.8rem', padding: '0.4rem 0.85rem' }}>
                {uploading ? 'Đang tải...' : 'Tải ảnh/tài liệu minh chứng'}
                <input type="file" accept="image/*,video/*,.pdf,.doc,.docx" style={{ display: 'none' }} onChange={handleUploadProof} disabled={uploading} />
              </label>
              <span style={{ fontSize: '0.78rem', color: '#64748b' }}>{proofUrls.length} tệp đã đính kèm</span>
            </div>
            {proofUrls.length > 0 && (
              <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', marginTop: '0.6rem' }}>
                {proofUrls.map((url, idx) => (
                  <div key={`${url}-${idx}`} style={{ position: 'relative', border: '1px solid #cbd5e1', borderRadius: 6, padding: 4, background: '#f8fafc' }}>
                    <PrivateMediaImage src={url} alt={`Minh chứng ${idx + 1}`} style={{ width: 64, height: 64, objectFit: 'cover', borderRadius: 4 }} />
                    <button
                      type="button"
                      onClick={() => setProofUrls((prev) => prev.filter((_, i) => i !== idx))}
                      style={{ position: 'absolute', top: -6, right: -6, width: 18, height: 18, borderRadius: '50%', border: 'none', background: '#dc2626', color: '#fff', fontSize: '0.65rem', cursor: 'pointer' }}
                    >
                      ✕
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="eo-modal-footer">
            <button type="button" className="eo-btn-secondary" onClick={onClose} disabled={submitting}>Hủy</button>
            <button type="submit" className="eo-btn-primary" style={{ background: '#d97706' }} disabled={submitting || uploading || !isReasonValid}>
              {submitting ? 'Đang gửi...' : 'Gửi báo cáo & Mở tranh chấp'}
            </button>
          </div>
        </form>
      </div>
    </div>,
    document.body
  );
}
