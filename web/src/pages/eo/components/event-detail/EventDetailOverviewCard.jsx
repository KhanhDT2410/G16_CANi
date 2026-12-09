import React, { useState } from 'react';
import { Calendar, Check, ChevronDown, ChevronUp, Copy, MapPin, Users } from 'lucide-react';
import { showToast } from '../../../../components/common/Toast';
import { getDynamicEventStatus } from '../../utils/eventHelpers';

function getEventMonogram(name = '') {
  const words = String(name || '')
    .trim()
    .split(/\s+/)
    .filter(Boolean);
  if (words.length === 0) return 'SK';
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase();
  return (words[0][0] + words[words.length - 1][0]).toUpperCase();
}

/**
 * EventDetailOverviewCard - Khối tổng quan sự kiện 2 cột gọn gàng theo chuẩn SaaS.
 * Ảnh bìa bên trái giữ kích thước vừa phải để không đẩy thông số & ca làm xuống dưới màn hình.
 */
export default function EventDetailOverviewCard({
  event,
  asPage = false,
  chromeConnected = false,
  formatDate,
  formatDateTimeRange,
  onClose,
}) {
  const [imgFailed, setImgFailed] = useState(false);
  const [showTechMeta, setShowTechMeta] = useState(false);
  const [descExpanded, setDescExpanded] = useState(false);
  const [copiedId, setCopiedId] = useState(false);

  const dynStatus = getDynamicEventStatus(event);
  const isInvite = event?.mode === 'INVITE' || event?.mode === 'INVITE_ONLY';
  const descText = String(event?.description || '').trim();
  const isLongDesc = descText.length > 180;

  const handleCopyId = () => {
    if (!event?.eventId) return;
    navigator.clipboard?.writeText(event.eventId);
    setCopiedId(true);
    showToast('Đã sao chép mã sự kiện!', 'success');
    setTimeout(() => setCopiedId(false), 1800);
  };

  return (
    <section
      className={`ed-overview-card ${chromeConnected ? 'is-chrome-connected' : ''}`}
      aria-label="Tổng quan sự kiện"
    >
      <div className="ed-overview-layout">
        {/* Cột trái: Ảnh bìa compact hoặc Monogram placeholder */}
        <div className="ed-cover-col">
          {event?.imageUrl && !imgFailed ? (
            <img
              src={event.imageUrl}
              alt={event.name}
              className="ed-cover-img"
              onError={() => setImgFailed(true)}
            />
          ) : (
            <div className="ed-cover-placeholder" aria-hidden="true">
              <span className="ed-cover-monogram">{getEventMonogram(event?.name)}</span>
              <span className="ed-cover-tag">CANi Event</span>
            </div>
          )}
        </div>

        {/* Cột phải: Tiêu đề, Badge, Metadata 3 cột, Mô tả & Mã sự kiện ẩn gọn */}
        <div className="ed-overview-main">
          <div className="ed-title-row">
            <div className="ed-title-group">
              {asPage ? (
                <h1 className="ed-event-title">{event?.name}</h1>
              ) : (
                <h3 className="ed-event-title">{event?.name}</h3>
              )}
              <div className="ed-status-row">
                <span className={`detail-status-pill ${dynStatus.colorClass || 'blue'}`}>
                  ● {dynStatus.label}
                </span>
                {event?.createdAt && (
                  <span className="ed-created-date">Ngày tạo: {formatDate(event.createdAt)}</span>
                )}
              </div>
            </div>

            {!asPage && onClose && (
              <button type="button" className="event-detail-close-btn" onClick={onClose} aria-label="Đóng">
                ✕
              </button>
            )}
          </div>

          <div className="ed-meta-grid">
            <div className="ed-meta-cell">
              <span className="ed-meta-icon">
                <Calendar size={15} aria-hidden="true" />
              </span>
              <div className="ed-meta-text">
                <span className="ed-meta-label">Thời gian sự kiện</span>
                <span className="ed-meta-value">{formatDateTimeRange(event?.startTime, event?.endTime)}</span>
              </div>
            </div>

            <div className="ed-meta-cell">
              <span className="ed-meta-icon">
                <MapPin size={15} aria-hidden="true" />
              </span>
              <div className="ed-meta-text">
                <span className="ed-meta-label">Địa điểm tổ chức</span>
                <span className="ed-meta-value" title={event?.venueAddress}>
                  {event?.venueAddress || 'Chưa cập nhật địa chỉ cụ thể'}
                </span>
              </div>
            </div>

            <div className="ed-meta-cell">
              <span className="ed-meta-icon is-cyan">
                <Users size={15} aria-hidden="true" />
              </span>
              <div className="ed-meta-text">
                <span className="ed-meta-label">Chế độ tuyển dụng</span>
                <span className="ed-meta-value">
                  <span className="mode-badge-pill">
                    {isInvite ? 'Mời trực tiếp (Liên kết / QR)' : 'Điều phối tự động'}
                  </span>
                </span>
              </div>
            </div>
          </div>

          {descText && (
            <div className="ed-desc-inline">
              <p className={`ed-desc-text ${!descExpanded && isLongDesc ? 'is-clamped' : ''}`}>
                {descText}
              </p>
              {isLongDesc && (
                <button
                  type="button"
                  className="ed-desc-more-btn"
                  onClick={() => setDescExpanded((prev) => !prev)}
                >
                  {descExpanded ? 'Thu gọn' : 'Xem thêm mô tả'}
                </button>
              )}
            </div>
          )}

          {event?.eventId && (
            <div className="ed-tech-row">
              <button
                type="button"
                className="ed-tech-toggle"
                onClick={() => setShowTechMeta((prev) => !prev)}
                aria-expanded={showTechMeta}
              >
                <span>Thông tin định danh sự kiện</span>
                {showTechMeta ? <ChevronUp size={13} aria-hidden="true" /> : <ChevronDown size={13} aria-hidden="true" />}
              </button>

              {showTechMeta && (
                <div className="ed-event-id-box">
                  <span className="ed-id-label">Mã sự kiện:</span>
                  <code className="ed-id-code">{event.eventId}</code>
                  <button type="button" className="ed-copy-id-btn" onClick={handleCopyId}>
                    {copiedId ? <Check size={12} aria-hidden="true" /> : <Copy size={12} aria-hidden="true" />}
                    <span>{copiedId ? 'Đã chép' : 'Sao chép'}</span>
                  </button>
                </div>
              )}
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
