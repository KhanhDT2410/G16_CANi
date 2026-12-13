import React, { useState, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { QRCodeSVG } from 'qrcode.react';
import { eoService } from '../../../services/eoService';

const ROTATE_SECONDS = 20;

const ShiftQrModal = ({
  shift,
  onClose,
  initialMode = 'CHECKIN',
  attendanceSummary,
}) => {
  const [activeTab, setActiveTab] = useState(initialMode);
  const [requestVersion, setRequestVersion] = useState(0);
  const [result, setResult] = useState(null);
  const [countdown, setCountdown] = useState(ROTATE_SECONDS);
  const shiftId = shift.shiftId;
  const activeResult = result?.version === requestVersion && result.shiftId === shiftId ? result : null;
  const qrData = activeResult?.data;

  useEffect(() => {
    let cancelled = false;

    async function loadQr() {
      try {
        const data = await eoService.getShiftQr(shiftId);
        if (data?.shiftId !== shiftId || !data.checkinQrContent || !data.checkoutQrContent) {
          throw new Error('Máy chủ chưa trả về mã QR cho ca này.');
        }
        if (!cancelled) {
          setCountdown(ROTATE_SECONDS);
          setResult({ shiftId, version: requestVersion, data });
        }
      } catch (error) {
        if (!cancelled) {
          setResult({
            shiftId,
            version: requestVersion,
            error: error.response?.data?.message || 'Không lấy được mã QR. Vui lòng thử lại.',
          });
        }
      }
    }

    loadQr();
    return () => { cancelled = true; };
  }, [shiftId, requestVersion]);

  useEffect(() => {
    if (!qrData) return undefined;
    const deadline = Date.now() + ROTATE_SECONDS * 1000;
    const tick = setInterval(() => {
      setCountdown(Math.max(0, Math.ceil((deadline - Date.now()) / 1000)));
    }, 1000);
    const refresh = setTimeout(() => setRequestVersion((version) => version + 1), ROTATE_SECONDS * 1000);
    return () => {
      clearInterval(tick);
      clearTimeout(refresh);
    };
  }, [qrData]);

  const isCheckin = activeTab === 'CHECKIN';
  const accentColor = isCheckin ? '#2563eb' : '#0d9488';
  const currentPayload = isCheckin ? qrData?.checkinQrContent : qrData?.checkoutQrContent;
  const handleManualRefresh = () => setRequestVersion((version) => version + 1);
  const progressPercent = Math.round((countdown / ROTATE_SECONDS) * 100);

  return createPortal(
    <div className="eo-modal-overlay" style={{ zIndex: 100000 }} onClick={onClose}>
      <style>{`
        @media print {
          .eo-modal-overlay, .shift-qr-modal-container {
            display: none !important;
          }
        }
      `}</style>
      <div className="eo-modal-box shift-qr-modal-container" role="dialog" aria-modal="true"
        aria-labelledby="shift-qr-title" style={{ maxWidth: 490, textAlign: 'center' }}
        onClick={(event) => event.stopPropagation()}>
        {/* Header */}
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <h3 id="shift-qr-title" style={{ margin: 0, textAlign: 'left', fontSize: '1.15rem', fontWeight: 700, color: '#1e293b' }}>
              Mã QR điểm danh
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            style={{
              background: 'none',
              border: 'none',
              fontSize: '0.9rem',
              cursor: 'pointer',
              color: '#64748b',
              fontWeight: 600,
            }}
          >
            Đóng
          </button>
        </div>

        {/* Tab Switcher: Check-in vs Check-out */}
        <div style={{ display: 'flex', background: '#f1f5f9', borderRadius: 8, padding: 4, marginBottom: '1rem' }}>
          <button
            type="button"
            aria-pressed={isCheckin}
            onClick={() => setActiveTab('CHECKIN')}
            style={{
              flex: 1,
              padding: '8px 12px',
              border: 'none',
              borderRadius: 6,
              background: isCheckin ? '#2563eb' : 'transparent',
              color: isCheckin ? '#ffffff' : '#64748b',
              fontWeight: 600,
              fontSize: '0.85rem',
              cursor: 'pointer',
              transition: 'all 0.2s',
            }}
          >
            Điểm danh vào ca
          </button>
          <button
            type="button"
            aria-pressed={!isCheckin}
            onClick={() => setActiveTab('CHECKOUT')}
            style={{
              flex: 1,
              padding: '8px 12px',
              border: 'none',
              borderRadius: 6,
              background: !isCheckin ? '#0d9488' : 'transparent',
              color: !isCheckin ? '#ffffff' : '#64748b',
              fontWeight: 600,
              fontSize: '0.85rem',
              cursor: 'pointer',
              transition: 'all 0.2s',
            }}
          >
            Điểm danh kết ca
          </button>
        </div>

        <div style={{ marginBottom: '0.75rem', fontSize: '0.9rem', color: '#1e293b' }}>
          <strong>{shift.jobType}</strong>
          {(qrData?.eventName || shift.eventName) && <> · {qrData?.eventName || shift.eventName}</>}
          {attendanceSummary && <div>{attendanceSummary}</div>}
        </div>

        {!activeResult ? (
          <div role="status" style={{ padding: '3rem 0', color: '#64748b' }}>
            Đang tạo mã QR bảo mật...
          </div>
        ) : activeResult.error ? (
          <div>
            <p role="alert">{activeResult.error}</p>
            <button type="button" className="eo-btn-secondary" onClick={handleManualRefresh}>Thử lại</button>
          </div>
        ) : (
          <div>

            {/* Countdown Bar & Refresh Row */}
            <div style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              backgroundColor: '#eff6ff',
              border: '1px solid #bfdbfe',
              padding: '0.45rem 0.85rem',
              borderRadius: '0.5rem',
              marginBottom: '0.85rem',
              fontSize: '0.825rem',
            }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', color: '#1e40af', fontWeight: 600 }}>
                <span className="pulse-dot" style={{ display: 'inline-block', width: 8, height: 8, borderRadius: '50%', backgroundColor: '#2563eb' }} />
                <span>Mã tự động đổi sau: <strong>{countdown}s</strong></span>
              </div>
              <button
                type="button"
                onClick={handleManualRefresh}
                style={{
                  background: 'none',
                  border: 'none',
                  color: '#2563eb',
                  fontWeight: 600,
                  fontSize: '0.8rem',
                  cursor: 'pointer',
                  display: 'flex',
                  alignItems: 'center',
                  gap: '0.25rem',
                }}
                title="Đổi mã QR ngay lập tức"
              >
                Đổi mã ngay
              </button>
            </div>

            {/* Thanh tiến trình thời gian */}
            <div style={{ width: '100%', height: '4px', backgroundColor: '#e2e8f0', borderRadius: '2px', marginBottom: '1rem', overflow: 'hidden' }}>
              <div
                style={{
                  height: '100%',
                  width: `${progressPercent}%`,
                  backgroundColor: countdown <= 5 ? '#ef4444' : accentColor,
                  transition: 'width 1s linear, background-color 0.3s',
                }}
              />
            </div>

            {/* QR Card Frame - Render trực tiếp bằng SVG */}
            <div style={{
              background: '#ffffff',
              padding: 16,
              borderRadius: 16,
              display: 'inline-block',
              border: `2px solid ${accentColor}`,
              boxShadow: '0 8px 24px rgba(0,0,0,0.08)',
              position: 'relative',
            }}>
              <QRCodeSVG
                value={currentPayload}
                size={230}
                level="M"
                marginSize={4}
                fgColor="#0f172a"
              />
            </div>

            {/* Cảnh báo an toàn: KHÔNG CHO IN RA GIẤY */}
            <div style={{
              backgroundColor: '#fffbeb',
              border: '1px solid #fde68a',
              borderRadius: '0.625rem',
              padding: '0.75rem 1rem',
              marginTop: '1.25rem',
              textAlign: 'left',
              fontSize: '0.8rem',
              color: '#92400e',
              lineHeight: 1.5,
            }}>
              <div style={{ fontWeight: 700, marginBottom: '0.25rem', display: 'flex', alignItems: 'center', gap: '0.35rem' }}>
                <span>Quét mã tại địa điểm tổ chức</span>
              </div>
              <div>
                Mở trình quét trong ứng dụng CANi và hướng camera vào mã đang hiển thị. Ứng dụng kiểm tra vị trí khi điểm danh.
              </div>
            </div>
          </div>
        )}
      </div>
    </div>,
    document.body
  );
};

export default ShiftQrModal;
