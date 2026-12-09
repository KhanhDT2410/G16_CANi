import React, { useState, useEffect, useCallback } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';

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
    <div className="eo-modal-overlay">
      <div className="eo-modal-box" style={{ maxWidth: 520, textAlign: 'center' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1.25rem' }}>
          <h3 style={{ margin: 0, textAlign: 'left', color: '#0f172a' }}>
            Mã Mời Trực Tiếp
          </h3>
          <button
            type="button"
            onClick={onClose}
            style={{ background: 'none', border: 'none', fontSize: '0.9rem', cursor: 'pointer', color: '#64748b' }}
          >
            Đóng
          </button>
        </div>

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
          <div style={{ padding: '2.5rem', color: '#64748b' }}>
            <div className="cani-spinner" style={{ margin: '0 auto 1rem' }} />
            Đang tải dữ liệu mã mời...
          </div>
        ) : invite ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '1.25rem' }}>
            {/* Hộp mã code nổi bật */}
            <div
              style={{
                background: 'linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%)',
                border: '1px solid #bfdbfe',
                borderRadius: 12,
                padding: '1.25rem',
              }}
            >
              <div style={{ fontSize: '0.825rem', textTransform: 'uppercase', color: '#1e40af', fontWeight: 600, letterSpacing: '0.05em' }}>
                MÃ THAM GIA CA LÀM
              </div>
              <div style={{ fontSize: '2rem', fontWeight: 800, color: '#1d4ed8', letterSpacing: '0.1em', margin: '0.5rem 0' }}>
                {invite.code}
              </div>
              <button
                type="button"
                onClick={() => handleCopy(invite.code, 'Mã mời')}
                style={{
                  background: '#2563eb',
                  color: '#ffffff',
                  border: 'none',
                  borderRadius: 6,
                  padding: '6px 16px',
                  fontWeight: 600,
                  fontSize: '0.85rem',
                  cursor: 'pointer',
                }}
              >
                Sao Chép Mã
              </button>
            </div>

            {/* Mã QR tham gia */}
            <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '0.5rem' }}>
              <div style={{ background: '#ffffff', padding: '12px', border: '1px solid #e2e8f0', borderRadius: 12, display: 'inline-block' }}>
                <QRCodeSVG
                  value={invite.qrContent || `CANI_INVITE:${invite.code}`}
                  size={180}
                  level="H"
                  includeMargin={true}
                />
              </div>
              <span style={{ fontSize: '0.8rem', color: '#64748b' }}>
                Nhân sự quét mã bằng ứng dụng di động để vào ca ngay
              </span>
            </div>

            {/* Thông tin ca */}
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: '1fr 1fr',
                gap: '0.75rem',
                textAlign: 'left',
                fontSize: '0.85rem',
                borderTop: '1px dashed #e2e8f0',
                paddingTop: '0.85rem',
              }}
            >
              <div>
                <span style={{ color: '#64748b' }}>Vị trí / Ca: </span>
                <strong>{invite.jobType}</strong>
              </div>
              <div>
                <span style={{ color: '#64748b' }}>Thù lao: </span>
                <strong style={{ color: '#059669' }}>
                  {Number(invite.hourlyWage || 50000).toLocaleString()} đ/h
                </strong>
              </div>
              <div>
                <span style={{ color: '#64748b' }}>Đã đăng ký qua mã: </span>
                <strong>{invite.usedCount} / {invite.maxUses} lượt</strong>
              </div>
              <div>
                <span style={{ color: '#64748b' }}>Trạng thái: </span>
                <span style={{ color: invite.isActive ? '#059669' : '#dc2626', fontWeight: 600 }}>
                  {invite.isActive ? '● Đang mở nhận' : '● Đã đóng'}
                </span>
              </div>
            </div>
          </div>
        ) : (
          <div>Không tìm thấy thông tin mã mời.</div>
        )}

        <div style={{ marginTop: '1.5rem', display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
          <button
            type="button"
            className="eo-btn-secondary"
            onClick={onClose}
          >
            Đóng
          </button>
        </div>
      </div>
    </div>
  );
}

