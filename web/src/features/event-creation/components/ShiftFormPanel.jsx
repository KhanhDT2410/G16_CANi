import React from 'react';
import { ROLES } from '../../../pages/eo/hooks/useShifts';
import { isGibberishOrSpam, validateAllowance, validateJobType } from '../../../pages/eo/utils/shiftValidation';
import {
  toDateTimeLocalInput,
  validateShiftArrivalTime,
  validateShiftTimeRange,
} from '../../../pages/eo/utils/eventHelpers';
import {
  formatShiftDuration,
  getShiftBillableHours,
  getShiftDurationMinutes,
  MIN_BILLABLE_HOURS,
} from '../../../pages/eo/utils/wageCalculationHelpers';
import ShiftArrivalTimeField from '../../../pages/eo/components/ShiftArrivalTimeField';
import DateTime24hInput from '../../../components/common/DateTime24hInput';
import ShiftChecklistEditor from '../../../pages/eo/components/ShiftChecklistEditor';
import WageBenchmarkBox from '../../../pages/eo/components/WageBenchmarkBox';
import { resolveAutoPerformedSkill } from '../../../pages/eo/utils/skillDisplayUtils';
import ShiftAdvancedPanel from './ShiftAdvancedPanel';

/**
 * ShiftFormPanel - Biểu mẫu cấu hình Ca làm việc rõ ràng theo 5 nhóm thông tin,
 * dùng chung cho EventCreationWizardModal (Bước 2), ShiftCreateModal và EditShiftModal.
 */
export default function ShiftFormPanel({
  shiftData,
  setShiftData,
  errors = {},
  setErrors = null,
  roles = ROLES,
  onRoleChange,
  wageMode,
  onSwitchWageMode,
  shiftPackageWage,
  onPackageWageChange,
  shiftTotalCost,
  riskAnalysis,
  onShiftTimeChange,
  onBenchmarkLoaded,
  venueAddress = '',
  venueLat = null,
  venueLng = null,
  eventStartTime = null,
  eventEndTime = null,
  skillTaxonomy = [],
  allowPastStart = false,
  lockTimeAndMoney = false,
  minRequiredWorkers = 1,
  confirmedWorkers = 0,
  showMinReliabilityScore = false,
  showShiftImageUpload = true,
  defaultAdvancedOpen = false,
  datalistId = 'shift-roles-list',
}) {
  const durationMinutes = getShiftDurationMinutes(shiftData.startTime, shiftData.endTime);
  const billableHours = getShiftBillableHours(shiftData.startTime, shiftData.endTime);
  const minimumBillableMinutes = MIN_BILLABLE_HOURS * 60;

  const activeTaxonomyRoles = Array.isArray(skillTaxonomy)
    ? skillTaxonomy
        .filter((s) => s && s.isActive !== false && s.name)
        .map((s) => s.name)
    : [];
  const mergedRoleSuggestions = activeTaxonomyRoles.length > 0
    ? Array.from(new Set([...activeTaxonomyRoles, ...(Array.isArray(roles) ? roles : [])]))
    : roles;

  const autoMatchedSkill = resolveAutoPerformedSkill(
    shiftData.jobType,
    shiftData.requiredSkills,
    skillTaxonomy
  );
  const isAutoSkillDisabled = Boolean(shiftData.disableAutoPerformedSkill);

  const liveTimeError = lockTimeAndMoney
    ? null
    : validateShiftTimeRange(shiftData.startTime, shiftData.endTime, eventStartTime, eventEndTime, {
        allowPastStart,
      });
  const liveArrivalError = lockTimeAndMoney
    ? null
    : validateShiftArrivalTime(shiftData.arrivalTime, shiftData.startTime);

  const handleNumericKeyDown = (e) => {
    if (e.key === '-' || e.key === 'e') e.preventDefault();
  };

  return (
    <div className="ecw-shift-form-fields">
      {/* 1. VỊ TRÍ & NHIỆM VỤ */}
      <section className="ecw-flat-section" aria-label="Vị trí và mô tả ca làm việc">
        <div className="ecw-flat-section-head">
          <h5 className="ecw-flat-section-title">1. Vị trí &amp; Nhiệm vụ</h5>
        </div>

        <div className="ecw-shift-section-body">
          <div className="eo-form-group ecw-no-mb">
            <label>Vị Trí / Vai Trò *</label>
            <input
              type="text"
              list={datalistId}
              className={`eo-form-input ${errors.jobType ? 'has-error' : ''}`}
              placeholder="Chọn gợi ý hoặc tự nhập chức danh (VD: MC song ngữ, Barista, Kỹ thuật LED...)"
              value={shiftData.jobType || ''}
              onChange={(e) => onRoleChange(e.target.value)}
              onBlur={() => setErrors?.((prev) => ({ ...prev, jobType: validateJobType(shiftData.jobType) }))}
              required
            />
            <datalist id={datalistId}>
              {mergedRoleSuggestions.map((role) => (
                <option key={role} value={role} />
              ))}
            </datalist>
            {errors.jobType && <div className="ecw-field-error">{errors.jobType}</div>}
            {autoMatchedSkill && !lockTimeAndMoney && (
              <div
                style={{
                  marginTop: '0.35rem',
                  fontSize: '0.75rem',
                  color: isAutoSkillDisabled ? '#64748b' : '#0369a1',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  gap: '0.5rem',
                  flexWrap: 'wrap',
                }}
              >
                <span>
                  {isAutoSkillDisabled
                    ? 'Ca phổ thông — không gắn kỹ năng tích lũy SP sau ca.'
                    : `Tích lũy sau ca: +20 điểm kỹ năng "${autoMatchedSkill.name}" (không lọc đầu vào)`}
                </span>
                <button
                  type="button"
                  onClick={() =>
                    setShiftData((prev) => ({
                      ...prev,
                      disableAutoPerformedSkill: !prev.disableAutoPerformedSkill,
                      performedSkillId: !prev.disableAutoPerformedSkill ? null : prev.performedSkillId,
                    }))
                  }
                  style={{
                    border: 'none',
                    background: 'transparent',
                    padding: 0,
                    fontSize: '0.73rem',
                    fontWeight: 600,
                    color: '#475569',
                    textDecoration: 'underline',
                    cursor: 'pointer',
                  }}
                >
                  {isAutoSkillDisabled ? 'Bật lại' : 'Bỏ gắn'}
                </button>
              </div>
            )}
          </div>

          <div className="eo-form-group ecw-no-mb">
            <label>Mô Tả Công Việc *</label>
            <textarea
              rows="2"
              required
              className={`eo-form-textarea ${errors.description ? 'has-error' : ''}`}
              placeholder="VD: Hỗ trợ đón tiếp khách, hướng dẫn vị trí, điều phối micro..."
              value={shiftData.description || ''}
              onChange={(e) => {
                setShiftData((prev) => ({ ...prev, description: e.target.value }));
                if (errors.description) setErrors?.((prev) => ({ ...prev, description: null }));
              }}
              onBlur={() => {
                const desc = shiftData.description?.trim() || '';
                let err = null;
                if (!desc) err = 'Vui lòng nhập mô tả nhiệm vụ công việc cho ca làm.';
                else if (desc.length < 6) err = 'Mô tả công việc quá ngắn (tối thiểu 6 ký tự).';
                else if (isGibberishOrSpam(desc)) {
                  err = 'Mô tả công việc không hợp lệ hoặc chứa chuỗi ký tự vô nghĩa.';
                }
                setErrors?.((prev) => ({ ...prev, description: err }));
              }}
            />
            {errors.description && <div className="ecw-field-error">{errors.description}</div>}
          </div>
        </div>
      </section>

      {/* 2. THỜI GIAN CA LÀM VIỆC */}
      <section className="ecw-flat-section" aria-label="Thời gian ca làm việc">
        <div className="ecw-flat-section-head">
          <h5 className="ecw-flat-section-title">2. Thời gian ca làm</h5>
        </div>

        <div className="ecw-shift-section-body">
          <div className="eo-form-row ecw-no-mb">
            <div className="eo-form-group ecw-no-mb">
              <label>Thời Gian Bắt Đầu *</label>
              <DateTime24hInput
                min={allowPastStart ? undefined : toDateTimeLocalInput(new Date())}
                disabled={lockTimeAndMoney}
                required
                ariaLabelPrefix="Thời Gian Bắt Đầu ca"
                className={liveTimeError || errors.time ? 'has-error' : ''}
                value={shiftData.startTime || ''}
                onChange={(val) => onShiftTimeChange('startTime', val)}
              />
            </div>
            <div className="eo-form-group ecw-no-mb">
              <label>Thời Gian Kết Thúc *</label>
              <DateTime24hInput
                min={allowPastStart ? undefined : shiftData.startTime || toDateTimeLocalInput(new Date())}
                disabled={lockTimeAndMoney}
                required
                ariaLabelPrefix="Thời Gian Kết Thúc ca"
                className={liveTimeError || errors.time ? 'has-error' : ''}
                value={shiftData.endTime || ''}
                onChange={(val) => onShiftTimeChange('endTime', val)}
              />
            </div>
          </div>
          {(liveTimeError || errors.time) && (
            <div className="ecw-inline-alert-error">{liveTimeError || errors.time}</div>
          )}

          {!lockTimeAndMoney && (
            <ShiftArrivalTimeField
              startTime={shiftData.startTime}
              arrivalTime={shiftData.arrivalTime}
              onChange={(val) => setShiftData((prev) => ({ ...prev, arrivalTime: val }))}
              error={liveArrivalError}
            />
          )}
        </div>
      </section>

      {/* 3. NHÂN SỰ & THÙ LAO */}
      <section className="ecw-flat-section" aria-label="Số lượng nhân sự và thù lao">
        <div className="ecw-flat-section-head">
          <h5 className="ecw-flat-section-title">3. Nhân sự &amp; Thù lao</h5>
          <div className="ecw-segmented-toggle">
            <button
              type="button"
              disabled={lockTimeAndMoney}
              onClick={() => onSwitchWageMode('HOURLY')}
              className={`ecw-segmented-btn ${wageMode === 'HOURLY' ? 'is-active' : ''}`}
            >
              Theo giờ (VNĐ/h)
            </button>
            <button
              type="button"
              disabled={lockTimeAndMoney}
              onClick={() => onSwitchWageMode('PER_SHIFT')}
              className={`ecw-segmented-btn ${wageMode === 'PER_SHIFT' ? 'is-active' : ''}`}
            >
              Trọn gói/ca
            </button>
          </div>
        </div>

        <div className="ecw-shift-section-body">
          <div className="ecw-form-row-3">
            <div className="eo-form-group ecw-no-mb">
              <label>Số Nhân Sự Cần Tuyển *</label>
              <input
                type="number"
                min={minRequiredWorkers}
                required
                disabled={lockTimeAndMoney}
                className={`eo-form-input ${errors.workers ? 'has-error' : ''}`}
                value={shiftData.requiredWorkers ?? ''}
                onFocus={(e) => e.target.select()}
                onKeyDown={handleNumericKeyDown}
                onChange={(e) => {
                  const raw = e.target.value.replace(/^0+(?=\d)/, '');
                  if (raw === '') {
                    setShiftData((prev) => ({ ...prev, requiredWorkers: '' }));
                    return;
                  }
                  const parsed = parseInt(raw, 10);
                  setShiftData((prev) => ({
                    ...prev,
                    requiredWorkers: isNaN(parsed) ? '' : Math.max(0, parsed),
                  }));
                }}
                onBlur={() => {
                  if (!shiftData.requiredWorkers || Number(shiftData.requiredWorkers) < minRequiredWorkers) {
                    setShiftData((prev) => ({ ...prev, requiredWorkers: minRequiredWorkers }));
                  }
                }}
              />
              {errors.workers && <div className="ecw-field-error">{errors.workers}</div>}
              {confirmedWorkers > 0 && (
                <div className="ecw-field-hint">Đã nhận ca: {confirmedWorkers} người</div>
              )}
            </div>

            <div className="eo-form-group ecw-no-mb">
              <label>
                {wageMode === 'HOURLY' ? 'Thù Lao Theo Giờ (đ/giờ) *' : 'Thù Lao Trọn Gói (đ/ca) *'}
              </label>
              <input
                type="number"
                min="1"
                step="any"
                required
                disabled={lockTimeAndMoney}
                className={`eo-form-input ${errors.hourlyWage ? 'has-error' : ''}`}
                value={wageMode === 'HOURLY' ? shiftData.hourlyWage ?? '' : shiftPackageWage ?? ''}
                onFocus={(e) => e.target.select()}
                onKeyDown={handleNumericKeyDown}
                onChange={(e) => {
                  const raw = e.target.value.replace(/^0+(?=\d)/, '');
                  if (wageMode === 'HOURLY') {
                    const val = raw === '' ? '' : Math.max(0, parseFloat(raw));
                    setShiftData((prev) => ({ ...prev, hourlyWage: val }));
                    onPackageWageChange?.(Math.round((Number(val) || 0) * billableHours), true);
                  } else {
                    onPackageWageChange?.(raw, false);
                  }
                  if (errors.hourlyWage) setErrors?.((prev) => ({ ...prev, hourlyWage: null }));
                }}
              />
              {errors.hourlyWage ? (
                <div className="ecw-field-error">{errors.hourlyWage}</div>
              ) : (
                <div className="ecw-wage-equiv">
                  {wageMode === 'HOURLY'
                    ? `= ${Math.round(Number(shiftData.hourlyWage || 0) * billableHours).toLocaleString('vi-VN')} đ/ca`
                    : `~ ${Number(shiftData.hourlyWage || 0).toLocaleString('vi-VN')} đ/giờ`}
                </div>
              )}
            </div>

            <div className="eo-form-group ecw-no-mb">
              <label>Phụ Cấp Thêm (VNĐ)</label>
              <input
                type="number"
                min="0"
                step="1000"
                className={`eo-form-input ${errors.allowance ? 'has-error' : ''}`}
                value={shiftData.allowance ?? ''}
                onFocus={(e) => e.target.select()}
                onKeyDown={handleNumericKeyDown}
                onChange={(e) => {
                  const raw = e.target.value.replace(/^0+(?=\d)/, '');
                  const val = raw === '' ? '' : Math.max(0, parseFloat(raw));
                  setShiftData((prev) => ({ ...prev, allowance: val }));
                  if (errors.allowance) setErrors?.((prev) => ({ ...prev, allowance: null }));
                }}
                onBlur={() => {
                  const nextVal = shiftData.allowance === '' || isNaN(shiftData.allowance) ? 0 : shiftData.allowance;
                  if (shiftData.allowance === '' || isNaN(shiftData.allowance)) {
                    setShiftData((prev) => ({ ...prev, allowance: 0 }));
                  }
                  const err = validateAllowance(nextVal);
                  setErrors?.((prev) => ({ ...prev, allowance: err }));
                }}
              />
              {errors.allowance && <div className="ecw-field-error">{errors.allowance}</div>}
            </div>
          </div>

          <WageBenchmarkBox
            jobType={shiftData.jobType}
            jobTypeError={errors.jobType}
            hourlyWage={shiftData.hourlyWage}
            startTime={shiftData.startTime}
            endTime={shiftData.endTime}
            venueAddress={venueAddress}
            venueLat={venueLat}
            venueLng={venueLng}
            onSelectWage={(chosenWage) => {
              if (lockTimeAndMoney) return;
              setShiftData((prev) => ({ ...prev, hourlyWage: chosenWage }));
              onPackageWageChange?.(Math.round(chosenWage * billableHours), true);
              if (errors.hourlyWage) setErrors?.((prev) => ({ ...prev, hourlyWage: null }));
            }}
            onBenchmarkLoaded={onBenchmarkLoaded}
          />

          {riskAnalysis && (
            <div
              className={`ecw-risk-bar ${
                riskAnalysis.level === 'HIGH' ? 'is-high' : riskAnalysis.level === 'MEDIUM' ? 'is-medium' : ''
              }`}
            >
              <div className="ecw-risk-bar-top">
                <span className="ecw-risk-label">{riskAnalysis.label}</span>
                {!lockTimeAndMoney && riskAnalysis.level !== 'LOW' && (
                  <button
                    type="button"
                    className="ecw-risk-fix-btn"
                    onClick={() => {
                      const nextWage = Math.max(
                        Number(shiftData.hourlyWage || 0),
                        riskAnalysis.recommendation.defaultWage
                      );
                      setShiftData((prev) => ({
                        ...prev,
                        hourlyWage: nextWage,
                        maxDistanceKm: Math.max(Number(prev.maxDistanceKm || 15), 15),
                      }));
                      onPackageWageChange?.(Math.round(nextWage * billableHours), true);
                    }}
                  >
                    Tối ưu ngay để dễ tìm nhân sự
                  </button>
                )}
              </div>
              {riskAnalysis.reasons?.length > 0 && riskAnalysis.level !== 'LOW' && (
                <ul className="ecw-risk-reasons">
                  {riskAnalysis.reasons.map((reason, rIdx) => (
                    <li key={rIdx}>{reason}</li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </div>
      </section>

      {/* 4. ĐẦU VIỆC & MINH CHỨNG (Đưa trực tiếp ra ngoài để EO dễ tạo/chọn ngay) */}
      <section className="ecw-flat-section" aria-label="Đầu việc và minh chứng trong ca">
        <div className="ecw-flat-section-head">
          <h5 className="ecw-flat-section-title">4. Đầu việc &amp; Minh chứng</h5>
        </div>

        <ShiftChecklistEditor
          embedded
          items={shiftData.checklistItems}
          onChange={(updatedItems) => setShiftData((prev) => ({ ...prev, checklistItems: updatedItems }))}
          jobType={shiftData.jobType}
        />
      </section>

      {/* 5. TÙY CHỌN BỔ SUNG (Kỹ năng yêu cầu, Trang phục, Bán kính & Ảnh ca) */}
      <ShiftAdvancedPanel
        shiftData={shiftData}
        setShiftData={setShiftData}
        skillTaxonomy={skillTaxonomy}
        defaultOpen={defaultAdvancedOpen}
        showMinReliabilityScore={showMinReliabilityScore}
        showShiftImageUpload={showShiftImageUpload}
        lockTimeAndMoney={lockTimeAndMoney}
      />

      {/* DỰ TOÁN CA */}
      <div className="ecw-cost-preview">
        <div className="ecw-cost-preview-top">
          <span className="ecw-cost-preview-label">
            Chi phí dự kiến cho {shiftData.requiredWorkers || 1} người
          </span>
          <span className="ecw-cost-preview-amount">
            {Math.round(shiftTotalCost || 0).toLocaleString('vi-VN')} đ
          </span>
        </div>
        <div className="ecw-cost-preview-note">
          Thời lượng ca: <strong>{formatShiftDuration(durationMinutes)}</strong>
          {durationMinutes !== null && durationMinutes < minimumBillableMinutes &&
            ` · Tính thù lao tối thiểu ${minimumBillableMinutes} phút`}
        </div>
      </div>
    </div>
  );
}
