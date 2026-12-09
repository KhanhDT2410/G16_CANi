import { ROLES, normalizeChecklistItems, serializeChecklistItems } from '../../../pages/eo/hooks/useShifts';
import { toDateTimeLocalInput } from '../../../pages/eo/utils/eventHelpers';

/**
 * Chuyển đối tượng/chuỗi ngày giờ về định dạng input datetime-local (YYYY-MM-DDTHH:mm).
 */
export function toDateTimeInputVal(date) {
  if (!date) return '';
  const d = new Date(date);
  if (isNaN(d.getTime())) return '';
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  const hours = String(d.getHours()).padStart(2, '0');
  const minutes = String(d.getMinutes()).padStart(2, '0');
  return `${year}-${month}-${day}T${hours}:${minutes}`;
}

/**
 * Định dạng hiển thị ngày giờ tiếng Việt ngắn gọn.
 */
export function formatDateTimeDisplay(date) {
  if (!date) return 'Chưa xác định';
  const d = new Date(date);
  if (isNaN(d.getTime())) return 'Chưa xác định';
  return `${d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })} ngày ${d.toLocaleDateString('vi-VN')}`;
}

/**
 * Tính số giờ giữa hai mốc thời gian (làm tròn 1 chữ số thập phân).
 */
export function getDurationHours(start, end) {
  try {
    const s = new Date(start);
    const e = new Date(end);
    const diff = (e - s) / (1000 * 60 * 60);
    return diff > 0 ? parseFloat(diff.toFixed(1)) : 4;
  } catch {
    return 4;
  }
}

/**
 * Tính dự toán chi phí của một ca làm việc.
 */
export function computeShiftCost(shift) {
  if (Number(shift?.totalCost) > 0) return Number(shift.totalCost);
  const hrs = getDurationHours(shift?.startTime, shift?.endTime);
  return (
    hrs *
      Math.max(1, Number(shift?.requiredWorkers || 1)) *
      Math.max(0, Number(shift?.hourlyWage || 0)) +
    Math.max(0, Number(shift?.allowance || 0))
  );
}

/**
 * Khởi tạo dữ liệu ca mặc định cho Wizard.
 */
export function createDefaultWizardShift(startTime = '', endTime = '', role = ROLES[0], defaultWage = 50000) {
  return {
    jobType: role,
    description: 'Hỗ trợ công tác đón tiếp khách, hướng dẫn vị trí và điều phối sự kiện theo phân công.',
    startTime,
    endTime,
    arrivalTime: '',
    requiredWorkers: 1,
    hourlyWage: defaultWage,
    allowance: 0,
    maxDistanceKm: 15,
    dressCode: '',
    imageUrl: '',
    performedSkillId: null,
    requiredSkills: [],
    skillRequirements: [],
    customSkillNotes: '',
    checklistItems: [
      { id: 'chk_1', title: 'Có mặt trước 20 phút nhận thẻ và vị trí', isRequiredEvidence: false },
      { id: 'chk_2', title: 'Đồng phục chỉn chu theo quy định', isRequiredEvidence: true },
      { id: 'chk_3', title: 'Quét mã QR Vào ca đầu ca', isRequiredEvidence: false },
      { id: 'chk_4', title: 'Báo cáo quản lý trước khi kết thúc ca', isRequiredEvidence: false },
    ],
  };
}

/**
 * Giữ khoảng lệch giờ có mặt trước ca khi đổi giờ bắt đầu ca.
 */
export function computeShiftedArrivalTime(prevStart, nextStart, prevArrival) {
  if (!prevArrival || !prevStart || !nextStart) return prevArrival;
  const oldS = new Date(prevStart);
  const oldA = new Date(prevArrival);
  const newS = new Date(nextStart);
  if (isNaN(oldS.getTime()) || isNaN(oldA.getTime()) || isNaN(newS.getTime())) {
    return prevArrival;
  }
  const offsetMs = oldS.getTime() - oldA.getTime();
  if (offsetMs >= 0 && offsetMs <= 120 * 60 * 1000) {
    return toDateTimeLocalInput(new Date(newS.getTime() - offsetMs));
  }
  return prevArrival;
}

/**
 * Chuẩn hóa payload gửi API tạo/cập nhật ca làm việc.
 */
export function buildShiftPayload(shiftData) {
  const normalizedChecklist = normalizeChecklistItems(shiftData.checklistItems);
  const checklistJson = serializeChecklistItems(normalizedChecklist);
  const sStart = new Date(shiftData.startTime);
  const sEnd = new Date(shiftData.endTime);

  return {
    normalizedChecklist,
    checklistJson,
    payload: {
      ...shiftData,
      jobType: String(shiftData.jobType || '').trim(),
      description: String(shiftData.description || '').trim(),
      requiredWorkers: Math.max(1, Number(shiftData.requiredWorkers || 1)),
      hourlyWage: Number(shiftData.hourlyWage || 0),
      allowance: Math.max(0, Number(shiftData.allowance || 0)),
      dressCode: shiftData.dressCode?.trim() || '',
      imageUrl: shiftData.imageUrl?.trim() || null,
      performedSkillId: shiftData.performedSkillId || null,
      requiredSkills: Array.isArray(shiftData.requiredSkills) ? shiftData.requiredSkills : [],
      skillRequirements: Array.isArray(shiftData.skillRequirements) ? shiftData.skillRequirements : [],
      customSkillNotes: shiftData.customSkillNotes?.trim() || null,
      checklist: checklistJson,
      arrivalTime: shiftData.arrivalTime ? new Date(shiftData.arrivalTime).toISOString() : null,
      startTime: sStart.toISOString(),
      endTime: sEnd.toISOString(),
    },
  };
}
