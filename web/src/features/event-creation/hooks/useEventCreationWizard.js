import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';
import { showConfirm } from '../../../components/common/PromptModal';
import { resolveShiftRecruitmentRadius } from '../../../utils/shiftRecruitmentRadius';
import {
  ROLES,
  WAGE_RECOMMENDATIONS_MAP,
  calculateShiftRiskAnalysis,
  normalizeChecklistItems,
} from '../../../pages/eo/hooks/useShifts';
import {
  isGibberishOrSpam,
  resolveWageRegionInfo,
  validateAllowance,
  validateDuplicateShift,
  validateJobType,
  validateShiftWageAgainstFloor,
} from '../../../pages/eo/utils/shiftValidation';
import {
  hasActiveMatchingQuota,
  validateEventTimeRange,
  validateShiftArrivalTime,
  validateShiftTimeRange,
} from '../../../pages/eo/utils/eventHelpers';
import { getCoordinatesFromAddress } from '../../../pages/eo/utils/geoUtils';
import { computeShiftCost, getShiftBillableHours } from '../../../pages/eo/utils/wageCalculationHelpers';
import { EVENT_DESCRIPTION_MAX_LENGTH } from '../types/eventCreation.constants';
import {
  buildShiftPayload,
  computeShiftedArrivalTime,
  createDefaultWizardShift,
  toDateTimeInputVal,
} from '../utils/shiftFormHelpers';

const WIZARD_DRAFT_STORAGE_KEY = 'cani_eo_wizard_draft_id';

const getStoredDraftId = () => {
  try {
    return typeof window !== 'undefined' ? sessionStorage.getItem(WIZARD_DRAFT_STORAGE_KEY) || '' : '';
  } catch {
    return '';
  }
};

const setStoredDraftId = (id) => {
  try {
    if (typeof window === 'undefined') return;
    if (id) sessionStorage.setItem(WIZARD_DRAFT_STORAGE_KEY, String(id));
    else sessionStorage.removeItem(WIZARD_DRAFT_STORAGE_KEY);
  } catch {
    // ignore storage errors
  }
};

export function useEventCreationWizard({
  isOpen,
  controlledStep,
  draftEventId = '',
  onStepChange,
  onClose,
  onSuccess,
  onEventCreated,
  newEvent,
  setNewEvent,
  skillTaxonomy = [],
}) {
  const navigate = useNavigate();
  const [internalStep, setInternalStep] = useState(1);
  const currentStep = controlledStep != null ? controlledStep : internalStep;
  const setCurrentStep = (nextStep, nextDraftId) => {
    setInternalStep(nextStep);
    const resolvedDraftId = nextDraftId !== undefined ? nextDraftId : createdEvent?.eventId || '';
    onStepChange?.(nextStep, resolvedDraftId);
  };

  const [submitting, setSubmitting] = useState(false);
  const [abnormalWageState, setAbnormalWageState] = useState(null);
  const [subscriptionInfo, setSubscriptionInfo] = useState(null);
  const [loadingSubscription, setLoadingSubscription] = useState(false);
  const [restoringDraft, setRestoringDraft] = useState(false);
  const submitLockRef = useRef(false);
  const restoreAttemptedRef = useRef(false);
  const [createdEvent, setCreatedEvent] = useState(null);
  const [step1Errors, setStep1Errors] = useState({});
  const [shiftErrors, setShiftErrors] = useState({});
  const [uploadingEventImg, setUploadingEventImg] = useState(false);

  const [shiftsList, setShiftsList] = useState([]);
  const [isAddingShift, setIsAddingShift] = useState(true);
  const [editingShiftIndex, setEditingShiftIndex] = useState(null);
  const [wageMode, setWageMode] = useState('HOURLY');
  const [shiftPackageWage, setShiftPackageWage] = useState(200000);
  const [currentShiftBenchmark, setCurrentShiftBenchmark] = useState(null);
  const [apiResolvedRegion, setApiResolvedRegion] = useState(null);
  const [currentShift, setCurrentShift] = useState(() =>
    createDefaultWizardShift(newEvent.startTime || '', newEvent.endTime || '')
  );
  const originalShiftRef = useRef(currentShift);
  const [shiftNavigation, setShiftNavigation] = useState(null);
  const hasUnsavedShift = isAddingShift &&
    JSON.stringify(currentShift) !== JSON.stringify(originalShiftRef.current);

  const loadShiftForm = (shift) => {
    originalShiftRef.current = shift;
    setCurrentShift(shift);
  };

  const skillNameMap = useMemo(() => {
    const map = {};
    (Array.isArray(skillTaxonomy) ? skillTaxonomy : []).forEach((sk) => {
      if (sk?.skillId) map[sk.skillId] = sk.name;
    });
    return map;
  }, [skillTaxonomy]);

  const activeAddress = newEvent.venueAddress || createdEvent?.venueAddress || '';
  const activeLat = newEvent.venueLat ?? createdEvent?.venueLat ?? null;
  const activeLng = newEvent.venueLng ?? createdEvent?.venueLng ?? null;
  const hasLocation = Boolean(
    String(activeAddress || '').trim() || newEvent.locationPicked || createdEvent?.eventId
  );

  useEffect(() => {
    if (!isOpen) return undefined;
    let cancelled = false;
    setLoadingSubscription(true);
    eoService
      .getCurrentSubscription()
      .then((sub) => {
        if (!cancelled) setSubscriptionInfo(sub || null);
      })
      .catch(() => {
        if (!cancelled) setSubscriptionInfo(null);
      })
      .finally(() => {
        if (!cancelled) setLoadingSubscription(false);
      });
    return () => {
      cancelled = true;
    };
  }, [isOpen]);

  useEffect(() => {
    setApiResolvedRegion(null);
    if (!isOpen || !hasLocation) return undefined;
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const res = await eoService.resolveWageRegion({
          address: activeAddress,
          lat: activeLat,
          lng: activeLng,
        });
        if (!cancelled && res) setApiResolvedRegion(res);
      } catch {
        // Fallback client-side
      }
    }, 280);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [isOpen, hasLocation, activeAddress, activeLat, activeLng]);

  useEffect(() => {
    if (!isOpen || currentStep < 2 || createdEvent?.eventId || restoringDraft) {
      return undefined;
    }
    const candidateDraftId = draftEventId || getStoredDraftId();
    if (!candidateDraftId) {
      setCurrentStep(1, '');
      showToast('Vui lòng hoàn thành thông tin sự kiện ở Bước 1 trước khi thiết lập ca làm việc.', 'info');
      return undefined;
    }
    if (restoreAttemptedRef.current === candidateDraftId) {
      return undefined;
    }
    restoreAttemptedRef.current = candidateDraftId;
    let cancelled = false;
    setRestoringDraft(true);

    eoService
      .getEventDetail(candidateDraftId)
      .then((evt) => {
        if (cancelled) return;
        if (!evt?.eventId || (evt.status && evt.status !== 'DRAFT')) {
          setStoredDraftId('');
          setCurrentStep(1, '');
          showToast('Bản nháp sự kiện không còn khả dụng. Vui lòng tạo lại từ Bước 1.', 'info');
          return;
        }
        setCreatedEvent(evt);
        setStoredDraftId(evt.eventId);
        const evtStartStr = toDateTimeInputVal(evt.startTime);
        const evtEndStr = toDateTimeInputVal(evt.endTime);
        setNewEvent((prev) => ({
          ...prev,
          name: evt.name || '',
          description: evt.description || '',
          venueAddress: evt.venueAddress || '',
          venueLat: evt.venueLat ?? prev.venueLat,
          venueLng: evt.venueLng ?? prev.venueLng,
          locationPicked: Boolean(evt.venueLat && evt.venueLng),
          venueCoordinatesConfirmed: Boolean(evt.venueLat && evt.venueLng),
          startTime: evtStartStr || prev.startTime,
          endTime: evtEndStr || prev.endTime,
          eventDate: evtStartStr ? evtStartStr.slice(0, 10) : prev.eventDate,
          imageUrl: evt.imageUrl || '',
          mode: evt.mode || prev.mode || 'INVITE',
        }));

        const activeShifts = (Array.isArray(evt.shifts) ? evt.shifts : [])
          .filter((s) => s && s.status !== 'CANCELLED')
          .map((s) => ({
            ...s,
            checklistItems: normalizeChecklistItems(s.checklistItems || s.checklist),
          }));
        setShiftsList(activeShifts);
        setIsAddingShift(activeShifts.length === 0);
        if (activeShifts.length === 0 && evtStartStr && evtEndStr) {
          const eStartMs = new Date(evt.startTime).getTime();
          const eEndMs = new Date(evt.endTime).getTime();
          const defaultEnd = toDateTimeInputVal(new Date(Math.min(eStartMs + 4 * 3600 * 1000, eEndMs))) || evtEndStr;
          loadShiftForm(createDefaultWizardShift(evtStartStr, defaultEnd));
        }
      })
      .catch(() => {
        if (cancelled) return;
        setStoredDraftId('');
        setCurrentStep(1, '');
        showToast('Không thể khôi phục bản nháp trước đó. Vui lòng nhập lại ở Bước 1.', 'warning');
      })
      .finally(() => {
        if (!cancelled) setRestoringDraft(false);
      });

    return () => {
      cancelled = true;
    };
  }, [isOpen, currentStep, createdEvent?.eventId, draftEventId]); // eslint-disable-line react-hooks/exhaustive-deps

  const regionInfo = resolveWageRegionInfo(
    activeAddress,
    activeLat,
    activeLng,
    Boolean(newEvent.locationPicked || createdEvent?.eventId),
    apiResolvedRegion
  );

  const floorInfo = regionInfo.isResolved
    ? { wage: regionInfo.wage, regionLabel: regionInfo.regionLabel }
    : { wage: 25500, regionLabel: 'Chưa xác định khu vực' };

  const billableHours = getShiftBillableHours(currentShift.startTime, currentShift.endTime);
  const currentShiftTotal = computeShiftCost({
    ...currentShift,
    totalCost: null,
  });
  const riskAnalysis = calculateShiftRiskAnalysis(currentShift, activeAddress, activeLat, activeLng);
  const totalWorkers = shiftsList.reduce((sum, s) => sum + (Number(s.requiredWorkers) || 0), 0);
  const totalEstimatedCost = shiftsList.reduce((sum, s) => sum + computeShiftCost(s), 0);

  const handleEventImageUpload = async (file) => {
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      showToast('Vui lòng chọn định dạng file ảnh (JPG, PNG, WEBP, GIF)', 'error');
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      showToast('Dung lượng ảnh không được vượt quá 5MB', 'error');
      return;
    }
    setUploadingEventImg(true);
    try {
      const res = await eoService.uploadImage(file);
      const url = res.url || res;
      setNewEvent((prev) => ({ ...prev, imageUrl: url }));
      showToast('Tải ảnh poster sự kiện thành công!', 'success');
    } catch (err) {
      showToast('Lỗi khi tải ảnh: ' + (err.response?.data?.message || err.message), 'error');
    } finally {
      setUploadingEventImg(false);
    }
  };

  const handleStartEditShift = (shift, index) => {
    const sTime = toDateTimeInputVal(shift.startTime) || newEvent.startTime || '';
    const eTime = toDateTimeInputVal(shift.endTime) || newEvent.endTime || '';
    const dur = getShiftBillableHours(sTime, eTime);
    const hWage = Number(shift.hourlyWage || 50000);
    const parsedChecklist = normalizeChecklistItems(shift.checklistItems || shift.checklist);
    const customArrival =
      shift.arrivalTime &&
      shift.startTime &&
      new Date(shift.arrivalTime).getTime() !== new Date(shift.startTime).getTime()
        ? toDateTimeInputVal(shift.arrivalTime)
        : '';

    setEditingShiftIndex(index);
    setShiftErrors({});
    setWageMode('HOURLY');
    setShiftPackageWage(Math.round(hWage * dur));
    loadShiftForm({
      jobType: shift.jobType || '',
      description: shift.description || '',
      startTime: sTime,
      endTime: eTime,
      arrivalTime: customArrival,
      requiredWorkers: Number(shift.requiredWorkers || 2),
      hourlyWage: hWage,
      allowance: Number(shift.allowance || 0),
      maxDistanceKm: resolveShiftRecruitmentRadius(shift.maxDistanceKm),
      dressCode: shift.dressCode || '',
      imageUrl: shift.imageUrl || '',
      performedSkillId: shift.performedSkillId || null,
      disableAutoPerformedSkill: !shift.performedSkillId,
      requiredSkills: Array.isArray(shift.requiredSkills) ? shift.requiredSkills : [],
      skillRequirements: Array.isArray(shift.skillRequirements) ? shift.skillRequirements : [],
      customSkillNotes: shift.customSkillNotes || '',
      checklistItems: parsedChecklist,
    });
    setIsAddingShift(true);
  };

  const handleDuplicateShift = async (shift) => {
    if (submitting || submitLockRef.current || !createdEvent?.eventId) return;
    const baseRole = String(shift.jobType || 'Nhân sự').trim();
    const copyName = `${baseRole} (Bản sao)`.slice(0, 60);
    const sTime = toDateTimeInputVal(shift.startTime) || newEvent.startTime || '';
    const eTime = toDateTimeInputVal(shift.endTime) || newEvent.endTime || '';
    const hWage = Number(shift.hourlyWage || 50000);
    const dur = getShiftBillableHours(sTime, eTime);

    setEditingShiftIndex(null);
    setShiftErrors({});
    setWageMode('HOURLY');
    setShiftPackageWage(Math.round(hWage * dur));
    loadShiftForm({
      ...createDefaultWizardShift(sTime, eTime, copyName, hWage),
      description: shift.description || '',
      arrivalTime: '',
      requiredWorkers: Number(shift.requiredWorkers || 1),
      allowance: Number(shift.allowance || 0),
      maxDistanceKm: resolveShiftRecruitmentRadius(shift.maxDistanceKm),
      dressCode: shift.dressCode || '',
      imageUrl: shift.imageUrl || '',
      performedSkillId: shift.performedSkillId || null,
      disableAutoPerformedSkill: !shift.performedSkillId,
      requiredSkills: Array.isArray(shift.requiredSkills) ? [...shift.requiredSkills] : [],
      skillRequirements: Array.isArray(shift.skillRequirements) ? [...shift.skillRequirements] : [],
      customSkillNotes: shift.customSkillNotes || '',
      checklistItems: normalizeChecklistItems(shift.checklistItems || shift.checklist),
    });
    originalShiftRef.current = null;
    setIsAddingShift(true);
    showToast('Đã nạp thông tin ca mẫu vào biểu mẫu — hãy điều chỉnh vị trí/giờ và bấm Lưu.', 'info');
  };

  const persistStep1Draft = async () => {
    const errs = validateStep1(newEvent);
    if (Object.keys(errs).length > 0) {
      setStep1Errors(errs);
      showToast(Object.values(errs)[0], 'error');
      return null;
    }
    setStep1Errors({});
    const evtStart = new Date(newEvent.startTime);
    const evtEnd = new Date(newEvent.endTime);

    const { venueCoordinatesConfirmed, ...eventDetails } = newEvent;
    const eventPayload = {
      ...eventDetails,
      startTime: evtStart.toISOString(),
      endTime: evtEnd.toISOString(),
      eventDate: evtStart.toISOString().substring(0, 10),
    };
    if (!venueCoordinatesConfirmed && eventPayload.venueAddress?.trim()) {
      try {
        const coords = await getCoordinatesFromAddress(eventPayload.venueAddress);
        if (coords?.lat && coords?.lng) {
          eventPayload.venueLat = coords.lat;
          eventPayload.venueLng = coords.lng;
          setNewEvent((prev) => ({ ...prev, venueLat: coords.lat, venueLng: coords.lng }));
        }
      } catch {
        // Fallback geocoding
      }
    }
    eventPayload.venueLat ??= 10.7328;
    eventPayload.venueLng ??= 106.7214;

    const evt = createdEvent
      ? await eoService.updateEvent(createdEvent.eventId, eventPayload)
      : await eoService.createEvent(eventPayload);
    setCreatedEvent(evt);
    setStoredDraftId(evt.eventId);
    return evt;
  };

  const handleQuickSplit = async (splitCount) => {
    if (submitting || submitLockRef.current) return;
    const evtStart = new Date(createdEvent?.startTime || newEvent.startTime);
    const evtEnd = new Date(createdEvent?.endTime || newEvent.endTime);
    if (isNaN(evtStart.getTime()) || isNaN(evtEnd.getTime()) || evtStart >= evtEnd) {
      showToast('Thời gian sự kiện chưa hợp lệ để thực hiện chia ca nhanh', 'error');
      return;
    }

    const rawWage = Number(currentShift.hourlyWage || 0);
    const safeWage = rawWage > 0 ? rawWage : 50000;
    const quickWageCheck = validateShiftWageAgainstFloor({
      hourlyWage: safeWage,
      benchmark: currentShiftBenchmark,
      resolvedRegion: apiResolvedRegion,
      venueAddress: activeAddress,
      venueLat: activeLat,
      venueLng: activeLng,
    });
    if (!quickWageCheck.isValid) {
      setShiftErrors((prev) => ({ ...prev, hourlyWage: quickWageCheck.error }));
      showToast(quickWageCheck.error, 'error');
      return;
    }

    const slotMs = (evtEnd.getTime() - evtStart.getTime()) / splitCount;
    submitLockRef.current = true;
    setSubmitting(true);
    try {
      let targetEventId = createdEvent?.eventId;
      if (!targetEventId) {
        const savedDraft = await persistStep1Draft();
        if (!savedDraft?.eventId) {
          setCurrentStep(1, '');
          return;
        }
        targetEventId = savedDraft.eventId;
      }

      const safeAllowance = Math.max(0, Number(currentShift.allowance || 0));
      const safeWorkers = Math.max(1, Number(currentShift.requiredWorkers || 2));
      const createdSlots = [];

      for (let i = 0; i < splitCount; i++) {
        const slotStart = new Date(evtStart.getTime() + i * slotMs);
        const slotEnd = new Date(evtStart.getTime() + (i + 1) * slotMs);
        const defaultRole = ROLES[i % ROLES.length] || ROLES[0];
        const payload = {
          jobType: defaultRole,
          description: `Ca ${i + 1}/${splitCount} - Vui lòng cập nhật nhiệm vụ và đầu việc cho ca này.`,
          requiredWorkers: safeWorkers,
          hourlyWage: safeWage,
          allowance: safeAllowance,
          maxDistanceKm: resolveShiftRecruitmentRadius(currentShift.maxDistanceKm),
          imageUrl: null,
          performedSkillId: null,
          requiredSkills: [],
          skillRequirements: [],
          customSkillNotes: '',
          checklist: '[]',
          startTime: slotStart.toISOString(),
          endTime: slotEnd.toISOString(),
        };
        const slotCost = computeShiftCost(payload);
        const addedShift = await eoService.addShiftToEvent(targetEventId, payload);
        createdSlots.push({
          ...addedShift,
          totalCost: Number(addedShift?.totalCost) || slotCost,
          checklist: '[]',
          checklistItems: [],
          isQuickSplitDraft: true,
        });
      }

      const firstNewIndex = shiftsList.length;
      setShiftsList((prev) => [...prev, ...createdSlots]);
      if (createdSlots.length > 0) {
        handleStartEditShift(createdSlots[0], firstNewIndex);
      }
      showToast(
        `Đã chia khung giờ thành ${splitCount} ca! Hãy nhập tên vị trí và các đầu việc cho từng ca bên dưới.`,
        'success'
      );
    } catch (err) {
      showToast('Lỗi khi chia ca nhanh: ' + (err.response?.data?.message || err.message), 'error');
    } finally {
      submitLockRef.current = false;
      setSubmitting(false);
    }
  };

  const handleRoleChange = (role) => {
    const rec = WAGE_RECOMMENDATIONS_MAP[role];
    const nextHourly = rec ? rec.defaultWage : currentShift.hourlyWage;
    setCurrentShift((prev) => ({ ...prev, jobType: role, hourlyWage: nextHourly }));
    if (shiftErrors.jobType) setShiftErrors((prev) => ({ ...prev, jobType: null }));
    if (wageMode === 'PER_SHIFT') {
      setShiftPackageWage(Math.round(Number(nextHourly || 50000) * billableHours));
    }
  };

  const handleSwitchWageMode = (mode) => {
    setWageMode(mode);
    if (mode === 'PER_SHIFT') {
      setShiftPackageWage(Math.round(Number(currentShift.hourlyWage || 50000) * billableHours));
    }
  };

  const handlePackageWageChange = (val) => {
    const raw = typeof val === 'string' ? val.replace(/^0+(?=\d)/, '') : String(val ?? '');
    const pkg = raw === '' ? '' : Math.max(0, parseFloat(raw) || 0);
    setShiftPackageWage(pkg);
    const computedHourly = Math.max(0, Math.round((Number(pkg) || 0) / billableHours));
    setCurrentShift((prev) => ({ ...prev, hourlyWage: computedHourly }));
  };

  const handleShiftTimeChange = (field, value) => {
    const nextStart = field === 'startTime' ? value : currentShift.startTime;
    const nextEnd = field === 'endTime' ? value : currentShift.endTime;
    const nextDur = getShiftBillableHours(nextStart, nextEnd);
    const nextArrival =
      field === 'startTime'
        ? computeShiftedArrivalTime(currentShift.startTime, value, currentShift.arrivalTime)
        : currentShift.arrivalTime;

    if (wageMode === 'PER_SHIFT') {
      const computedHourly = Math.max(1, Math.round(Number(shiftPackageWage || 0) / nextDur));
      setCurrentShift((prev) => ({
        ...prev,
        [field]: value,
        arrivalTime: nextArrival,
        hourlyWage: computedHourly,
      }));
    } else {
      setCurrentShift((prev) => ({ ...prev, [field]: value, arrivalTime: nextArrival }));
      setShiftPackageWage(Math.round(Number(currentShift.hourlyWage || 0) * nextDur));
    }
  };

  const validateStep1 = (data) => {
    const errs = {};
    const name = data.name?.trim() || '';
    if (!name) errs.name = 'Vui lòng nhập tên sự kiện.';
    else if (name.length < 6) errs.name = 'Tên sự kiện quá ngắn (tối thiểu 6 ký tự).';
    else if (name.length > 200) errs.name = 'Tên sự kiện không được vượt quá 200 ký tự.';
    else if (isGibberishOrSpam(name)) {
      errs.name = 'Tên sự kiện không hợp lệ hoặc chứa chuỗi ký tự vô nghĩa (vui lòng nhập tên có nghĩa).';
    }

    const description = data.description || '';
    const desc = description.trim();
    if (description.length > EVENT_DESCRIPTION_MAX_LENGTH) {
      errs.description = `Mô tả sự kiện không được vượt quá ${EVENT_DESCRIPTION_MAX_LENGTH} ký tự.`;
    } else if (desc) {
      if (desc.length < 3) errs.description = 'Mô tả sự kiện quá ngắn (tối thiểu 3 ký tự nếu nhập).';
      else if (isGibberishOrSpam(desc)) {
        errs.description = 'Mô tả sự kiện không hợp lệ hoặc chứa chuỗi ký tự vô nghĩa.';
      }
    }

    Object.assign(errs, validateEventTimeRange(data.startTime, data.endTime, { allowPastStart: false }));
    if (!data.venueAddress?.trim()) {
      errs.venueAddress = 'Vui lòng chọn hoặc nhập địa chỉ tổ chức cụ thể.';
    }
    return errs;
  };

  const handleStep1Submit = async (e) => {
    e.preventDefault();
    const hadEvent = Boolean(createdEvent);
    const evtStart = new Date(newEvent.startTime);
    const evtEnd = new Date(newEvent.endTime);

    submitLockRef.current = true;
    setSubmitting(true);
    try {
      const evt = await persistStep1Draft();
      if (!evt) return;

      showToast(
        hadEvent
          ? 'Đã cập nhật thông tin sự kiện.'
          : 'Đã lưu thông tin sự kiện! Tiếp tục thiết lập các ca làm việc.',
        'success'
      );

      if (shiftsList.length === 0) {
        const defaultStart = toDateTimeInputVal(evtStart);
        const defaultEnd = toDateTimeInputVal(
          new Date(Math.min(evtStart.getTime() + 4 * 3600 * 1000, evtEnd.getTime()))
        );
        loadShiftForm(createDefaultWizardShift(defaultStart, defaultEnd));
      }
      setCurrentStep(2, evt.eventId);
      setIsAddingShift(shiftsList.length === 0);
      window.scrollTo({ top: 0, behavior: 'smooth' });
    } catch (err) {
      showToast(err.response?.data?.message || err.message || 'Lỗi khi lưu sự kiện', 'error');
    } finally {
      submitLockRef.current = false;
      setSubmitting(false);
    }
  };

  const handleSaveShift = async (e, leavingForm = false, { confirmAbnormalWage = false, wageExplanation = '' } = {}) => {
    e?.preventDefault();
    if (submitting || submitLockRef.current) return;

    const nextShiftErrs = {};
    const jobTypeErr = validateJobType(currentShift.jobType);
    if (jobTypeErr) {
      nextShiftErrs.jobType = jobTypeErr;
    } else {
      const dupErr = validateDuplicateShift(currentShift, shiftsList, { excludeIndex: editingShiftIndex });
      if (dupErr) nextShiftErrs.jobType = dupErr;
    }

    const descTrimmed = currentShift.description?.trim() || '';
    if (!descTrimmed) nextShiftErrs.description = 'Vui lòng nhập mô tả nhiệm vụ công việc cho ca làm.';
    else if (descTrimmed.length < 6) nextShiftErrs.description = 'Mô tả công việc quá ngắn (tối thiểu 6 ký tự).';
    else if (isGibberishOrSpam(descTrimmed)) {
      nextShiftErrs.description = 'Mô tả công việc không hợp lệ hoặc chứa chuỗi ký tự vô nghĩa.';
    }

    if (Object.keys(nextShiftErrs).length > 0) {
      setShiftErrors(nextShiftErrs);
      showToast(Object.values(nextShiftErrs)[0], 'error');
      return;
    }
    setShiftErrors({});

    const allowanceErr = validateAllowance(currentShift.allowance);
    if (allowanceErr) {
      setShiftErrors((prev) => ({ ...prev, allowance: allowanceErr }));
      showToast(allowanceErr, 'error');
      return;
    }

    const wageCheck = validateShiftWageAgainstFloor({
      hourlyWage: currentShift.hourlyWage,
      benchmark: currentShiftBenchmark,
      resolvedRegion: apiResolvedRegion,
      venueAddress: activeAddress,
      venueLat: activeLat,
      venueLng: activeLng,
    });
    if (!wageCheck.isValid) {
      setShiftErrors((prev) => ({ ...prev, hourlyWage: wageCheck.error }));
      showToast(wageCheck.error, 'error');
      return;
    }

    if (Number(currentShift.requiredWorkers || 0) < 1) {
      showToast('Số lượng nhân sự cần tuyển tối thiểu là 1 người!', 'error');
      return;
    }

    const shiftTimeErr = validateShiftTimeRange(
      currentShift.startTime,
      currentShift.endTime,
      createdEvent?.startTime || newEvent.startTime,
      createdEvent?.endTime || newEvent.endTime,
      { allowPastStart: false }
    );
    if (shiftTimeErr) {
      showToast(shiftTimeErr, 'error');
      return;
    }
    const arrivalErr = validateShiftArrivalTime(currentShift.arrivalTime, currentShift.startTime);
    if (arrivalErr) {
      showToast(arrivalErr, 'error');
      return;
    }

    submitLockRef.current = true;
    setSubmitting(true);
    try {
      let targetEventId = createdEvent?.eventId;
      if (!targetEventId) {
        const savedDraft = await persistStep1Draft();
        if (!savedDraft?.eventId) {
          setCurrentStep(1, '');
          return;
        }
        targetEventId = savedDraft.eventId;
      }

      const { normalizedChecklist, checklistJson, payload: basePayload } = buildShiftPayload(currentShift);
      const payload = confirmAbnormalWage
        ? {
            ...basePayload,
            confirmAbnormalWage: true,
            wageExplanation: wageExplanation || undefined,
          }
        : basePayload;
      const sEnd = new Date(currentShift.endTime);
      const eStart = new Date(createdEvent?.startTime || newEvent.startTime);
      const eEnd = new Date(createdEvent?.endTime || newEvent.endTime);

      if (editingShiftIndex !== null && shiftsList[editingShiftIndex]) {
        const targetShift = shiftsList[editingShiftIndex];
        let updatedShift = {
          ...targetShift,
          ...payload,
          checklistItems: normalizedChecklist,
          totalCost: currentShiftTotal,
          isQuickSplitDraft: false,
        };
        if (targetShift.shiftId) {
          const apiRes = await eoService.updateShift(targetShift.shiftId, payload);
          updatedShift = {
            ...updatedShift,
            ...(apiRes || {}),
            checklist: checklistJson,
            checklistItems: normalizedChecklist,
            isQuickSplitDraft: false,
          };
        }

        const nextShiftsList = shiftsList.map((item, idx) => (idx === editingShiftIndex ? updatedShift : item));
        setShiftsList(nextShiftsList);

        const nextIdx = editingShiftIndex + 1;
        if (!leavingForm && nextIdx < nextShiftsList.length && nextShiftsList[nextIdx].isQuickSplitDraft) {
          handleStartEditShift(nextShiftsList[nextIdx], nextIdx);
          showToast(
            `Đã cập nhật Ca #${editingShiftIndex + 1}! Mời bạn nhập tiếp thông tin cho Ca #${nextIdx + 1}.`,
            'success'
          );
        } else {
          closeShiftForm();
          showToast(`Đã cập nhật Ca #${editingShiftIndex + 1} (${updatedShift.jobType}) thành công!`, 'success');
        }
        return nextShiftsList;
      }

      const addedShift = await eoService.addShiftToEvent(targetEventId, payload);
      const nextShiftsList = [
        ...shiftsList,
        {
          ...addedShift,
          totalCost: Number(addedShift?.totalCost) || currentShiftTotal,
          checklist: checklistJson,
          checklistItems: normalizedChecklist,
        },
      ];
      setShiftsList(nextShiftsList);

      let nextStart = sEnd;
      let nextEnd = new Date(Math.min(nextStart.getTime() + 4 * 3600 * 1000, eEnd.getTime()));
      if (nextStart >= eEnd) {
        nextStart = eStart;
        nextEnd = new Date(Math.min(nextStart.getTime() + 4 * 3600 * 1000, eEnd.getTime()));
      }
      const nextWage = 50000;
      setWageMode('HOURLY');
      setShiftPackageWage(Math.round(nextWage * getShiftBillableHours(nextStart, nextEnd)));
      setEditingShiftIndex(null);
      setShiftErrors({});
      loadShiftForm(
        createDefaultWizardShift(toDateTimeInputVal(nextStart), toDateTimeInputVal(nextEnd), '', nextWage)
      );
      setIsAddingShift(false);
      setAbnormalWageState(null);
      showToast(
        addedShift?.wageReview?.status === 'PENDING'
          ? `Đã thêm ca "${addedShift.jobType}" và gửi Admin kiểm duyệt mức lương.`
          : `Đã thêm ca "${addedShift.jobType}" thành công!`,
        'success'
      );
      return nextShiftsList;
    } catch (err) {
      const warningPayload = err?.response?.data?.data;
      if (warningPayload?.code === 'ABNORMAL_WAGE_CONFIRMATION_REQUIRED') {
        setAbnormalWageState({
          warningData: warningPayload,
          leavingForm,
        });
        return;
      }
      showToast(err.response?.data?.message || err.message || 'Lỗi khi lưu ca làm', 'error');
    } finally {
      submitLockRef.current = false;
      setSubmitting(false);
    }
  };

  const handleCloseAbnormalWage = () => {
    if (!submitting) {
      setAbnormalWageState(null);
    }
  };

  const handleConfirmAbnormalWage = async (explanation) => {
    if (!abnormalWageState) return;
    const { leavingForm } = abnormalWageState;
    const res = await handleSaveShift(null, leavingForm, {
      confirmAbnormalWage: true,
      wageExplanation: explanation,
    });
    if (res) {
      setAbnormalWageState(null);
    }
  };

  const handleDeleteShift = async (shiftId, index) => {
    if (submitLockRef.current) return;
    submitLockRef.current = true;
    setSubmitting(true);
    try {
      const confirmed = await showConfirm({
        title: 'Xóa ca làm việc',
        description: 'Bạn có chắc chắn muốn xóa ca làm việc này khỏi sự kiện?',
        type: 'danger',
        confirmText: 'Xóa ca',
      });
      if (!confirmed) return;
      if (shiftId) {
        await eoService.cancelShift(shiftId, 'Ban tổ chức xóa ca');
      }
      setShiftsList((prev) => prev.filter((_, idx) => idx !== index));
      if (editingShiftIndex === index) closeShiftForm();
      else if (editingShiftIndex !== null && editingShiftIndex > index) {
        setEditingShiftIndex(editingShiftIndex - 1);
      }
      showToast('Đã xóa ca làm việc thành công!', 'info');
    } catch (err) {
      showToast('Lỗi khi xóa ca: ' + (err.response?.data?.message || err.message), 'error');
    } finally {
      submitLockRef.current = false;
      setSubmitting(false);
    }
  };

  const handleProceedToStep3 = (savedShifts = shiftsList) => {
    if (savedShifts.length === 0) {
      showToast('Vui lòng thêm ít nhất một ca làm việc trước khi tiếp tục!', 'warning');
      return;
    }
    const invalidShift = savedShifts.find(
      (s) =>
        !validateShiftWageAgainstFloor({
          hourlyWage: s.hourlyWage,
          resolvedRegion: apiResolvedRegion,
          venueAddress: activeAddress,
          venueLat: activeLat,
          venueLng: activeLng,
        }).isValid
    );
    if (invalidShift) {
      const check = validateShiftWageAgainstFloor({
        hourlyWage: invalidShift.hourlyWage,
        resolvedRegion: apiResolvedRegion,
        venueAddress: activeAddress,
        venueLat: activeLat,
        venueLng: activeLng,
      });
      showToast(`Ca "${invalidShift.jobType}": ${check.error} Vui lòng điều chỉnh trước khi tiếp tục.`, 'error');
      return;
    }
    setCurrentStep(3);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const closeShiftForm = () => {
    const start = toDateTimeInputVal(createdEvent?.startTime || newEvent.startTime);
    const end = toDateTimeInputVal(createdEvent?.endTime || newEvent.endTime);
    const defaultEnd = toDateTimeInputVal(
      new Date(Math.min(new Date(start).getTime() + 4 * 3600 * 1000, new Date(end).getTime()))
    );
    loadShiftForm(createDefaultWizardShift(start, defaultEnd || end));
    setEditingShiftIndex(null);
    setShiftErrors({});
    setWageMode('HOURLY');
    setIsAddingShift(false);
  };

  const requestShiftNavigation = (continueTo) => {
    if (submitLockRef.current) return;
    if (hasUnsavedShift) setShiftNavigation(() => continueTo);
    else continueTo();
  };

  const resolveShiftNavigation = async (save) => {
    if (submitLockRef.current || !shiftNavigation) return;
    const savedShifts = save ? await handleSaveShift(null, true) : shiftsList;
    if (!savedShifts) return;
    if (!save) closeShiftForm();
    setShiftNavigation(null);
    shiftNavigation(savedShifts);
  };

  const handleStepNavigation = (step) => {
    if (step === currentStep || submitLockRef.current) return;
    const next = step === 3 ? handleProceedToStep3 : () => setCurrentStep(step);
    if (currentStep === 2) {
      if (!hasUnsavedShift && editingShiftIndex !== null) closeShiftForm();
      requestShiftNavigation(next);
    }
    else next();
  };

  const buildFinalEventObject = (statusOverride) => ({
    ...newEvent,
    ...createdEvent,
    name: createdEvent?.name || newEvent.name,
    venueAddress: newEvent.venueAddress || createdEvent?.venueAddress,
    startTime: createdEvent?.startTime || newEvent.startTime,
    endTime: createdEvent?.endTime || newEvent.endTime,
    status: statusOverride || createdEvent?.status || 'DRAFT',
    shifts: shiftsList,
    totalShifts: shiftsList.length,
    totalRequiredWorkers: totalWorkers,
    totalConfirmedWorkers: 0,
    totalEstimatedCost,
  });

  const handleClose = () => {
    setStoredDraftId('');
    restoreAttemptedRef.current = false;
    setInternalStep(1);
    setCreatedEvent(null);
    setShiftsList([]);
    setIsAddingShift(true);
    setShiftNavigation(null);
    setEditingShiftIndex(null);
    setStep1Errors({});
    setShiftErrors({});
    onClose?.();
  };

  const hasMatchingQuota = useMemo(
    () => hasActiveMatchingQuota(subscriptionInfo),
    [subscriptionInfo]
  );

  const handleSelectEventMode = (nextMode) => {
    const normalized = String(nextMode || 'INVITE').toUpperCase();
    if (normalized === 'MATCHING' && !hasMatchingQuota) {
      showToast('Chức năng Ghép ca tự động cần gói dịch vụ còn lượt. Mặc định bạn có thể dùng Mời trực tiếp (Miễn phí).', 'info');
      return;
    }
    setNewEvent((prev) => ({ ...prev, mode: normalized }));
  };

  const handleGoToSubscription = () => {
    handleClose();
    navigate('/eo?tab=subscription');
  };

  const handleSwitchToInviteAndPublish = async () => {
    if (!createdEvent?.eventId) return;
    submitLockRef.current = true;
    setSubmitting(true);
    try {
      const evtStart = createdEvent.startTime || (newEvent.startTime ? new Date(newEvent.startTime).toISOString() : null);
      const evtEnd = createdEvent.endTime || (newEvent.endTime ? new Date(newEvent.endTime).toISOString() : null);
      const updated = await eoService.updateEvent(createdEvent.eventId, {
        name: createdEvent.name || newEvent.name,
        description: createdEvent.description ?? newEvent.description ?? '',
        venueAddress: createdEvent.venueAddress || newEvent.venueAddress,
        venueLat: createdEvent.venueLat ?? newEvent.venueLat,
        venueLng: createdEvent.venueLng ?? newEvent.venueLng,
        eventDate: createdEvent.eventDate || (evtStart ? evtStart.slice(0, 10) : null),
        startTime: evtStart,
        endTime: evtEnd,
        imageUrl: createdEvent.imageUrl ?? (newEvent.imageUrl || null),
        mode: 'INVITE',
      });
      setCreatedEvent(updated);
      setNewEvent((prev) => ({ ...prev, mode: 'INVITE' }));
      await eoService.publishEvent(createdEvent.eventId);
      const finalEvent = { ...buildFinalEventObject('ACTIVE'), mode: 'INVITE' };
      showToast('Đã chuyển sang Mời trực tiếp (Miễn phí) và đăng tuyển sự kiện thành công!', 'success');
      const refreshed = await onSuccess?.();
      handleClose();
      onEventCreated?.(finalEvent, refreshed);
    } catch (err) {
      showToast(err.response?.data?.message || err.message || 'Không thể chuyển sang chế độ Mời trực tiếp', 'error');
    } finally {
      submitLockRef.current = false;
      setSubmitting(false);
    }
  };

  const handleActivateMatching = async () => {
    if (!createdEvent?.eventId) return;
    const isInviteMode = String(createdEvent?.mode || newEvent?.mode || '').toUpperCase() === 'INVITE';
    submitLockRef.current = true;
    setSubmitting(true);
    try {
      await eoService.publishEvent(createdEvent.eventId);
      const finalEvent = buildFinalEventObject('ACTIVE');
      showToast(
        isInviteMode
          ? 'Đăng tuyển sự kiện thành công! Bạn có thể bắt đầu gửi mã mời trực tiếp cho nhân sự.'
          : 'Đăng tuyển sự kiện thành công! Hệ thống đang tự động tìm kiếm và đề xuất nhân sự phù hợp.',
        'success'
      );
      const refreshed = await onSuccess?.();
      handleClose();
      onEventCreated?.(finalEvent, refreshed);
    } catch (err) {
      showToast(err.response?.data?.message || err.message || 'Không thể mở đăng tuyển sự kiện', 'error');
    } finally {
      submitLockRef.current = false;
      setSubmitting(false);
    }
  };

  const handleSaveAsDraft = async () => {
    const finalEvent = buildFinalEventObject('DRAFT');
    showToast('Đã lưu bản nháp sự kiện thành công!', 'success');
    const refreshed = await onSuccess?.();
    handleClose();
    onEventCreated?.(finalEvent, refreshed);
  };

  const handleRequestCancelWizard = async (savedShifts = shiftsList) => {
    if (createdEvent?.eventId && savedShifts.length === 0) {
      const discardEmpty = await showConfirm({
        title: 'Sự kiện chưa có ca làm việc',
        description: `Sự kiện "${createdEvent.name}" vừa lưu nháp ở Bước 1 nhưng chưa có ca làm việc nào. Bạn muốn xóa bản nháp trống này hay giữ lại trong danh sách?`,
        type: 'warning',
        confirmText: 'Xóa bản nháp trống',
        cancelText: 'Giữ lại bản nháp',
      });
      if (discardEmpty) {
        try {
          await eoService.deleteEvent(createdEvent.eventId);
          await onSuccess?.();
          showToast('Đã xóa bản nháp sự kiện chưa có ca làm việc.', 'info');
        } catch {
          // ignore
        }
      } else {
        await onSuccess?.();
      }
    }
    handleClose();
  };

  const canJumpToStep = (targetStep) => {
    if (targetStep === 1) return true;
    if (targetStep === 2) return Boolean(createdEvent?.eventId);
    if (targetStep === 3) return Boolean(createdEvent?.eventId) &&
      (shiftsList.length > 0 || (currentStep === 2 && hasUnsavedShift));
    return false;
  };

  return {
    currentStep,
    setCurrentStep,
    submitting,
    restoringDraft,
    createdEvent,
    step1Errors,
    setStep1Errors,
    shiftErrors,
    setShiftErrors,
    uploadingEventImg,
    shiftsList,
    isAddingShift,
    openShiftForm: () => {
      if (submitLockRef.current) return;
      setEditingShiftIndex(null);
      setShiftErrors({});
      setIsAddingShift(true);
    },
    editingShiftIndex,
    hasUnsavedShift,
    shiftNavigationPending: Boolean(shiftNavigation),
    keepEditingShift: () => setShiftNavigation(null),
    resolveShiftNavigation,
    handleStepNavigation,
    requestShiftNavigation,
    closeShiftForm,
    wageMode,
    shiftPackageWage,
    setShiftPackageWage,
    currentShiftBenchmark,
    setCurrentShiftBenchmark,
    apiResolvedRegion,
    currentShift,
    setCurrentShift,
    skillNameMap,
    activeAddress,
    activeLat,
    activeLng,
    regionInfo,
    floorInfo,
    currentShiftTotal,
    riskAnalysis,
    totalWorkers,
    totalEstimatedCost,
    canJumpToStep,
    handleEventImageUpload,
    handleStartEditShift,
    handleDuplicateShift,
    handleQuickSplit,
    handleRoleChange,
    handleSwitchWageMode,
    handlePackageWageChange,
    handleShiftTimeChange,
    handleStep1Submit,
    handleSaveShift,
    abnormalWageWarning: abnormalWageState?.warningData || null,
    handleCloseAbnormalWage,
    handleConfirmAbnormalWage,
    handleDeleteShift,
    handleActivateMatching,
    handleSwitchToInviteAndPublish,
    handleGoToSubscription,
    handleSelectEventMode,
    subscriptionInfo,
    loadingSubscription,
    hasMatchingQuota,
    handleSaveAsDraft,
    handleRequestCancelWizard: () => requestShiftNavigation(handleRequestCancelWizard),
    handleClose: () => requestShiftNavigation(handleClose),
  };
}
