import React, { useState, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';

import PrivateMediaImage from '../../../components/common/PrivateMediaImage';
import {
  DISPUTE_STATUS_CONFIG,
  DISPUTE_TYPE_LABELS,
  getEscalationEligibility,
} from '../../../features/disputes/types/dispute.constants';

const DISPUTE_TYPES = [
  { value: 'PAYMENT', label: 'Tranh chấp về tiền công' },
  { value: 'WORK_QUALITY', label: 'Chất lượng công việc không đạt yêu cầu' },
  { value: 'ATTENDANCE', label: 'Điểm danh / Vắng mặt / Đi trễ' },
  { value: 'CONDUCT', label: 'Thái độ / Vi phạm quy tắc ứng xử' },
  { value: 'OTHER', label: 'Lý do khác' },
];

export default function DisputeModal({ isOpen, onClose, assignment, onSuccess }) {
  const [activeTab, setActiveTab] = useState('CREATE'); // 'CREATE' | 'HISTORY'
  const [disputes, setDisputes] = useState([]);
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [uploading, setUploading] = useState(false);

  const [form, setForm] = useState({
    type: 'PAYMENT',
    title: '',
    description: '',
    evidence: '',
  });

  useEffect(() => {
    if (isOpen) {
      if (assignment) {
        setForm({
          type: 'PAYMENT',
          title: `Khiếu nại ca làm việc: ${assignment.jobType || 'Nhân sự'} - ${assignment.workerName || ''}`,
          description: '',
          evidence: assignment.externalRef || '',
        });
      }
      loadMyDisputes();
    }
  }, [isOpen, assignment]);

  const loadMyDisputes = async () => {
    setLoading(true);
    try {
      const data = await eoService.getMyDisputes();
      setDisputes(data || []);
    } catch {
      setDisputes([]);
    } finally {
      setLoading(false);
    }
  };

  const handleUploadEvidence = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (file.size > 10 * 1024 * 1024) {
      showToast('Dung lượng tệp tối đa là 10MB', 'warning');
      return;
    }
    setUploading(true);
    try {
      const url = await eoService.uploadDisputeEvidence(file);
      if (url) {
        setForm((prev) => ({ ...prev, evidence: url }));
        showToast('Đã tải tệp minh chứng lên thành công', 'success');
      }
    } catch (err) {
      showToast('Lỗi tải tệp: ' + (err.response?.data?.message || err.message), 'error');
    } finally {
      setUploading(false);
      e.target.value = '';
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!assignment?.assignmentId) {
      showToast('Không xác định được mã ca phân công để khiếu nại', 'error');
      return;
    }
    const trimmedTitle = form.title.trim();
    const trimmedDesc = form.description.trim();
    const trimmedEvidence = form.evidence.trim();
    if (!trimmedTitle || trimmedTitle.length > 200) {
      showToast('Tiêu đề khiếu nại không được trống và tối đa 200 ký tự', 'warning');
      return;
    }
    if (trimmedDesc.length < 50 || trimmedDesc.length > 3000) {
      showToast('Mô tả chi tiết tình huống phải có từ 50 đến 3000 ký tự', 'warning');
      return;
    }
    if (trimmedEvidence.toLowerCase().startsWith('data:')) {
      showToast('Vui lòng tải tệp minh chứng lên máy chủ thay vì dán Base64.', 'warning');
      return;
    }

    setSubmitting(true);
    try {
      await eoService.submitDispute({
        assignmentId: assignment.assignmentId,
        type: form.type,
        title: trimmedTitle,
        description: trimmedDesc,
        evidence: trimmedEvidence || undefined,
      });

      showToast('Đã gửi khiếu nại thành công! Ban Chăm Sóc Khách Hàng sẽ xử lý trong 24h.', 'success');
      loadMyDisputes();
      setActiveTab('HISTORY');
      if (onSuccess) onSuccess();
    } catch (err) {
      showToast('Lỗi gửi khiếu nại: ' + (err.response?.data?.message || err.message), 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const formatDate = (dateStr) => {
    if (!dateStr) return '—';
    try {
      return new Date(dateStr).toLocaleString('vi-VN');
    } catch {
      return dateStr;
    }
  };

  if (!isOpen) return null;

  return createPortal(
    <div
      className="eo-modal-overlay"
      onClick={onClose}
      style={{
        position: 'fixed',
        inset: 0,
        width: '100vw',
        height: '100vh',
        backgroundColor: 'rgba(15, 23, 42, 0.65)',
        backdropFilter: 'blur(6px)',
        WebkitBackdropFilter: 'blur(6px)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        zIndex: 99999,
        padding: '1rem',
        boxSizing: 'border-box',
      }}
    >
      <div
        className="eo-modal-box animate-scale-up"
        onClick={(e) => e.stopPropagation()}
        style={{ maxWidth: 640, margin: 'auto', position: 'relative' }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1.25rem' }}>
          <h3 style={{ margin: 0, color: '#0f172a' }}>
            Khiếu nại & tranh chấp
          </h3>
          <button
            type="button"
            onClick={onClose}
            style={{ background: 'none', border: 'none', fontSize: '0.9rem', cursor: 'pointer', color: '#64748b' }}
          >
            Đóng
          </button>
        </div>

        {/* Tab switcher */}
        <div style={{ display: 'flex', gap: '0.5rem', marginBottom: '1.25rem', borderBottom: '1px solid #e2e8f0', paddingBottom: '0.5rem' }}>
          <button
            type="button"
            onClick={() => setActiveTab('CREATE')}
            style={{
              padding: '6px 14px',
              border: 'none',
              borderRadius: 6,
              background: activeTab === 'CREATE' ? '#fee2e2' : 'transparent',
              color: activeTab === 'CREATE' ? '#b91c1c' : '#64748b',
              fontWeight: 600,
              fontSize: '0.875rem',
              cursor: 'pointer',
            }}
          >
            Gửi khiếu nại
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('HISTORY')}
            style={{
              padding: '6px 14px',
              border: 'none',
              borderRadius: 6,
              background: activeTab === 'HISTORY' ? '#eff6ff' : 'transparent',
              color: activeTab === 'HISTORY' ? '#1d4ed8' : '#64748b',
              fontWeight: 600,
              fontSize: '0.875rem',
              cursor: 'pointer',
            }}
          >
            Lịch sử khiếu nại ({disputes.length})
          </button>
        </div>

        {activeTab === 'CREATE' ? (
          <form onSubmit={handleSubmit}>
            {assignment && (
              <div style={{ background: '#f8fafc', padding: '0.75rem 1rem', borderRadius: 8, marginBottom: '1rem', border: '1px solid #e2e8f0', fontSize: '0.85rem' }}>
                <div><strong>Mã phân công:</strong> {assignment.assignmentId}</div>
                <div><strong>Nhân sự liên quan:</strong> {assignment.workerName || 'Nhân sự'} • <strong>Vị trí:</strong> {assignment.jobType || 'Chưa rõ'}</div>
              </div>
            )}

            <div className="eo-form-group">
              <label>Loại khiếu nại *</label>
              <select
                className="eo-form-select"
                value={form.type}
                onChange={(e) => setForm({ ...form, type: e.target.value })}
                required
              >
                {DISPUTE_TYPES.map((t) => (
                  <option key={t.value} value={t.value}>
                    {t.label}
                  </option>
                ))}
              </select>
            </div>

            <div className="eo-form-group">
              <label>Tiêu đề khiếu nại (tối đa 200 ký tự) *</label>
              <input
                type="text"
                required
                maxLength={200}
                className="eo-form-input"
                value={form.title}
                onChange={(e) => setForm({ ...form, title: e.target.value })}
                placeholder="Tóm tắt nội dung khiếu nại..."
              />
            </div>

            <div className="eo-form-group">
              <label>Nội dung chi tiết & Lý do khiếu nại (50 – 3.000 ký tự) *</label>
              <textarea
                rows="4"
                required
                minLength={50}
                maxLength={3000}
                className="eo-form-textarea"
                value={form.description}
                onChange={(e) => setForm({ ...form, description: e.target.value })}
                placeholder="Mô tả cụ thể sự việc, thời gian diễn ra, thiệt hại và yêu cầu mong muốn..."
              />
              <span className="eo-field-helper" style={{ color: form.description.trim().length >= 50 ? '#059669' : '#64748b' }}>
                {form.description.trim().length} / 3.000 ký tự (tối thiểu 50 ký tự)
              </span>
            </div>

            <div className="eo-form-group">
              <label>Bằng chứng kèm theo (tùy chọn, tối đa 10 MB)</label>
              <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center', marginBottom: '0.5rem', flexWrap: 'wrap' }}>
                <label className="eo-btn-secondary" style={{ margin: 0, cursor: 'pointer', fontSize: '0.8rem', padding: '0.4rem 0.85rem' }}>
                  {uploading ? 'Đang tải...' : form.evidence ? 'Chọn tệp khác' : 'Chọn tệp từ máy tính'}
                  <input type="file" accept="image/*,video/*,.pdf,.doc,.docx" style={{ display: 'none' }} onChange={handleUploadEvidence} disabled={uploading} />
                </label>
                <span style={{ fontSize: '0.78rem', color: '#64748b' }}>Hỗ trợ ảnh, video, PDF, Word (tối đa 10 MB)</span>
              </div>
              {form.evidence && (
                !/\.(pdf|doc|docx|mp4|mov|webm)$/i.test(form.evidence.split('?')[0]) ? (
                  <div style={{ marginTop: 8, display: 'flex', alignItems: 'flex-start', gap: 10 }}>
                    <PrivateMediaImage src={form.evidence} alt="Xem trước minh chứng" style={{ maxHeight: 110, borderRadius: 6, border: '1px solid #cbd5e1' }} />
                    <button type="button" className="eo-btn-secondary" style={{ fontSize: '0.75rem', padding: '0.3rem 0.65rem', color: '#dc2626', borderColor: '#fecaca' }} onClick={() => setForm((prev) => ({ ...prev, evidence: '' }))}>
                      Xóa tệp
                    </button>
                  </div>
                ) : (
                  <div style={{ marginTop: 8, display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0.45rem 0.75rem', background: '#f8fafc', borderRadius: 6, border: '1px solid #e2e8f0', fontSize: '0.8rem' }}>
                    <span>Đã đính kèm: <code>{form.evidence.split('/').pop()}</code></span>
                    <button type="button" className="eo-btn-secondary" style={{ fontSize: '0.75rem', padding: '0.25rem 0.6rem', color: '#dc2626' }} onClick={() => setForm((prev) => ({ ...prev, evidence: '' }))}>
                      Xóa
                    </button>
                  </div>
                )
              )}
              <span className="eo-field-helper">
                Bằng chứng xác thực giúp Bộ phận CSKH đưa ra phán quyết công bằng và nhanh chóng hơn.
              </span>
            </div>

            <div className="eo-modal-footer">
              <button type="button" className="eo-btn-secondary" onClick={onClose}>
                Hủy bỏ
              </button>
              <button
                type="submit"
                className="eo-btn-primary"
                style={{ background: '#dc2626' }}
                disabled={submitting || uploading}
              >
                {submitting ? 'Đang gửi...' : 'Gửi Đơn Khiếu Nại'}
              </button>
            </div>
          </form>
        ) : (
          <div style={{ maxHeight: 400, overflowY: 'auto' }}>
            {loading ? (
              <div style={{ textAlign: 'center', padding: '2rem', color: '#64748b' }}>
                Đang tải lịch sử khiếu nại...
              </div>
            ) : disputes.length === 0 ? (
              <div style={{ textAlign: 'center', padding: '2.5rem', color: '#64748b' }}>
                Chưa có đơn khiếu nại tranh chấp nào.
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
                {disputes.map((d) => {
                  const statusCfg = DISPUTE_STATUS_CONFIG[d.status] || { label: d.status || 'Đang xử lý', badgeClass: 'badge-status-open' };
                  const escalationInfo = getEscalationEligibility(d);
                  return (
                    <div
                      key={d.id || d.disputeId}
                      style={{
                        border: '1px solid #e2e8f0',
                        borderRadius: 8,
                        padding: '1rem',
                        background: '#ffffff',
                      }}
                    >
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 8 }}>
                        <strong style={{ fontSize: '0.95rem', color: '#0f172a' }}>{d.title}</strong>
                        <span className={`dispute-badge ${statusCfg.badgeClass}`}>{statusCfg.label}</span>
                      </div>
                      <div style={{ fontSize: '0.8rem', color: '#64748b', margin: '4px 0' }}>
                        Phân loại: <strong>{DISPUTE_TYPE_LABELS[d.type] || 'Tranh chấp khác'}</strong> • Ngày gửi: {formatDate(d.createdAt)}
                      </div>
                      <p style={{ fontSize: '0.85rem', color: '#334155', margin: '6px 0', lineHeight: 1.4 }}>
                        {d.description}
                      </p>
                      {(d.decisionRationale || d.resolution) && (
                        <div style={{ background: '#f0fdf4', border: '1px solid #bbf7d0', padding: '6px 10px', borderRadius: 6, fontSize: '0.8rem', color: '#166534', marginTop: 6 }}>
                          <strong>Phán quyết CSKH:</strong> {d.decisionRationale || d.resolution}
                        </div>
                      )}
                      {d.finalDecisionRationale && (
                        <div style={{ background: '#fae8ff', border: '1px solid #f0abfc', padding: '6px 10px', borderRadius: 6, fontSize: '0.8rem', color: '#86198f', marginTop: 6 }}>
                          <strong>Phán quyết cuối Quản trị viên:</strong> {d.finalDecisionRationale}
                        </div>
                      )}
                      {escalationInfo.canEscalate && (
                        <div style={{ fontSize: '0.75rem', color: '#86198f', marginTop: 6 }}>
                          Bạn có thể kháng nghị phán quyết này trong vòng 7 ngày tại mục Tranh chấp &amp; Khiếu nại.
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            )}

            <div className="eo-modal-footer" style={{ marginTop: '1rem' }}>
              <button type="button" className="eo-btn-secondary" onClick={onClose}>
                Đóng
              </button>
            </div>
          </div>
        )}
      </div>
    </div>,
    document.body
  );
}

