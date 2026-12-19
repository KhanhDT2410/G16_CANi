import React, { useEffect, useState } from 'react';
import { AlertTriangle } from 'lucide-react';
import BaseModal from './BaseModal';

const formatVnd = (amount) => `${Number(amount || 0).toLocaleString('vi-VN')} đ/giờ`;

/**
 * AbnormalWageModal - Cảnh báo EO khi mức lương vượt ngưỡng tham khảo (> 3x maxWage).
 * Cho phép EO quay lại chỉnh sửa (giữ nguyên form) hoặc xác nhận gửi Admin kiểm duyệt.
 */
export default function AbnormalWageModal({
  isOpen,
  warningData,
  loading = false,
  onEditWage,
  onConfirmSubmit,
}) {
  const [explanation, setExplanation] = useState('');

  useEffect(() => {
    if (isOpen) {
      setExplanation('');
    }
  }, [isOpen]);

  if (!isOpen || !warningData) return null;

  const {
    jobRole,
    offeredWage,
    minimumWage,
    suggestedWage,
    maximumRecommendedWage,
    ratio,
    abnormalShifts,
  } = warningData;

  const isBulk = Array.isArray(abnormalShifts) && abnormalShifts.length > 0;

  return (
    <BaseModal
      isOpen={isOpen}
      onClose={loading ? undefined : onEditWage}
      disableClose={loading}
      size="md"
      tone="warning"
      headerIcon={<AlertTriangle size={20} />}
      title="Phát hiện mức lương bất thường"
      subtitle="Mức lương bạn nhập cao hơn đáng kể so với khoảng lương tham khảo của hệ thống cho công việc này."
      footer={
        <>
          <button
            type="button"
            className="btn-secondary"
            onClick={onEditWage}
            disabled={loading}
          >
            Chỉnh sửa mức lương
          </button>
          <button
            type="button"
            className="btn-primary"
            onClick={() => onConfirmSubmit?.(explanation.trim())}
            disabled={loading}
          >
            {loading ? 'Đang gửi kiểm duyệt...' : 'Tiếp tục và gửi kiểm duyệt'}
          </button>
        </>
      }
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
        <p style={{ margin: 0, fontSize: '0.9rem', color: '#475569', lineHeight: 1.5 }}>
          Vui lòng kiểm tra lại thông tin. Nếu tiếp tục, ca làm việc sẽ được chuyển đến quản trị viên
          để kiểm duyệt trước khi được đăng tuyển hoặc áp dụng mức lương mới.
        </p>

        <div
          style={{
            background: '#fffbeb',
            border: '1px solid #fde68a',
            borderRadius: '10px',
            padding: '12px 14px',
            display: 'grid',
            gridTemplateColumns: '1fr 1fr',
            gap: '10px 16px',
            fontSize: '0.88rem',
          }}
        >
          <div>
            <div style={{ color: '#64748b', fontSize: '0.78rem' }}>Công việc</div>
            <strong style={{ color: '#0f172a' }}>{jobRole || 'Ca làm việc'}</strong>
          </div>
          <div>
            <div style={{ color: '#64748b', fontSize: '0.78rem' }}>Mức lương bạn nhập</div>
            <strong style={{ color: '#b45309', fontVariantNumeric: 'tabular-nums' }}>
              {formatVnd(offeredWage)}
            </strong>
          </div>
          <div>
            <div style={{ color: '#64748b', fontSize: '0.78rem' }}>Khoảng lương tham khảo</div>
            <span style={{ color: '#0f172a', fontVariantNumeric: 'tabular-nums' }}>
              {formatVnd(minimumWage)} – {formatVnd(maximumRecommendedWage)}
            </span>
          </div>
          <div>
            <div style={{ color: '#64748b', fontSize: '0.78rem' }}>Mức lương tối đa tham khảo</div>
            <span style={{ color: '#0f172a', fontVariantNumeric: 'tabular-nums' }}>
              {formatVnd(maximumRecommendedWage)}
              {suggestedWage ? ` (Khuyên dùng: ${Number(suggestedWage).toLocaleString('vi-VN')} đ)` : ''}
            </span>
          </div>
          <div>
            <div style={{ color: '#64748b', fontSize: '0.78rem' }}>Tỷ lệ chênh lệch</div>
            <strong style={{ color: '#dc2626', fontVariantNumeric: 'tabular-nums' }}>
              {ratio ? `${ratio}x` : '—'} mức tối đa tham khảo
            </strong>
          </div>
          {isBulk && (
            <div>
              <div style={{ color: '#64748b', fontSize: '0.78rem' }}>Số ca cần kiểm duyệt</div>
              <strong style={{ color: '#b45309' }}>{abnormalShifts.length} ca</strong>
            </div>
          )}
        </div>

        <div>
          <label
            htmlFor="abnormal-wage-explanation"
            style={{ display: 'block', fontSize: '0.85rem', fontWeight: 600, color: '#334155', marginBottom: '6px' }}
          >
            Lý do giải trình (không bắt buộc)
          </label>
          <textarea
            id="abnormal-wage-explanation"
            rows={3}
            maxLength={1000}
            value={explanation}
            disabled={loading}
            onChange={(e) => setExplanation(e.target.value)}
            placeholder="Ví dụ: Yêu cầu chuyên môn cao, làm việc ngoài trời ban đêm hoặc sự kiện đặc thù..."
            style={{
              width: '100%',
              padding: '10px 12px',
              borderRadius: '8px',
              border: '1px solid #cbd5e1',
              fontSize: '0.9rem',
              resize: 'vertical',
              boxSizing: 'border-box',
            }}
          />
        </div>
      </div>
    </BaseModal>
  );
}
