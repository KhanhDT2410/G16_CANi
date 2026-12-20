import { useState, useEffect, useCallback, useRef } from 'react';
import { eoService } from '../../../services/eoService';
import { showToast } from '../../../components/common/Toast';
import { showConfirm } from '../../../components/common/PromptModal';
import { DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM, resolveShiftRecruitmentRadius } from '../../../utils/shiftRecruitmentRadius';
import {
  ROLES,
  WAGE_RECOMMENDATIONS_MAP,
  validateAllowance,
  validateJobType,
  validateShiftWageAgainstFloor,
  buildEvidenceWageBenchmark,
} from '../utils/shiftValidation';
import {
  toDateTimeLocalInput,
  validateShiftArrivalTime,
  validateShiftTimeRange,
} from '../utils/eventHelpers';

export { ROLES, WAGE_RECOMMENDATIONS_MAP };

/**
 * Chuẩn hóa danh sách checklist về dạng mảng object { id, title, isRequiredEvidence }
 */
export function normalizeChecklistItems(rawChecklist) {
  if (!rawChecklist) return [];
  let list = rawChecklist;
  if (typeof rawChecklist === 'string') {
    try {
      const parsed = JSON.parse(rawChecklist);
      list = Array.isArray(parsed) ? parsed : [];
    } catch {
      list = [];
    }
  }
  if (!Array.isArray(list)) return [];
  return list
    .map((item, idx) => {
      if (typeof item === 'object' && item !== null) {
        const title = String(item.title || item.name || item.text || '').trim();
        if (!title) return null;
        return {
          id: item.id || `chk_${idx + 1}`,
          title,
          isRequiredEvidence:
            item.isRequiredEvidence !== undefined
              ? Boolean(item.isRequiredEvidence)
              : item.requiresEvidence !== undefined
              ? Boolean(item.requiresEvidence)
              : false,
        };
      }
      const title = String(item).trim();
      if (!title) return null;
      return {
        id: `chk_${idx + 1}`,
        title,
        isRequiredEvidence: false,
      };
    })
    .filter(Boolean);
}

/**
 * Chuyển mảng checklist sang chuỗi JSON lưu xuống Backend
 */
export function serializeChecklistItems(items = []) {
  return JSON.stringify(
    normalizeChecklistItems(items).map((item, idx) => ({
      id: `chk_${idx + 1}`,
      title: item.title,
      isRequiredEvidence: Boolean(item.isRequiredEvidence),
    }))
  );
}

/**
 * Phân tích gợi ý mức lương & Đánh giá khả năng tìm nhân sự
 */
export function calculateShiftRiskAnalysis(shift = {}, venueAddress = '', venueLat = null, venueLng = null) {
  const role = String(shift.jobType || '').trim();
  const benchmark = buildEvidenceWageBenchmark({
    jobType: role,
    startTime: shift.startTime,
    venueAddress: venueAddress || shift.locationAddress || '',
    venueLat,
    venueLng,
  });
  const rec = {
    min: benchmark.minWage,
    max: benchmark.maxWage,
    defaultWage: benchmark.suggestedWage,
    recommended: benchmark.suggestedWage,
    legalFloorWage: benchmark.legalFloorWage,
    legalRegionLabel: benchmark.legalRegionLabel,
    catalogMatched: benchmark.catalogMatched,
  };

  const wage = Math.max(0, Number(shift.hourlyWage || 0));
  const allowance = Math.max(0, Number(shift.allowance || 0));
  const workers = Math.max(1, Number(shift.requiredWorkers || 1));
  const radius = resolveShiftRecruitmentRadius(shift.maxDistanceKm);
  const minScore = Number(shift.minReliabilityScore || 60);

  let riskScore = 20;
  const reasons = [];
  const roleLabel = benchmark.catalogMatched ? `vị trí "${role}"` : 'khung tham chiếu chung ngành sự kiện';

  if (wage < rec.legalFloorWage) {
    riskScore += 60;
    reasons.push(
      `Thù lao (${(wage || 0).toLocaleString()}đ/giờ) đang thấp hơn sàn lương tối thiểu giờ ${rec.legalRegionLabel} (${rec.legalFloorWage.toLocaleString()}đ/giờ theo Nghị định 293/2025/NĐ-CP).`
    );
  } else if (wage < rec.min * 0.85) {
    riskScore += 50;
    reasons.push(
      `Thù lao (${(wage || 0).toLocaleString()}đ/giờ) thấp hơn đáng kể so với mức sàn tham chiếu (${rec.min.toLocaleString()}đ/giờ) cho ${roleLabel}.`
    );
  } else if (wage < rec.min) {
    riskScore += 30;
    reasons.push(
      `Thù lao (${(wage || 0).toLocaleString()}đ/giờ) thấp hơn mức tối thiểu đề xuất (${rec.min.toLocaleString()}đ/giờ) của ${roleLabel}.`
    );
  } else if (wage >= rec.max) {
    riskScore -= 10;
  }

  if (radius < 5) {
    riskScore += 25;
    reasons.push(`Bán kính tìm kiếm quá hẹp (${radius}km < 5km) làm giảm mạnh số lượng ứng viên quanh khu vực.`);
  } else if (radius < 8) {
    riskScore += 10;
    reasons.push(`Bán kính tìm kiếm dưới 8km (${radius}km) có thể hạn chế ứng viên ở các quận lân cận.`);
  }

  if (workers >= 15) {
    riskScore += 20;
    reasons.push(`Cần tuyển số lượng lớn (${workers} nhân sự) trong cùng một ca làm việc.`);
  } else if (workers >= 8) {
    riskScore += 10;
  }

  if (minScore > 85) {
    riskScore += 20;
    reasons.push(`Yêu cầu điểm uy tín tối thiểu quá cao (${minScore}/100) lọc bỏ nhiều ứng viên tiềm năng.`);
  }

  if (allowance >= 30000) {
    riskScore -= 10;
  }

  const clampedScore = Math.max(5, Math.min(95, riskScore));
  const level = clampedScore >= 55 ? 'HIGH' : clampedScore >= 35 ? 'MEDIUM' : 'LOW';
  const label =
    level === 'HIGH'
      ? 'Khó tìm nhân sự'
      : level === 'MEDIUM'
      ? 'Khá khó tìm nhân sự'
      : 'Dễ tìm nhân sự';

  return {
    recommendation: rec,
    riskScore: clampedScore,
    level,
    label,
    reasons,
  };
}

let cachedSkillTaxonomy = null;
let skillTaxonomyPromise = null;

export function useShifts({ onReloadEvents }) {
  const [showShiftModal, setShowShiftModal] = useState(false);
  const [selectedEventId, setSelectedEventId] = useState(null);
  const [editingShift, setEditingShift] = useState(null);
  const [submittingAddShift, setSubmittingAddShift] = useState(false);
  const [submittingEditShift, setSubmittingEditShift] = useState(false);
  const [abnormalWageState, setAbnormalWageState] = useState(null);
  const addShiftLockRef = useRef(false);
  const editShiftLockRef = useRef(false);
  const [expandedEventId, setExpandedEventId] = useState(null);

  const [selectedShiftForQr, setSelectedShiftForQr] = useState(null);
  const [selectedShiftForAttendance, setSelectedShiftForAttendance] = useState(null);

  // Danh mục kỹ năng (taxonomy) — chỉ tải khi mở modal tạo/sửa ca hoặc chi tiết ca và cache lại
  const [skillTaxonomy, setSkillTaxonomy] = useState(() => cachedSkillTaxonomy || []);

  const ensureSkillTaxonomy = useCallback(() => {
    if (Array.isArray(cachedSkillTaxonomy) && cachedSkillTaxonomy.length > 0) {
      setSkillTaxonomy((prev) => (prev.length > 0 ? prev : cachedSkillTaxonomy));
      return Promise.resolve(cachedSkillTaxonomy);
    }
    if (!skillTaxonomyPromise) {
      skillTaxonomyPromise = eoService
        .getSkillTaxonomy()
        .then((list) => {
          if (Array.isArray(list) && list.length > 0) {
            cachedSkillTaxonomy = list;
            setSkillTaxonomy(list);
            return list;
          }
          return [];
        })
        .catch(() => [])
        .finally(() => {
          skillTaxonomyPromise = null;
        });
    }
    return skillTaxonomyPromise.then((list) => {
      if (Array.isArray(list) && list.length > 0) {
        setSkillTaxonomy(list);
      }
      return list;
    });
  }, []);

  const shouldLoadSkillTaxonomy = Boolean(
    showShiftModal || editingShift || selectedShiftForAttendance || expandedEventId
  );

  useEffect(() => {
    if (shouldLoadSkillTaxonomy) {
      ensureSkillTaxonomy();
    }
  }, [shouldLoadSkillTaxonomy, ensureSkillTaxonomy]);

  const [newShift, setNewShift] = useState(() => {
    const tStart = new Date();
    tStart.setDate(tStart.getDate() + 1);
    tStart.setHours(8, 0, 0, 0);
    const tEnd = new Date(tStart);
    tEnd.setHours(12, 0, 0, 0);
    return {
      jobType: '',
      description: 'Hỗ trợ công việc theo phân công của quản lý sự kiện, thái độ niềm nở, chủ động.',
      startTime: toDateTimeLocalInput(tStart),
      endTime: toDateTimeLocalInput(tEnd),
      arrivalTime: '',
      requiredWorkers: 1,
      hourlyWage: 50000,
      allowance: 0,
      minReliabilityScore: 60,
      maxDistanceKm: DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM,
      dressCode: '',
      requiredSkills: [],
      performedSkillId: null,
      skillRequirements: [],
      customSkillNotes: '',
      checklistItems: [
        { id: 'chk_1', title: 'Có mặt trước 15-30 phút nhận vị trí', isRequiredEvidence: false },
        { id: 'chk_2', title: 'Đồng phục chỉn chu theo hướng dẫn', isRequiredEvidence: true },
        { id: 'chk_3', title: 'Thực hiện điểm danh vào ca bằng mã QR', isRequiredEvidence: false },
      ],
    };
  });

  const handleRoleChange = (role) => {
    const rec = WAGE_RECOMMENDATIONS_MAP[role];
    setNewShift((prev) => ({
      ...prev,
      jobType: role,
      hourlyWage: rec ? rec.defaultWage : prev.hourlyWage,
    }));
  };

  const handleAddShift = async (e, { confirmAbnormalWage = false, wageExplanation = '' } = {}) => {
    e?.preventDefault?.();
    if (!selectedEventId || submittingAddShift || addShiftLockRef.current) return;
    const roleErr = validateJobType(newShift.jobType);
    if (roleErr) {
      showToast(roleErr, 'error');
      return;
    }
    const allowanceErr = validateAllowance(newShift.allowance);
    if (allowanceErr) {
      showToast(allowanceErr, 'error');
      return;
    }
    const wageCheck = validateShiftWageAgainstFloor({ hourlyWage: newShift.hourlyWage });
    if (!wageCheck.isValid) {
      showToast(wageCheck.error, 'error');
      return;
    }
    if (Number(newShift.requiredWorkers || 0) < 1) {
      showToast('Số lượng nhân sự cần tuyển tối thiểu là 1 người!', 'error');
      return;
    }
    const timeErr = validateShiftTimeRange(newShift.startTime, newShift.endTime, null, null, {
      allowPastStart: false,
    });
    if (timeErr) {
      showToast(timeErr, 'error');
      return;
    }
    const arrivalErr = validateShiftArrivalTime(newShift.arrivalTime, newShift.startTime);
    if (arrivalErr) {
      showToast(arrivalErr, 'error');
      return;
    }
    addShiftLockRef.current = true;
    setSubmittingAddShift(true);
    try {
      const checklistStr = Array.isArray(newShift.checklistItems)
        ? serializeChecklistItems(newShift.checklistItems)
        : (newShift.checklist || '[]');

      const added = await eoService.addShiftToEvent(selectedEventId, {
        ...newShift,
        maxDistanceKm: resolveShiftRecruitmentRadius(newShift.maxDistanceKm),
        requiredWorkers: Math.max(1, Number(newShift.requiredWorkers || 1)),
        hourlyWage: Number(newShift.hourlyWage || 0),
        allowance: Math.max(0, Number(newShift.allowance || 0)),
        checklist: checklistStr,
        arrivalTime: newShift.arrivalTime ? new Date(newShift.arrivalTime).toISOString() : null,
        requiredSkills: Array.isArray(newShift.requiredSkills) ? newShift.requiredSkills : [],
        performedSkillId: newShift.performedSkillId || null,
        skillRequirements: Array.isArray(newShift.skillRequirements) ? newShift.skillRequirements : [],
        customSkillNotes: newShift.customSkillNotes?.trim() || null,
        dressCode: newShift.dressCode || '',
        startTime: new Date(newShift.startTime).toISOString(),
        endTime: new Date(newShift.endTime).toISOString(),
        ...(confirmAbnormalWage
          ? { confirmAbnormalWage: true, wageExplanation: wageExplanation || undefined }
          : {}),
      });
      setAbnormalWageState(null);
      setShowShiftModal(false);
      setNewShift((prev) => ({ ...prev, jobType: '', maxDistanceKm: DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM }));
      await Promise.resolve(onReloadEvents?.({ silent: true }));
      showToast(
        added?.wageReview?.status === 'PENDING'
          ? 'Đã thêm ca làm việc và gửi Admin kiểm duyệt mức lương!'
          : 'Thêm ca làm việc thành công!',
        'success'
      );
      return true;
    } catch (err) {
      const warningPayload = err?.response?.data?.data;
      if (warningPayload?.code === 'ABNORMAL_WAGE_CONFIRMATION_REQUIRED') {
        setAbnormalWageState({
          mode: 'ADD',
          warningData: warningPayload,
        });
        return false;
      }
      showToast('Không thể thêm ca làm việc: ' + (err.response?.data?.message || err.message), 'error');
      return false;
    } finally {
      addShiftLockRef.current = false;
      setSubmittingAddShift(false);
    }
  };

  const handleUpdateShift = async (shiftId, shiftData, { confirmAbnormalWage = false, wageExplanation = '' } = {}) => {
    if (submittingEditShift || editShiftLockRef.current) return;
    const allowanceErr = validateAllowance(shiftData.allowance);
    if (allowanceErr) {
      showToast(allowanceErr, 'error');
      return;
    }
    const wageCheck = validateShiftWageAgainstFloor({ hourlyWage: shiftData.hourlyWage });
    if (!wageCheck.isValid) {
      showToast(wageCheck.error, 'error');
      return;
    }
    editShiftLockRef.current = true;
    setSubmittingEditShift(true);
    try {
      const checklistStr = Array.isArray(shiftData.checklistItems)
        ? serializeChecklistItems(shiftData.checklistItems)
        : shiftData.checklist;

      const updated = await eoService.updateShift(shiftId, {
        ...shiftData,
        ...(shiftData.maxDistanceKm != null
          ? { maxDistanceKm: resolveShiftRecruitmentRadius(shiftData.maxDistanceKm) }
          : {}),
        requiredWorkers: Math.max(1, Number(shiftData.requiredWorkers || 1)),
        hourlyWage: Number(shiftData.hourlyWage || 0),
        allowance: Math.max(0, Number(shiftData.allowance || 0)),
        ...(checklistStr !== undefined ? { checklist: checklistStr } : {}),
        ...(confirmAbnormalWage
          ? { confirmAbnormalWage: true, wageExplanation: wageExplanation || undefined }
          : {}),
      });
      setAbnormalWageState(null);
      showToast(
        updated?.wageReview?.status === 'PENDING'
          ? 'Đã gửi yêu cầu kiểm duyệt mức lương mới cho Admin!'
          : 'Cập nhật ca làm việc thành công!',
        'success'
      );
      setEditingShift(null);
      await Promise.resolve(onReloadEvents?.({ silent: true }));
      return true;
    } catch (err) {
      const warningPayload = err?.response?.data?.data;
      if (warningPayload?.code === 'ABNORMAL_WAGE_CONFIRMATION_REQUIRED') {
        setAbnormalWageState({
          mode: 'UPDATE',
          shiftId,
          shiftData,
          warningData: warningPayload,
        });
        return false;
      }
      showToast('Lỗi cập nhật ca: ' + (err.response?.data?.message || err.message), 'error');
      return false;
    } finally {
      editShiftLockRef.current = false;
      setSubmittingEditShift(false);
    }
  };

  const handleCloseAbnormalWage = () => {
    if (!submittingAddShift && !submittingEditShift) {
      setAbnormalWageState(null);
    }
  };

  const handleConfirmAbnormalWage = async (explanation) => {
    if (!abnormalWageState) return;
    if (abnormalWageState.mode === 'ADD') {
      await handleAddShift(null, { confirmAbnormalWage: true, wageExplanation: explanation });
    } else if (abnormalWageState.mode === 'UPDATE') {
      await handleUpdateShift(abnormalWageState.shiftId, abnormalWageState.shiftData, {
        confirmAbnormalWage: true,
        wageExplanation: explanation,
      });
    }
  };

  const handleCancelShift = async (shift) => {
    const confirmed = await showConfirm({
      title: 'Hủy ca làm việc',
      description: `Bạn có chắc chắn muốn HỦY ca "${shift.jobType}"?`,
      type: 'danger',
      confirmText: 'Hủy ca',
    });
    if (!confirmed) {
      return;
    }
    try {
      await eoService.cancelShift(shift.shiftId, 'Ban tổ chức hủy ca');
      showToast('Đã hủy ca làm việc thành công!', 'success');
      await Promise.resolve(onReloadEvents?.({ silent: true }));
    } catch (err) {
      showToast('Lỗi hủy ca: ' + (err.response?.data?.message || err.message), 'error');
    }
  };

  const handleOpenShiftQr = (shift, event) => {
    setSelectedShiftForQr({ ...shift, eventName: event?.name || shift.eventName });
  };

  const handleOpenAttendance = (shift, event) => {
    setSelectedShiftForAttendance({
      ...shift,
      eventName: event?.name || shift.eventName,
    });
  };

  return {
    showShiftModal,
    setShowShiftModal,
    selectedEventId,
    setSelectedEventId,
    newShift,
    setNewShift,
    editingShift,
    setEditingShift,
    submittingAddShift,
    submittingEditShift,
    expandedEventId,
    setExpandedEventId,
    selectedShiftForQr,
    setSelectedShiftForQr,
    selectedShiftForAttendance,
    setSelectedShiftForAttendance,
    skillTaxonomy,
    ensureSkillTaxonomy,
    handleRoleChange,
    handleAddShift,
    handleUpdateShift,
    abnormalWageWarning: abnormalWageState?.warningData || null,
    handleCloseAbnormalWage,
    handleConfirmAbnormalWage,
    handleCancelShift,
    handleOpenShiftQr,
    handleOpenAttendance,
  };
}

export default useShifts;

