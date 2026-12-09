import React, { useCallback, useEffect, useState } from 'react';
import { Copy, QrCode } from 'lucide-react';
import { QRCodeSVG } from 'qrcode.react';
import BaseModal from '../../../components/common/BaseModal';
import StatusBadge from '../../../components/common/StatusBadge';
import { showToast } from '../../../components/common/Toast';
import { eoService } from '../../../services/eoService';
import './EmergencyDispatch.css';

export default function ShiftInviteModal({ isOpen, onClose, shift }) {
  const [invite, setInvite] = useState(null);
  const [loading, setLoading] = useState(false);
  const [generating, setGenerating] = useState(false);
  const [inviteMode, setInviteMode] = useState('SHIFT');
  const [activeGroups, setActiveGroups] = useState([]);
  const [selectedGroupId, setSelectedGroupId] = useState('');

  const handleGenerateNewInvite = useCallback(async (modeOverride, groupIdOverride) => {
    if (!shift?.shiftId) return;
    const effectiveMode = modeOverride || inviteMode;
    const effectiveGroupId = groupIdOverride !== undefined ? groupIdOverride : selectedGroupId;
    if (effectiveMode === 'GROUP' && !effectiveGroupId) {
      showToast('Vui lòng chọn một Đội nhóm để gửi mã mời!', 'error');
      return;
    }
    setGenerating(true);
    try {
      const maxSlots = Math.max(
        1,
        (shift.requiredWorkers || 1) - (shift.confirmedWorkers || 0)
      );
      const payload = {
        maxUses: maxSlots,
        expiryHours: 72,
        targetType: effectiveMode,
        ...(effectiveMode === 'GROUP' ? { groupId: effectiveGroupId } : {}),
      };
      const newInv = await eoService.createShiftInvite(shift.shiftId, payload);
      setInvite(newInv);
      showToast(
        effectiveMode === 'GROUP'
          ? 'Đã tạo mã mời trực tiếp & gửi thông báo cho Trưởng nhóm!'
          : 'Đã tạo liên kết & mã mời trực tiếp thành công!',
        'success'
      );
    } catch (err) {
      showToast('Lỗi tạo mã mời: ' + (err.response?.data?.message || err.message), 'error');
    } finally {
      setGenerating(false);
    }
  }, [shift, inviteMode, selectedGroupId]);

  const loadInvite = useCallback(async () => {
    if (!shift?.shiftId) return;
    setLoading(true);
    try {
      const data = await eoService.getShiftInvite(shift.shiftId);
      if (data) {
        setInvite(data);
      } else {
        handleGenerateNewInvite();
      }
    } catch {
      handleGenerateNewInvite();
    } finally {
      setLoading(false);
    }
  }, [shift?.shiftId, handleGenerateNewInvite]);

  useEffect(() => {
    if (isOpen && shift) {
      setInviteMode('SHIFT');
      setSelectedGroupId('');
      loadInvite();
      eoService.searchActiveWorkerGroups().then(setActiveGroups);
    } else {
      setInvite(null);
    }
  }, [isOpen, shift, loadInvite]);

  const handleCopy = (text, label) => {
    if (!text) return;
    navigator.clipboard.writeText(text);
    showToast(`Đã sao chép ${label} vào bộ nhớ tạm!`, 'success');
  };

  if (!isOpen || !shift) return null;

  return (
    <BaseModal
      isOpen={isOpen}
      onClose={onClose}
      size="sm"
      tone="brand"
      headerIcon={<QrCode size={20} color="#5B86E5" aria-hidden="true" />}
      title="Mã Mời Trực Tiếp"
      subtitle="Gửi mã tham gia hoặc QR cho nhân sự quen để vào ca ngay."
      footer={
        <button type="button" className="eo-btn-secondary" onClick={onClose}>
          Đóng
        </button>
      }
    >
      {/* Chọn chế độ mời: Cá nhân (SHIFT) hoặc Đội nhóm (GROUP) */}
      <div style={{ display: 'flex', gap: 8, marginBottom: '1rem' }}>
        <button
          type="button"
          onClick={() => setInviteMode('SHIFT')}
          style={{
            flex: 1,
            padding: '8px 10px',
            borderRadius: 8,
            border: inviteMode === 'SHIFT' ? '1.5px solid #2563eb' : '1px solid #e2e8f0',
            background: inviteMode === 'SHIFT' ? '#eff6ff' : '#fff',
            color: inviteMode === 'SHIFT' ? '#1d4ed8' : '#475569',
            fontWeight: 600,
            fontSize: '0.82rem',
            cursor: 'pointer',
          }}
        >
          Mã mời Cá nhân
        </button>
        <button
          type="button"
          onClick={() => setInviteMode('GROUP')}
          style={{
            flex: 1,
            padding: '8px 10px',
            borderRadius: 8,
            border: inviteMode === 'GROUP' ? '1.5px solid #0d9488' : '1px solid #e2e8f0',
            background: inviteMode === 'GROUP' ? '#f0fdfa' : '#fff',
            color: inviteMode === 'GROUP' ? '#0f766e' : '#475569',
            fontWeight: 600,
            fontSize: '0.82rem',
            cursor: 'pointer',
          }}
        >
          Mời theo Đội (Worker Group)
        </button>
      </div>

      {inviteMode === 'GROUP' && (
        <div style={{ display: 'flex', gap: 8, marginBottom: '1rem', textAlign: 'left' }}>
          <select
            value={selectedGroupId}
            onChange={(e) => setSelectedGroupId(e.target.value)}
            style={{ flex: 1, padding: '8px 10px', borderRadius: 8, border: '1px solid #cbd5e1', fontSize: '0.84rem' }}
          >
            <option value="">-- Chọn Đội nhóm đang hoạt động --</option>
            {activeGroups.map((g) => (
              <option key={g.groupId} value={g.groupId}>
                {g.name} ({g.memberCount || 1} người · RS {g.reliabilityScore || 100})
              </option>
            ))}
          </select>
          <button
            type="button"
            disabled={!selectedGroupId || generating}
            onClick={() => handleGenerateNewInvite('GROUP', selectedGroupId)}
            style={{
              background: '#0d9488',
              color: '#fff',
              border: 'none',
              borderRadius: 8,
              padding: '8px 12px',
              fontWeight: 600,
              fontSize: '0.82rem',
              cursor: !selectedGroupId ? 'not-allowed' : 'pointer',
              opacity: !selectedGroupId ? 0.6 : 1,
            }}
          >
            Gửi mời đội
          </button>
        </div>
      )}

      {loading || generating ? (
        <div className="page-loading-fallback" style={{ minHeight: '220px' }}>
          <div className="cani-spinner" />
          <span>Đang tải dữ liệu mã mời...</span>
        </div>
      ) : invite ? (
        <div className="emg-invite-body">
          <div className="emg-invite-code-box">
            <div className="emg-invite-code-label">MÃ THAM GIA CA LÀM</div>
            <div className="emg-invite-code-value">{invite.code}</div>
            <button
              type="button"
              onClick={() => handleCopy(invite.code, 'Mã mời')}
              className="emg-invite-copy-btn"
            >
              <Copy size={14} aria-hidden="true" />
              <span>Sao Chép Mã</span>
            </button>
          </div>

          <div className="emg-invite-qr-wrap">
            <div className="emg-invite-qr-frame">
              <QRCodeSVG
                value={invite.qrContent || `CANI_INVITE:${invite.code}`}
                size={180}
                level="H"
                includeMargin={true}
              />
            </div>
            <span className="emg-invite-qr-hint">
              Nhân sự quét mã bằng ứng dụng di động để vào ca ngay
            </span>
          </div>

          <div className="emg-invite-meta-grid">
            <div>
              <span className="emg-invite-meta-label">Vị trí / Ca: </span>
              <strong>{invite.jobType}</strong>
            </div>
            <div>
              <span className="emg-invite-meta-label">Thù lao: </span>
              <strong className="emg-invite-wage">
                {Number(invite.hourlyWage || 50000).toLocaleString()} đ/h
              </strong>
            </div>
            <div>
              <span className="emg-invite-meta-label">Đã đăng ký qua mã: </span>
              <strong>
                {invite.usedCount} / {invite.maxUses} lượt
              </strong>
            </div>
            <div>
              <span className="emg-invite-meta-label">Trạng thái: </span>
              <StatusBadge tone={invite.isActive ? 'success' : 'danger'} size="sm" dot>
                {invite.isActive ? 'Đang mở nhận' : 'Đã đóng'}
              </StatusBadge>
            </div>
          </div>
        </div>
      ) : (
        <div className="emg-invite-qr-hint">Không tìm thấy thông tin mã mời.</div>
      )}
    </BaseModal>
  );
}
