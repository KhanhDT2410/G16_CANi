const DISMISSED_STORAGE_KEY_PREFIX = 'cani_eo_dismissed_emergency_';
const DISMISSED_TTL_MS = 30 * 60 * 1000;

export function markEmergencyPromptDismissed(shiftId) {
  if (!shiftId || typeof window === 'undefined') return;
  const key = DISMISSED_STORAGE_KEY_PREFIX + shiftId;
  const ts = Date.now().toString();
  try {
    window.localStorage.setItem(key, ts);
  } catch {
    // ignore storage errors
  }
  try {
    window.sessionStorage.setItem(key, ts);
  } catch {
    // ignore storage errors
  }
}

export function clearEmergencyPromptDismissed(shiftId) {
  if (!shiftId || typeof window === 'undefined') return;
  const key = DISMISSED_STORAGE_KEY_PREFIX + shiftId;
  try {
    window.localStorage.removeItem(key);
  } catch {
    // ignore storage errors
  }
  try {
    window.sessionStorage.removeItem(key);
  } catch {
    // ignore storage errors
  }
}

export function isEmergencyPromptDismissed(shiftId) {
  if (!shiftId || typeof window === 'undefined') return false;
  const key = DISMISSED_STORAGE_KEY_PREFIX + shiftId;
  try {
    const raw = window.localStorage.getItem(key) || window.sessionStorage.getItem(key);
    if (!raw) return false;
    const ts = Number(raw);
    if (!Number.isFinite(ts) || Date.now() - ts > DISMISSED_TTL_MS) {
      clearEmergencyPromptDismissed(shiftId);
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

/**
 * Mở popup xác nhận kích hoạt / quét lại điều phối khẩn cấp cho ca làm việc.
 */
export function openEmergencyPromptForShift(shiftId, eventId, mode = 'trigger') {
  if (!shiftId || typeof window === 'undefined') return;
  clearEmergencyPromptDismissed(shiftId);
  window.dispatchEvent(
    new CustomEvent('cani_open_emergency_prompt', {
      detail: { shiftId, eventId: eventId || null, mode },
    })
  );
}
