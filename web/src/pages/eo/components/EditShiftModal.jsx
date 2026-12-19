import React, { useEffect, useState } from 'react';
import BaseModal from '../../../components/common/BaseModal';
import { showToast } from '../../../components/common/Toast';
import { eoService } from '../../../services/eoService';
import {
  ShiftFormPanel,
  toDateTimeInputVal,
} from '../../../features/event-creation';
import {
  calculateShiftRiskAnalysis,
  normalizeChecklistItems,
  serializeChecklistItems,
} from '../hooks/useShifts';
import { getShiftEditRestrictions, validateShiftArrivalTime, validateShiftTimeRange } from '../utils/eventHelpers';
import { computeShiftCost, getShiftBillableHours } from '../utils/wageCalculationHelpers';
import { validateAllowance, validateDuplicateShift, validateJobType, validateShiftWageAgainstFloor } from '../utils/shiftValidation';
import './EventCreatePage.css';

/**
 * EditShiftModal - UC-18: Chỉnh sửa Ca làm việc dùng chung ShiftFormPanel & BaseModal.
 */
const EditShiftModal = ({
  isOpen,
  onClose,
  shift,
  event = null,
  roles = [],
  onSubmit,
  submitting,
  skillTaxonomy = [],
  existingShifts = [],
}) => {
  const [wageMode, setWageMode] = useState('HOURLY');
  const [shiftPackageWage, setShiftPackageWage] = useState(200000);
  const [errors, setErrors] = useState({});
  const [formError, setFormError] = useState(null);
  const [apiResolvedRegion, setApiResolvedRegion] = useState(null);
  const [formData, setFormData] = useState({
    jobType: '',
    description: '',
    startTime: '',
    endTime: '',
    arrivalTime: '',
    requiredWorkers: 2,
    hourlyWage: 50000,
    allowance: 0,
    minReliabilityScore: 60,
    dressCode: '',
    requiredSkills: [],
    performedSkillId: null,
    disableAutoPerformedSkill: false,
    skillRequirements: [],
    customSkillNotes: '',
    checklistItems: [],
  });

  const effectiveAddress = shift?.locationAddress || event?.venueAddress || '';
  const effectiveLat = shift?.locationLat ?? event?.venueLat ?? null;
  const effectiveLng = shift?.locationLng ?? event?.venueLng ?? null;

  useEffect(() => {
    setApiResolvedRegion(null);
    if (!isOpen || !shift) return undefined;
    let cancelled = false;
    eoService
      .resolveWageRegion({ address: effectiveAddress, lat: effectiveLat, lng: effectiveLng })
      .then((res) => {
        if (!cancelled && res) setApiResolvedRegion(res);
      })
      .catch(() => { });
    return () => {
      cancelled = true;
    };
  }, [isOpen, shift, effectiveAddress, effectiveLat, effectiveLng]);

  useEffect(() => {
    if (!shift) return;
    setErrors({});
    setFormError(null);
    const sTime = toDateTimeInputVal(shift.startTime) || '2026-11-20T08:00';
    const eTime = toDateTimeInputVal(shift.endTime) || '2026-11-20T12:00';
    const hWage = Number(shift.hourlyWage || 50000);
    const dur = getShiftBillableHours(sTime, eTime);
    const defaultArrival =
      shift.arrivalTime &&
        shift.startTime &&
        new Date(shift.arrivalTime).getTime() !== new Date(shift.startTime).getTime()
        ? toDateTimeInputVal(shift.arrivalTime)
        : '';

    setWageMode('HOURLY');
    setShiftPackageWage(Math.round(hWage * dur));
    setFormData({
      jobType: shift.jobType || '',
      description: shift.description || '',
      startTime: sTime,
      endTime: eTime,
      arrivalTime: defaultArrival,
      requiredWorkers: shift.requiredWorkers || 2,
      hourlyWage: hWage,
      allowance: shift.allowance || 0,
      minReliabilityScore: shift.minReliabilityScore || 60,
      dressCode: shift.dressCode || '',
      requiredSkills: Array.isArray(shift.requiredSkills) ? shift.requiredSkills : [],
      performedSkillId: shift.performedSkillId || null,
      disableAutoPerformedSkill: !shift.performedSkillId,
      skillRequirements: Array.isArray(shift.skillRequirements) ? shift.skillRequirements : [],
      customSkillNotes: shift.customSkillNotes || '',
      checklistItems: normalizeChecklistItems(shift.checklistItems || shift.checklist),
    });
  }, [shift]);

  if (!isOpen || !shift) return null;

  const { lockTimeAndMoney, minRequiredWorkers, confirmedWorkers } = getShiftEditRestrictions(shift, event);
  const billableHours = getShiftBillableHours(formData.startTime, formData.endTime);
  const totalCost = computeShiftCost(formData);
  const riskInfo = calculateShiftRiskAnalysis(formData, effectiveAddress, effectiveLat, effectiveLng);

  const handleTimeChange = (field, value) => {
    if (lockTimeAndMoney) return;
    const nextStart = field === 'startTime' ? value : formData.startTime;
    const nextEnd = field === 'endTime' ? value : formData.endTime;
    const nextDur = getShiftBillableHours(nextStart, nextEnd);
    const tErr = validateShiftTimeRange(nextStart, nextEnd, shift?.eventStartTime, shift?.eventEndTime, {
      allowPastStart: true,
    });
    let nextHourly = formData.hourlyWage;
    if (wageMode === 'PER_SHIFT') {
      nextHourly = Math.max(1, Math.round(Number(shiftPackageWage || 0) / nextDur));
      setFormData((prev) => ({ ...prev, [field]: value, hourlyWage: nextHourly }));
    } else {
      setFormData((prev) => ({ ...prev, [field]: value }));
      setShiftPackageWage(Math.round(Number(formData.hourlyWage || 0) * nextDur));
    }
    const wageCheck = validateShiftWageAgainstFloor({
      hourlyWage: nextHourly,
      resolvedRegion: apiResolvedRegion,
      venueAddress: effectiveAddress,
      venueLat: effectiveLat,
      venueLng: effectiveLng,
    });
    setErrors((prev) => ({ ...prev, time: tErr, hourlyWage: wageCheck.isValid ? null : wageCheck.error }));
    if (formError && !tErr && wageCheck.isValid) setFormError(null);
  };

  const handlePackageWageChange = (val) => {
    if (lockTimeAndMoney) return;
    const raw = typeof val === 'string' ? val.replace(/^0+(?=\d)/, '') : String(val ?? '');
    const pkg = raw === '' ? '' : Math.max(0, parseFloat(raw) || 0);
    setShiftPackageWage(pkg);
    const computedHourly = Math.max(0, Math.round((Number(pkg) || 0) / billableHours));
    setFormData((prev) => ({ ...prev, hourlyWage: computedHourly }));
    const wageCheck = validateShiftWageAgainstFloor({
      hourlyWage: computedHourly,
      resolvedRegion: apiResolvedRegion,
      venueAddress: effectiveAddress,
      venueLat: effectiveLat,
      venueLng: effectiveLng,
    });
    setErrors((prev) => ({ ...prev, hourlyWage: wageCheck.isValid ? null : wageCheck.error }));
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    if (submitting) return;
    const jErr =
      validateJobType(formData.jobType) ||
      validateDuplicateShift(formData, existingShifts, { excludeShiftId: shift?.shiftId });
    const tErr = lockTimeAndMoney
      ? null
      : validateShiftTimeRange(formData.startTime, formData.endTime, shift?.eventStartTime, shift?.eventEndTime, {
        allowPastStart: true,
      });
    const aErr = lockTimeAndMoney || !formData.arrivalTime
      ? null
      : validateShiftArrivalTime(formData.arrivalTime, formData.startTime);
    const wageCheck = validateShiftWageAgainstFloor({
      hourlyWage: lockTimeAndMoney ? Number(shift.hourlyWage || 0) : formData.hourlyWage,
      resolvedRegion: apiResolvedRegion,
      venueAddress: effectiveAddress,
      venueLat: effectiveLat,
      venueLng: effectiveLng,
    });
    const wErr = lockTimeAndMoney || wageCheck.isValid ? null : wageCheck.error;
    const parsedWorkers = Number(formData.requiredWorkers);
    const wkErr = !formData.requiredWorkers || parsedWorkers < 1
      ? 'Số nhân sự cần tuyển tối thiểu là 1 người.'
      : parsedWorkers < minRequiredWorkers
        ? `Ca đã vào giờ diễn ra, số nhân sự cần tuyển không được nhỏ hơn ${confirmedWorkers} người đã nhận ca.`
        : null;
    const existingAllowance = Math.max(0, Number(shift.allowance || 0));
    const nextAllowance = Math.max(0, Number(formData.allowance || 0));
    let alErr = validateAllowance(formData.allowance);
    if (!alErr && lockTimeAndMoney && nextAllowance < existingAllowance) {
      alErr = `Ca đã vào giờ diễn ra, chỉ được thêm phụ cấp (tối thiểu ${existingAllowance.toLocaleString('vi-VN')} đ).`;
    }

    setErrors({ jobType: jErr, time: tErr, hourlyWage: wErr, workers: wkErr, allowance: alErr });
    const firstError = jErr || tErr || aErr || wErr || wkErr || alErr;
    if (firstError) {
      setFormError(firstError);
      showToast(firstError, 'error');
      return;
    }
    setFormError(null);
    onSubmit(shift.shiftId, {
      ...formData,
      jobType: lockTimeAndMoney ? shift.jobType : formData.jobType,
      description: lockTimeAndMoney ? (shift.description || '') : formData.description,
      startTime: lockTimeAndMoney && shift.startTime ? shift.startTime : new Date(formData.startTime).toISOString(),
      endTime: lockTimeAndMoney && shift.endTime ? shift.endTime : new Date(formData.endTime).toISOString(),
      arrivalTime: lockTimeAndMoney
        ? shift.arrivalTime || null
        : formData.arrivalTime
          ? new Date(formData.arrivalTime).toISOString()
          : null,
      requiredSkills: lockTimeAndMoney
        ? (Array.isArray(shift.requiredSkills) ? shift.requiredSkills : [])
        : (Array.isArray(formData.requiredSkills) ? formData.requiredSkills : []),
      performedSkillId: lockTimeAndMoney ? (shift.performedSkillId || null) : null,
      disableAutoPerformedSkill: lockTimeAndMoney ? false : Boolean(formData.disableAutoPerformedSkill),
      skillRequirements: lockTimeAndMoney
        ? (Array.isArray(shift.skillRequirements) ? shift.skillRequirements : [])
        : (Array.isArray(formData.skillRequirements) ? formData.skillRequirements : []),
      customSkillNotes: lockTimeAndMoney ? (shift.customSkillNotes || null) : (formData.customSkillNotes?.trim() || null),
      dressCode: lockTimeAndMoney ? (shift.dressCode || '') : (formData.dressCode || ''),
      requiredWorkers: lockTimeAndMoney ? Number(shift.requiredWorkers || 1) : Math.max(minRequiredWorkers, parsedWorkers || 1),
      hourlyWage: lockTimeAndMoney ? Number(shift.hourlyWage || 0) : Number(formData.hourlyWage || 0),
      allowance: nextAllowance,
      minReliabilityScore: lockTimeAndMoney ? Number(shift.minReliabilityScore ?? 60) : Number(formData.minReliabilityScore || 60),
      checklist: lockTimeAndMoney ? (shift.checklist || '') : serializeChecklistItems(formData.checklistItems),
    });
  };

  return (
    <BaseModal
      isOpen={isOpen}
      onClose={onClose}
      size="xl"
      tone="brand"
      title="Chỉnh sửa ca làm việc"
      footer={
        <>
          <button type="button" className="ecw-btn-secondary" onClick={onClose} disabled={submitting}>
            Hủy bỏ
          </button>
          <button type="submit" form="edit-shift-form" className="ecw-btn-primary" disabled={submitting}>
            {submitting ? 'Đang cập nhật...' : 'Lưu thay đổi'}
          </button>
        </>
      }
    >
      {lockTimeAndMoney && (
        <div className="ecw-edit-lock-callout">
          <strong>Ca làm việc đã vào giờ diễn ra:</strong> Bạn chỉ được{' '}
          <strong>thêm / tăng Phụ cấp thêm</strong>, toàn bộ các trường thông tin khác của ca được khóa để giữ đúng cam kết với nhân sự.
        </div>
      )}

      {formError && (
        <div className="eo-form-alert-error" role="alert">
          <strong>Dữ liệu chưa hợp lệ:</strong> {formError}
        </div>
      )}

      <form id="edit-shift-form" onSubmit={handleSubmit}>
        <ShiftFormPanel
          shiftData={formData}
          setShiftData={setFormData}
          errors={errors}
          setErrors={setErrors}
          roles={roles}
          onRoleChange={(val) => {
            setFormData((prev) => ({ ...prev, jobType: val }));
            if (errors.jobType) setErrors((prev) => ({ ...prev, jobType: null }));
            if (formError) setFormError(null);
          }}
          wageMode={wageMode}
          onSwitchWageMode={(mode) => {
            if (lockTimeAndMoney) return;
            setWageMode(mode);
            if (mode === 'PER_SHIFT') {
              setShiftPackageWage(Math.round(Number(formData.hourlyWage || 50000) * billableHours));
            }
          }}
          shiftPackageWage={shiftPackageWage}
          onPackageWageChange={(val, isSync) => (isSync ? setShiftPackageWage(val) : handlePackageWageChange(val))}
          shiftTotalCost={totalCost}
          riskAnalysis={riskInfo}
          onShiftTimeChange={handleTimeChange}
          venueAddress={effectiveAddress}
          venueLat={effectiveLat}
          venueLng={effectiveLng}
          eventStartTime={shift?.eventStartTime || event?.startTime || null}
          eventEndTime={shift?.eventEndTime || event?.endTime || null}
          skillTaxonomy={skillTaxonomy}
          allowPastStart={true}
          lockTimeAndMoney={lockTimeAndMoney}
          minRequiredWorkers={minRequiredWorkers}
          confirmedWorkers={confirmedWorkers}
          showMinReliabilityScore={true}
          showShiftImageUpload={false}
          defaultAdvancedOpen={true}
          datalistId="edit-shift-roles-list"
        />
      </form>
    </BaseModal>
  );
};

export default EditShiftModal;
