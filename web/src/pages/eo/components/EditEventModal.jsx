import React, { useState, useEffect, useRef } from 'react';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';
import DateTime24hInput from '../../../components/common/DateTime24hInput';
import VenueLocationPicker from './VenueLocationPicker';
import { hasActiveMatchingQuota, toDateTimeLocalInput, validateEventTimeRange } from '../utils/eventHelpers';
import { getCoordinatesFromAddress } from '../utils/geoUtils';

/**
 * EditEventModal
 * UC-11: Chỉnh sửa thông tin Sự kiện
 */
const EditEventModal = ({
  isOpen,
  onClose,
  event,
  onSubmit,
  submitting,
}) => {
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    venueAddress: '',
    venueLat: null,
    venueLng: null,
    venueCoordinatesConfirmed: false,
    eventDate: '',
    startTime: '',
    endTime: '',
    imageUrl: '',
    mode: 'MATCHING',
  });
  const [uploadingImg, setUploadingImg] = useState(false);
  const [hasMatchingQuota, setHasMatchingQuota] = useState(false);
  const fileInputRef = useRef(null);

  const toDateTimeInputVal = (date) => {
    if (!date) return '';
    const d = new Date(date);
    if (isNaN(d.getTime())) return '';
    const year = d.getFullYear();
    const month = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    const hours = String(d.getHours()).padStart(2, '0');
    const minutes = String(d.getMinutes()).padStart(2, '0');
    return `${year}-${month}-${day}T${hours}:${minutes}`;
  };

  useEffect(() => {
    if (event) {
      setFormData({
        name: event.name || '',
        description: event.description || '',
        venueAddress: event.venueAddress || '',
        venueLat: event.venueLat ?? 10.7328,
        venueLng: event.venueLng ?? 106.7214,
        venueCoordinatesConfirmed: Boolean(
          event.venueLat != null &&
          event.venueLng != null &&
          (event.venueAddress || '').trim()
        ),
        eventDate: event.eventDate ? event.eventDate.substring(0, 10) : '',
        startTime: event.startTime ? toDateTimeInputVal(event.startTime) : '',
        endTime: event.endTime ? toDateTimeInputVal(event.endTime) : '',
        imageUrl: event.imageUrl || '',
        mode: event.mode || 'INVITE',
      });
    }
  }, [event]);

  useEffect(() => {
    if (!isOpen || !event || event.status !== 'DRAFT') return undefined;
    let cancelled = false;
    eoService
      .getCurrentSubscription()
      .then((sub) => {
        if (!cancelled) setHasMatchingQuota(hasActiveMatchingQuota(sub));
      })
      .catch(() => {
        if (!cancelled) setHasMatchingQuota(false);
      });
    return () => {
      cancelled = true;
    };
  }, [isOpen, event]);

  if (!isOpen || !event) return null;
  const isDraftEvent = event.status === 'DRAFT';

  const handleImageUpload = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      showToast('Vui lòng chọn tệp hình ảnh (JPG, PNG, WEBP, GIF)', 'error');
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      showToast('Dung lượng ảnh tối đa là 5MB', 'error');
      return;
    }
    setUploadingImg(true);
    try {
      const res = await eoService.uploadImage(file);
      const url = res.url || res;
      setFormData((prev) => ({ ...prev, imageUrl: url }));
      showToast('Tải ảnh poster sự kiện thành công!', 'success');
    } catch (err) {
      showToast('Lỗi khi tải ảnh: ' + (err.response?.data?.message || err.message), 'error');
    } finally {
      setUploadingImg(false);
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  };

  const timeErrs = validateEventTimeRange(formData.startTime, formData.endTime, {
    allowPastStart: event.status !== 'DRAFT',
  });
  const liveTimeError = timeErrs.time || timeErrs.startTime || timeErrs.endTime || null;

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (liveTimeError) {
      showToast(liveTimeError, 'error');
      return;
    }
    if (!formData.venueAddress?.trim()) {
      showToast('Vui lòng chọn hoặc nhập địa điểm tổ chức sự kiện', 'error');
      return;
    }
    let nextLat = formData.venueLat;
    let nextLng = formData.venueLng;
    if (
      !formData.venueCoordinatesConfirmed &&
      formData.venueAddress &&
      formData.venueAddress.trim() !== (event.venueAddress || '').trim()
    ) {
      try {
        const coords = await getCoordinatesFromAddress(formData.venueAddress);
        if (coords?.lat != null && coords?.lng != null) {
          nextLat = coords.lat;
          nextLng = coords.lng;
        }
      } catch {
        // Giữ nguyên tọa độ cũ nếu geocoding lỗi
      }
    }
    const { venueCoordinatesConfirmed: _ignoredConfirmed, ...submitFields } = formData;
    const payload = {
      ...submitFields,
      venueAddress: formData.venueAddress.trim(),
      venueLat: nextLat,
      venueLng: nextLng,
      eventDate: formData.startTime ? formData.startTime.substring(0, 10) : formData.eventDate,
      startTime: formData.startTime ? new Date(formData.startTime).toISOString() : null,
      endTime: formData.endTime ? new Date(formData.endTime).toISOString() : null,
      imageUrl: formData.imageUrl?.trim() || null,
    };
    onSubmit(event.eventId, payload);
  };

  return (
    <div className="eo-modal-overlay">
      <div className="eo-modal-box" style={{ maxWidth: '680px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1.25rem' }}>
          <h3 style={{ margin: 0, fontSize: '1.25rem', fontWeight: 700, color: '#1e293b' }}>Chỉnh Sửa Thông Tin Sự Kiện</h3>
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

        <form onSubmit={handleSubmit}>
          <div className="eo-form-group">
            <label>Tên Sự Kiện *</label>
            <input
              type="text"
              required
              className="eo-form-input"
              value={formData.name}
              onChange={(e) => setFormData({ ...formData, name: e.target.value })}
            />
          </div>

          <div className="eo-form-group">
            <label>Mô Tả Sự Kiện</label>
            <textarea
              rows="3"
              className="eo-form-textarea"
              value={formData.description}
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
            />
          </div>

          <VenueLocationPicker
            address={formData.venueAddress}
            lat={formData.venueLat ?? 10.7328}
            lng={formData.venueLng ?? 106.7214}
            coordinatesConfirmed={formData.venueCoordinatesConfirmed}
            onLocationChange={({ address, lat, lng, venueCoordinatesConfirmed }) => {
              setFormData((prev) => ({
                ...prev,
                venueAddress: address,
                venueLat: lat,
                venueLng: lng,
                venueCoordinatesConfirmed: Boolean(venueCoordinatesConfirmed),
              }));
            }}
            required
          />

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
            <div className="eo-form-group">
              <label>Thời Gian Bắt Đầu</label>
              <DateTime24hInput
                min={event.status === 'DRAFT' ? toDateTimeLocalInput(new Date()) : undefined}
                ariaLabelPrefix="Thời Gian Bắt Đầu sự kiện"
                className={liveTimeError ? 'has-error' : ''}
                value={formData.startTime}
                onChange={(val) => setFormData({ ...formData, startTime: val })}
              />
            </div>

            <div className="eo-form-group">
              <label>Thời Gian Kết Thúc</label>
              <DateTime24hInput
                min={formData.startTime || undefined}
                ariaLabelPrefix="Thời Gian Kết Thúc sự kiện"
                className={liveTimeError ? 'has-error' : ''}
                value={formData.endTime}
                onChange={(val) => setFormData({ ...formData, endTime: val })}
              />
            </div>
          </div>
          {liveTimeError && (
            <div className="ecw-field-error" style={{ marginTop: '-0.5rem', marginBottom: '0.75rem' }}>
              {liveTimeError}
            </div>
          )}

          {/* ẢNH POSTER / BANNER SỰ KIỆN - CHỈ TẢI ẢNH TỪ MÁY TÍNH */}
          <div className="eo-form-group">
            <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span>Ảnh Poster / Banner Sự Kiện (Tùy chọn)</span>
              <span style={{ fontSize: '0.75rem', color: '#64748b' }}>Chỉ tải ảnh từ máy tính (JPG, PNG - Tối đa 5MB)</span>
            </label>

            <div style={{ display: 'flex', gap: '0.75rem', alignItems: 'center', marginBottom: '0.5rem', flexWrap: 'wrap' }}>
              <input
                type="file"
                ref={fileInputRef}
                accept="image/*"
                style={{ display: 'none' }}
                onChange={handleImageUpload}
              />
              <button
                type="button"
                disabled={uploadingImg}
                onClick={() => fileInputRef.current?.click()}
                className="eo-btn-secondary"
                style={{ fontSize: '0.825rem', padding: '0.45rem 0.95rem', whiteSpace: 'nowrap', fontWeight: 600 }}
              >
                {uploadingImg ? 'Đang tải ảnh lên...' : 'Tải ảnh từ máy tính'}
              </button>
              <span style={{ fontSize: '0.78rem', color: '#64748b' }}>
                {formData.imageUrl ? 'Đã chọn ảnh từ máy tính' : 'Chưa chọn ảnh từ máy tính'}
              </span>
            </div>

            {formData.imageUrl && (
              <div
                style={{
                  marginTop: '0.6rem',
                  borderRadius: '0.625rem',
                  border: '1px solid #cbd5e1',
                  overflow: 'hidden',
                  backgroundColor: '#f8fafc',
                }}
              >
                <img
                  src={formData.imageUrl}
                  alt="Ảnh bìa sự kiện"
                  style={{
                    width: '100%',
                    maxHeight: '240px',
                    objectFit: 'cover',
                    display: 'block',
                  }}
                  onError={(e) => {
                    e.target.style.display = 'none';
                  }}
                />
                <div
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                    padding: '0.45rem 0.85rem',
                    backgroundColor: '#ffffff',
                    borderTop: '1px solid #e2e8f0',
                  }}
                >
                  <span style={{ fontSize: '0.8rem', color: '#15803d', fontWeight: 600 }}>
                    Đã tải ảnh minh họa từ máy tính
                  </span>
                  <button
                    type="button"
                    onClick={() => setFormData({ ...formData, imageUrl: '' })}
                    style={{
                      background: 'none',
                      border: 'none',
                      color: '#dc2626',
                      fontSize: '0.8rem',
                      cursor: 'pointer',
                      fontWeight: 700,
                    }}
                  >
                    Gỡ ảnh
                  </button>
                </div>
              </div>
            )}
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
            <div className="eo-form-group">
              <label>Ngày Tổ Chức</label>
              <input
                type="date"
                className="eo-form-input"
                value={formData.eventDate}
                onChange={(e) => setFormData({ ...formData, eventDate: e.target.value })}
              />
            </div>

            <div className="eo-form-group">
              <label>Chế Độ Tuyển Dụng</label>
              <select
                className="eo-form-input"
                value={formData.mode}
                disabled={!isDraftEvent}
                onChange={(e) => setFormData({ ...formData, mode: e.target.value })}
              >
                <option value="INVITE">Mời trực tiếp (Miễn phí)</option>
                <option value="MATCHING" disabled={!hasMatchingQuota && event.mode !== 'MATCHING'}>
                  {hasMatchingQuota || event.mode === 'MATCHING'
                    ? 'Tìm nhân sự tự động'
                    : 'Tìm nhân sự tự động (Cần mua gói còn lượt)'}
                </option>
              </select>
              {!isDraftEvent && (
                <small style={{ display: 'block', marginTop: 4, color: '#64748b', fontSize: '0.75rem' }}>
                  Chỉ có thể đổi chế độ tuyển dụng khi sự kiện còn ở trạng thái Bản nháp.
                </small>
              )}
            </div>
          </div>

          <div className="eo-modal-footer">
            <button type="button" className="eo-btn-secondary" onClick={onClose}>
              Hủy
            </button>
            <button type="submit" className="eo-btn-primary" disabled={submitting}>
              {submitting ? 'Đang lưu...' : 'Lưu thay đổi'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default EditEventModal;

