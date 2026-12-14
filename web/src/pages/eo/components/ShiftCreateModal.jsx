import React, { useEffect, useRef, useState } from 'react';
import BaseModal from '../../../components/common/BaseModal';
import { showToast } from '../../../components/common/Toast';
import { eoService } from '../../../services/eoService';
import { ShiftFormPanel, computeShiftedArrivalTime } from '../../../features/event-creation';
import { calculateShiftRiskAnalysis } from '../hooks/useShifts';
import { validateAllowance, validateDuplicateShift, validateJobType, validateShiftWageAgainstFloor } from '../utils/shiftValidation';
import { validateShiftArrivalTime, validateShiftTimeRange } from '../utils/eventHelpers';
import './EventCreatePage.css';

/**
 * ShiftCreateModal - Modal thêm ca làm việc lẻ cho sự kiện đã có.
 */
const ShiftCreateModal = ({
  isOpen,
  onClose,
  onSubmit,
  newShift,
  setNewShift,
  roles,
  onRoleChange,
  shiftDurationHours = 4,
  calculateShiftTotal,
  skillTaxonomy = [],
  venueAddress = '',
  venueLat = null,
  venueLng = null,
  existingShifts = [],
  submitting = false,
}) => {
  const [shiftErrors, setShiftErrors] = useState({});
  const [wageBenchmark, setWageBenchmark] = useState(null);
  const [apiResolvedRegion, setApiResolvedRegion] = useState(null);
  const [wageMode, setWageMode] = useState('HOURLY');
  const safeHours = Math.max(0.5, Number(shiftDurationHours || 4));
  const [shiftPackageWage, setShiftPackageWage] = useState(
    Math.round(Number(newShift?.hourlyWage || 50000) * safeHours)
  );
  const submitLockRef = useRef(false);

  useEffect(() => {
    setApiResolvedRegion(null);
    if (!isOpen || (!venueAddress && venueLat == null && venueLng == null)) return undefined;
    let cancelled = false;
    eoService
      .resolveWageRegion({ address: venueAddress, lat: venueLat, lng: venueLng })
      .then((res) => {
        if (!cancelled && res) setApiResolvedRegion(res);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [isOpen, venueAddress, venueLat, venueLng]);

  if (!isOpen) return null;

  const totalCost = calculateShiftTotal ? calculateShiftTotal() : 0;
  const riskInfo = calculateShiftRiskAnalysis(newShift, venueAddress, venueLat, venueLng);
  const liveTimeError = validateShiftTimeRange(newShift.startTime, newShift.endTime, null, null, {
    allowPastStart: false,
  });
  const liveArrivalError = validateShiftArrivalTime(newShift.arrivalTime, newShift.startTime);

  const handleSwitchWageMode = (mode) => {
    setWageMode(mode);
    if (mode === 'PER_SHIFT') {
      setShiftPackageWage(Math.round(Number(newShift.hourlyWage || 50000) * safeHours));
    }
  };

  const handlePackageWageChange = (val) => {
    const raw = typeof val === 'string' ? val.replace(/^0+(?=\d)/, '') : String(val ?? '');
    const pkg = raw === '' ? '' : Math.max(0, parseFloat(raw) || 0);
    setShiftPackageWage(pkg);
    const computedHourly = Math.max(0, Math.round((Number(pkg) || 0) / safeHours));
    setNewShift((prev) => ({ ...prev, hourlyWage: computedHourly }));
  };

  const handleShiftTimeChange = (field, value) => {
    const nextStart = field === 'startTime' ? value : newShift.startTime;
    const nextEnd = field === 'endTime' ? value : newShift.endTime;
    const s = new Date(nextStart);
    const en = new Date(nextEnd);
    const dur = !isNaN(s.getTime()) && !isNaN(en.getTime()) && en > s
      ? parseFloat(((en - s) / 3600000).toFixed(1))
      : safeHours;
    const nextArrival =
      field === 'startTime'
        ? computeShiftedArrivalTime(newShift.startTime, value, newShift.arrivalTime)
        : newShift.arrivalTime;

    if (wageMode === 'PER_SHIFT') {
      const computed = Math.max(1, Math.round(Number(shiftPackageWage || 0) / Math.max(0.5, dur)));
      setNewShift({ ...newShift, [field]: value, arrivalTime: nextArrival, hourlyWage: computed });
    } else {
      setNewShift({ ...newShift, [field]: value, arrivalTime: nextArrival });
    }
  };

  const handleFormSubmit = async (e) => {
    e.preventDefault();
    if (submitting || submitLockRef.current) return;
    const err = validateJobType(newShift.jobType);
    if (err) {
      setShiftErrors((prev) => ({ ...prev, jobType: err }));
      showToast(err, 'error');
      return;
    }
    const dupErr = validateDuplicateShift(newShift, existingShifts);
    if (dupErr) {
      setShiftErrors((prev) => ({ ...prev, jobType: dupErr }));
      showToast(dupErr, 'error');
      return;
    }
    const allowanceErr = validateAllowance(newShift.allowance);
    if (allowanceErr) {
      setShiftErrors((prev) => ({ ...prev, allowance: allowanceErr }));
      showToast(allowanceErr, 'error');
      return;
    }
    const wageCheck = validateShiftWageAgainstFloor({
      hourlyWage: newShift.hourlyWage,
      benchmark: wageBenchmark,
      resolvedRegion: apiResolvedRegion,
      venueAddress,
      venueLat,
      venueLng,
    });
    if (!wageCheck.isValid) {
      setShiftErrors((prev) => ({ ...prev, hourlyWage: wageCheck.error }));
      showToast(wageCheck.error, 'error');
      return;
    }
    if (liveTimeError) {
      showToast(liveTimeError, 'error');
      return;
    }
    if (liveArrivalError) {
      showToast(liveArrivalError, 'error');
      return;
    }
    setShiftErrors({});
    submitLockRef.current = true;
    try {
      await onSubmit?.(e);
    } finally {
      submitLockRef.current = false;
    }
  };

  return (
    <BaseModal
      isOpen={isOpen}
      onClose={onClose}
      size="xl"
      tone="brand"
      title="Thêm ca làm việc"
      footer={
        <>
          <button type="button" className="ecw-btn-secondary" onClick={onClose} disabled={submitting}>
            Đóng
          </button>
          <button type="submit" form="create-shift-form" className="ecw-btn-primary" disabled={submitting}>
            {submitting ? 'Đang lưu ca...' : 'Lưu ca làm việc'}
          </button>
        </>
      }
    >
      <form id="create-shift-form" onSubmit={handleFormSubmit}>
        <ShiftFormPanel
          shiftData={newShift}
          setShiftData={setNewShift}
          errors={shiftErrors}
          setErrors={setShiftErrors}
          roles={roles}
          onRoleChange={(val) => {
            onRoleChange ? onRoleChange(val) : setNewShift((prev) => ({ ...prev, jobType: val }));
            if (shiftErrors.jobType) setShiftErrors((prev) => ({ ...prev, jobType: null }));
          }}
          wageMode={wageMode}
          onSwitchWageMode={handleSwitchWageMode}
          shiftPackageWage={shiftPackageWage}
          onPackageWageChange={(val, isSync) => (isSync ? setShiftPackageWage(val) : handlePackageWageChange(val))}
          durationHours={safeHours}
          shiftTotalCost={totalCost}
          riskAnalysis={riskInfo}
          onShiftTimeChange={handleShiftTimeChange}
          onBenchmarkLoaded={setWageBenchmark}
          venueAddress={venueAddress}
          venueLat={venueLat}
          venueLng={venueLng}
          skillTaxonomy={skillTaxonomy}
          defaultAdvancedOpen={true}
          datalistId="create-shift-roles-list"
        />
      </form>
    </BaseModal>
  );
};

export default ShiftCreateModal;
