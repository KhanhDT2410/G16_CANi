import React, { useRef } from 'react';
import { ArrowRight, Lock, MapPin, ShieldCheck, Sparkles, Trash2, UploadCloud, UserPlus } from 'lucide-react';
import VenueLocationPicker from '../../../pages/eo/components/VenueLocationPicker';
import { isGibberishOrSpam } from '../../../pages/eo/utils/shiftValidation';
import { toDateTimeLocalInput, validateEventTimeRange } from '../../../pages/eo/utils/eventHelpers';
import DateTime24hInput from '../../../components/common/DateTime24hInput';
import { EVENT_DESCRIPTION_MAX_LENGTH } from '../types/eventCreation.constants';

/**
 * EventStepBasicInfo - Bước 1 tạo sự kiện:
 * Bố cục dọc gọn gàng: Thông tin & Giờ tổ chức (trên) + Bản đồ & Vùng lương (dưới).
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
  hasMatchingQuota = false,
  subscriptionInfo = null,
  loadingSubscription = false,
  onSelectMode,
  onGoToSubscription,
  onCancel,
  onSubmit,
}) {
  const fileInputRef = useRef(null);
  const currentMode = String(newEvent.mode || 'INVITE').toUpperCase() === 'MATCHING' ? 'MATCHING' : 'INVITE';
  const remainingEvents = Number(subscriptionInfo?.remainingEvents ?? 0);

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
      <div className="ecw-step1-split-grid">
        {/* CỘT TRÁI: THÔNG TIN CƠ BẢN + THỜI GIAN + POSTER */}
        <div className="ecw-step1-col">
          <section className="ecw-section-block is-flat" aria-label="Thông tin cơ bản sự kiện">
            <div className="ecw-section-head">
              <h4 className="ecw-section-title">Thông tin cơ bản &amp; Thời gian</h4>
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
                  <DateTime24hInput
                    min={toDateTimeLocalInput(new Date())}
                    required
                    ariaLabelPrefix="Thời Gian Bắt Đầu"
                    className={step1Errors.startTime || step1Errors.time ? 'has-error' : ''}
                    value={newEvent.startTime || ''}
                    onChange={(val) => handleTimeChange('startTime', val)}
                  />
                </div>
                <div className="eo-form-group ecw-no-mb">
                  <label>Thời Gian Kết Thúc *</label>
                  <DateTime24hInput
                    min={newEvent.startTime || toDateTimeLocalInput(new Date())}
                    required
                    ariaLabelPrefix="Thời Gian Kết Thúc"
                    className={step1Errors.endTime || step1Errors.time ? 'has-error' : ''}
                    value={newEvent.endTime || ''}
                    onChange={(val) => handleTimeChange('endTime', val)}
                  />
                </div>
              </div>
              {(step1Errors.time || step1Errors.startTime || step1Errors.endTime) && (
                <div className="ecw-field-error">
                  {step1Errors.time || step1Errors.startTime || step1Errors.endTime}
                </div>
              )}

              <div className="eo-form-group ecw-no-mb">
                <label htmlFor="ecw-event-description">
                  Mô Tả Quy Mô Sự Kiện (tối đa {EVENT_DESCRIPTION_MAX_LENGTH} ký tự)
                </label>
                <textarea
                  id="ecw-event-description"
                  rows="3"
                  maxLength={EVENT_DESCRIPTION_MAX_LENGTH}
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

              <div className="ecw-mode-picker" role="radiogroup" aria-label="Hình thức tuyển dụng">
                <div className="ecw-field-label-row">
                  <span>Hình thức tuyển dụng *</span>
                  <span className="ecw-mode-subnote">
                    {loadingSubscription
                      ? 'Đang kiểm tra gói...'
                      : hasMatchingQuota
                        ? `Còn ${remainingEvents} lượt ghép ca tự động`
                        : 'Chưa có gói · Miễn phí mời trực tiếp'}
                  </span>
                </div>
                <div className="ecw-mode-grid">
                  <button
                    type="button"
                    role="radio"
                    aria-checked={currentMode === 'INVITE'}
                    className={`ecw-mode-card ${currentMode === 'INVITE' ? 'is-selected is-free' : ''}`}
                    onClick={() => (onSelectMode ? onSelectMode('INVITE') : setNewEvent({ ...newEvent, mode: 'INVITE' }))}
                  >
                    <div className="ecw-mode-card-head">
                      <span className="ecw-mode-icon is-free">
                        <UserPlus size={15} aria-hidden="true" />
                      </span>
                      <span className="ecw-mode-badge is-free">Miễn phí · Mặc định</span>
                    </div>
                    <strong className="ecw-mode-title">Mời trực tiếp</strong>
                    <span className="ecw-mode-desc">
                      Tự tạo mã mời / QR / gửi link cho nhân sự hoặc đội quen. Không cần mua gói.
                    </span>
                  </button>

                  <button
                    type="button"
                    role="radio"
                    aria-checked={currentMode === 'MATCHING'}
                    aria-disabled={!hasMatchingQuota}
                    className={`ecw-mode-card ${currentMode === 'MATCHING' ? 'is-selected is-matching' : ''} ${!hasMatchingQuota ? 'is-locked' : ''}`}
                    onClick={() => (onSelectMode ? onSelectMode('MATCHING') : setNewEvent({ ...newEvent, mode: 'MATCHING' }))}
                  >
                    <div className="ecw-mode-card-head">
                      <span className={`ecw-mode-icon ${hasMatchingQuota ? 'is-matching' : 'is-locked'}`}>
                        {hasMatchingQuota ? <Sparkles size={15} aria-hidden="true" /> : <Lock size={15} aria-hidden="true" />}
                      </span>
                      <span className={`ecw-mode-badge ${hasMatchingQuota ? 'is-matching' : 'is-locked'}`}>
                        {hasMatchingQuota ? 'Trừ 1 lượt gói' : 'Cần mua gói'}
                      </span>
                    </div>
                    <strong className="ecw-mode-title">Tìm nhân sự tự động</strong>
                    <span className="ecw-mode-desc">
                      {hasMatchingQuota
                        ? 'Hệ thống tự đề xuất, điều phối nhân sự phù hợp và hỗ trợ khẩn cấp.'
                        : 'Mua gói dịch vụ để mở khóa ghép ca tự động & điều phối khẩn cấp.'}
                    </span>
                  </button>
                </div>

                {!hasMatchingQuota && (
                  <div className="ecw-mode-upsell-note">
                    <span>
                      {currentMode === 'MATCHING'
                        ? 'Bản nháp đang chọn Tìm nhân sự tự động nhưng bạn chưa có gói còn lượt. Chuyển sang Mời trực tiếp (Miễn phí) hoặc mua gói để đăng tuyển.'
                        : 'Bạn đang dùng chế độ Mời trực tiếp miễn phí. Muốn dùng ghép ca tự động?'}
                    </span>
                    {onGoToSubscription && (
                      <button type="button" className="ecw-mode-upsell-link" onClick={onGoToSubscription}>
                        Xem gói dịch vụ →
                      </button>
                    )}
                  </div>
                )}
              </div>

              <div className="ecw-step1-poster-col">
                <div className="ecw-field-label-row">
                  <span>Ảnh Poster (Tùy chọn)</span>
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
          <section className="ecw-section-block is-flat" aria-label="Địa điểm tổ chức">
            <div className="ecw-section-head">
              <h4 className="ecw-section-title">Địa điểm tổ chức &amp; Vùng lương</h4>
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
              {regionInfo.isResolved ? <ShieldCheck size={15} aria-hidden="true" /> : <MapPin size={15} aria-hidden="true" />}
              <div className="ecw-region-callout-body">
                <strong>
                  {regionInfo.isResolved
                    ? `${regionInfo.regionLabel} · Tối thiểu ${regionInfo.wage.toLocaleString('vi-VN')} đ/giờ`
                    : 'Chọn địa điểm trên bản đồ để xác định vùng lương'}
                </strong>
              </div>
            </div>
          </section>
        </div>
      </div>

      <div className="ecw-footer-bar ecw-sticky-footer">
        <button type="button" className="ecw-btn-secondary" onClick={onCancel}>
          Hủy bỏ
        </button>
        <button type="submit" disabled={submitting} className="ecw-btn-primary">
          <span>{submitting ? 'Đang lưu...' : hasCreatedEvent ? 'Lưu & tiếp tục' : 'Tiếp tục bước 2'}</span>
          <ArrowRight size={16} aria-hidden="true" />
        </button>
      </div>
    </form>
  );
}
