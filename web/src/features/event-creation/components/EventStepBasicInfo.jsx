import React, { useRef } from 'react';
import { ArrowRight, Clock, MapPin, ShieldCheck, Trash2, UploadCloud } from 'lucide-react';
import VenueLocationPicker from '../../../pages/eo/components/VenueLocationPicker';
import { isGibberishOrSpam } from '../../../pages/eo/utils/shiftValidation';
import { toDateTimeLocalInput, validateEventTimeRange } from '../../../pages/eo/utils/eventHelpers';
import { getDurationHours } from '../utils/shiftFormHelpers';

/**
 * EventStepBasicInfo - Bước 1 tạo sự kiện:
 * Bố cục 2 cột cân đối: Thông tin & Giờ tổ chức (trái) + Bản đồ & Vùng lương (phải).
 */
export default function EventStepBasicInfo({
  newEvent,
  setNewEvent,
  step1Errors,
  setStep1Errors,
  uploadingEventImg,
  onUploadEventImage,
  regionInfo,
  submitting,
  hasCreatedEvent,
  onCancel,
  onSubmit,
}) {
  const fileInputRef = useRef(null);
  const durationHours =
    newEvent.startTime && newEvent.endTime
      ? getDurationHours(newEvent.startTime, newEvent.endTime)
      : null;

  const handleTimeChange = (field, value) => {
    const nextData = { ...newEvent, [field]: value };
    setNewEvent(nextData);
    const tErrs = validateEventTimeRange(nextData.startTime, nextData.endTime, { allowPastStart: false });
    setStep1Errors((prev) => ({
      ...prev,
      startTime: tErrs.startTime || null,
      endTime: tErrs.endTime || null,
      time: tErrs.time || null,
    }));
  };

  return (
    <form onSubmit={onSubmit} className="animate-fade-in-up">
      <div className="ecw-step-intro">
        <div>
          <h3>Bước 1: Khởi Tạo Sự Kiện &amp; Địa Điểm</h3>
          <p>
            Nhập tên, khung giờ tổ chức và ghim vị trí chính xác để CANi đối chiếu sàn lương vùng và bán kính tuyển dụng.
          </p>
        </div>
      </div>

      <div className="ecw-step1-split-grid">
        {/* CỘT TRÁI: THÔNG TIN CƠ BẢN + THỜI GIAN + POSTER */}
        <div className="ecw-step1-col">
          <section className="ecw-section-block" aria-label="Thông tin cơ bản sự kiện">
            <div className="ecw-section-head">
              <h4 className="ecw-section-title">
                <span className="ecw-section-accent" aria-hidden="true" />
                <span>1. Thông tin cơ bản &amp; Thời gian</span>
              </h4>
              {durationHours !== null && newEvent.startTime && newEvent.endTime && !step1Errors.time && (
                <span className="ecw-duration-pill">
                  <Clock size={13} aria-hidden="true" />
                  <span>{durationHours} giờ</span>
                </span>
              )}
            </div>

            <div className="ecw-step1-fields">
              <div className="eo-form-group ecw-no-mb">
                <label>Tên Sự Kiện *</label>
                <input
                  type="text"
                  required
                  className={`eo-form-input ${step1Errors.name ? 'has-error' : ''}`}
                  placeholder="Ví dụ: Triển lãm Công nghệ TechExpo 2026"
                  value={newEvent.name}
                  onChange={(e) => {
                    setNewEvent({ ...newEvent, name: e.target.value });
                    if (step1Errors.name) setStep1Errors((prev) => ({ ...prev, name: null }));
                  }}
                  onBlur={() => {
                    const val = newEvent.name?.trim() || '';
                    if (!val) setStep1Errors((prev) => ({ ...prev, name: 'Vui lòng nhập tên sự kiện.' }));
                    else if (val.length < 6) {
                      setStep1Errors((prev) => ({ ...prev, name: 'Tên sự kiện quá ngắn (tối thiểu 6 ký tự).' }));
                    } else if (isGibberishOrSpam(val)) {
                      setStep1Errors((prev) => ({
                        ...prev,
                        name: 'Tên sự kiện không hợp lệ hoặc chứa chuỗi ký tự vô nghĩa.',
                      }));
                    }
                  }}
                />
                {step1Errors.name && <div className="ecw-field-error">{step1Errors.name}</div>}
              </div>

              <div className="eo-form-row ecw-no-mb">
                <div className="eo-form-group ecw-no-mb">
                  <label>Thời Gian Bắt Đầu *</label>
                  <input
                    type="datetime-local"
                    min={toDateTimeLocalInput(new Date())}
                    required
                    className={`eo-form-input ${step1Errors.startTime || step1Errors.time ? 'has-error' : ''}`}
                    value={newEvent.startTime || ''}
                    onChange={(e) => handleTimeChange('startTime', e.target.value)}
                  />
                </div>
                <div className="eo-form-group ecw-no-mb">
                  <label>Thời Gian Kết Thúc *</label>
                  <input
                    type="datetime-local"
                    min={newEvent.startTime || toDateTimeLocalInput(new Date())}
                    required
                    className={`eo-form-input ${step1Errors.endTime || step1Errors.time ? 'has-error' : ''}`}
                    value={newEvent.endTime || ''}
                    onChange={(e) => handleTimeChange('endTime', e.target.value)}
                  />
                </div>
              </div>
              {(step1Errors.time || step1Errors.startTime || step1Errors.endTime) && (
                <div className="ecw-field-error">
                  {step1Errors.time || step1Errors.startTime || step1Errors.endTime}
                </div>
              )}

              <div className="eo-form-group ecw-no-mb">
                <label>Mô Tả Quy Mô Sự Kiện</label>
                <textarea
                  rows="3"
                  className={`eo-form-textarea ${step1Errors.description ? 'has-error' : ''}`}
                  placeholder="Mô tả quy mô (ví dụ: hội nghị 300 khách, khu vực sảnh A, yêu cầu tác phong...)"
                  value={newEvent.description}
                  onChange={(e) => {
                    setNewEvent({ ...newEvent, description: e.target.value });
                    if (step1Errors.description) setStep1Errors((prev) => ({ ...prev, description: null }));
                  }}
                  onBlur={() => {
                    const val = newEvent.description?.trim() || '';
                    if (val && val.length < 3) {
                      setStep1Errors((prev) => ({ ...prev, description: 'Mô tả quá ngắn (tối thiểu 3 ký tự).' }));
                    } else if (val && isGibberishOrSpam(val)) {
                      setStep1Errors((prev) => ({ ...prev, description: 'Mô tả chứa chuỗi ký tự vô nghĩa.' }));
                    }
                  }}
                />
                {step1Errors.description && <div className="ecw-field-error">{step1Errors.description}</div>}
              </div>

              <div className="ecw-step1-poster-col">
                <div className="ecw-field-label-row">
                  <span>Ảnh Poster (Tùy chọn)</span>
                  <span className="ecw-field-hint">Max 5MB • JPG, PNG, WEBP</span>
                </div>
                <input
                  type="file"
                  ref={fileInputRef}
                  accept="image/*"
                  style={{ display: 'none' }}
                  onChange={(e) => {
                    const file = e.target.files?.[0];
                    if (file) onUploadEventImage(file);
                    e.target.value = '';
                  }}
                />
                {!newEvent.imageUrl ? (
                  <button
                    type="button"
                    disabled={uploadingEventImg}
                    onClick={() => fileInputRef.current?.click()}
                    className="ecw-upload-dropzone is-compact"
                  >
                    <span className="ecw-upload-icon" aria-hidden="true">
                      <UploadCloud size={18} />
                    </span>
                    <span className="ecw-upload-title">
                      {uploadingEventImg ? 'Đang tải ảnh lên...' : 'Tải ảnh poster từ máy tính'}
                    </span>
                  </button>
                ) : (
                  <div className="ecw-poster-preview">
                    <img src={newEvent.imageUrl} alt="Ảnh bìa sự kiện" onError={(e) => (e.target.style.display = 'none')} />
                    <div className="ecw-poster-bar">
                      <span className="ecw-poster-status">Đã tải ảnh poster</span>
                      <div className="ecw-poster-actions">
                        <button
                          type="button"
                          disabled={uploadingEventImg}
                          onClick={() => fileInputRef.current?.click()}
                          className="ecw-text-btn is-primary"
                        >
                          {uploadingEventImg ? 'Đang tải...' : 'Đổi ảnh'}
                        </button>
                        <button
                          type="button"
                          onClick={() => setNewEvent({ ...newEvent, imageUrl: '' })}
                          className="ecw-text-btn is-danger"
                        >
                          <Trash2 size={13} aria-hidden="true" /> Gỡ
                        </button>
                      </div>
                    </div>
                  </div>
                )}
              </div>
            </div>
          </section>
        </div>

        {/* CỘT PHẢI: ĐỊA ĐIỂM BẢN ĐỒ + THẺ VÙNG LƯƠNG */}
        <div className="ecw-step1-col">
          <section className="ecw-section-block" aria-label="Địa điểm tổ chức">
            <div className="ecw-section-head">
              <h4 className="ecw-section-title">
                <span className="ecw-section-accent is-cyan" aria-hidden="true" />
                <span>2. Địa điểm tổ chức &amp; Vùng lương</span>
              </h4>
            </div>

            <VenueLocationPicker
              address={newEvent.venueAddress}
              lat={newEvent.venueLat}
              lng={newEvent.venueLng}
              coordinatesConfirmed={newEvent.venueCoordinatesConfirmed}
              onLocationChange={({ address, lat, lng, locationPicked, venueCoordinatesConfirmed }) => {
                setNewEvent((prev) => ({
                  ...prev,
                  venueAddress: address,
                  venueLat: lat,
                  venueLng: lng,
                  locationPicked,
                  venueCoordinatesConfirmed,
                }));
                if (step1Errors.venueAddress) {
                  setStep1Errors((prev) => ({ ...prev, venueAddress: null }));
                }
              }}
              required
            />
            {step1Errors.venueAddress && <div className="ecw-field-error">{step1Errors.venueAddress}</div>}

            <div className={`ecw-region-callout ${regionInfo.isResolved ? 'is-resolved' : ''}`}>
              {regionInfo.isResolved ? <ShieldCheck size={16} aria-hidden="true" /> : <MapPin size={16} aria-hidden="true" />}
              <div className="ecw-region-callout-body">
                <strong>
                  {regionInfo.isResolved
                    ? `${regionInfo.regionLabel} • Sàn pháp lý ${regionInfo.wage.toLocaleString('vi-VN')} đ/giờ`
                    : 'Chưa xác định vùng lương'}
                </strong>
                <span>
                  {regionInfo.isResolved
                    ? 'CANi sẽ tự động đối chiếu mức sàn này khi bạn thiết lập thù lao ở Bước 2.'
                    : 'Nhập địa chỉ hoặc kéo ghim trên bản đồ để áp dụng sàn lương chính xác.'}
                </span>
              </div>
            </div>
          </section>
        </div>
      </div>

      <div className="ecw-footer-bar ecw-sticky-footer">
        <button type="button" className="ecw-btn-secondary" onClick={onCancel}>
          Hủy Bỏ
        </button>
        <button type="submit" disabled={submitting} className="ecw-btn-primary">
          <span>{submitting ? 'Đang lưu...' : hasCreatedEvent ? 'Lưu Thay Đổi & Tiếp Tục' : 'Tiếp Tục Sang Bước 2'}</span>
          <ArrowRight size={16} aria-hidden="true" />
        </button>
      </div>
    </form>
  );
}
