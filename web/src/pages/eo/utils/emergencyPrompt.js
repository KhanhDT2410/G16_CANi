const DISMISSED_STORAGE_KEY_PREFIX = 'cani_eo_dismissed_emergency_';

/**
 * Mở popup xác nhận kích hoạt / quét lại điều phối khẩn cấp cho ca làm việc.
 */
export function openEmergencyPromptForShift(shiftId, eventId, mode = 'trigger') {
  if (!shiftId || typeof window === 'undefined') return;
  try {
    sessionStorage.removeItem(DISMISSED_STORAGE_KEY_PREFIX + shiftId);
  } catch {
    // ignore storage errors
  }
  window.dispatchEvent(
    new CustomEvent('cani_open_emergency_prompt', {
      detail: { shiftId, eventId: eventId || null, mode },
    })
  );
}
