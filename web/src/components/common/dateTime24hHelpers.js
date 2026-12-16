const LOCAL_DT_REGEX = /^(\d{4}-\d{2}-\d{2})T(\d{2}):(\d{2})/;

export const HOURS_24 = Array.from({ length: 24 }, (_, i) => String(i).padStart(2, '0'));
export const MINUTES_60 = Array.from({ length: 60 }, (_, i) => String(i).padStart(2, '0'));
export const MINUTES_5_STEP = Array.from({ length: 12 }, (_, i) => String(i * 5).padStart(2, '0'));

/**
 * Tách chuỗi ngày giờ (YYYY-MM-DDTHH:mm hoặc ISO string) thành { datePart, hour, minute } theo giờ local 24h.
 */
export function parseDateTime24hParts(value) {
  if (!value || typeof value !== 'string') {
    return { datePart: '', hour: '08', minute: '00' };
  }

  const trimmed = value.trim();
  const match = LOCAL_DT_REGEX.exec(trimmed);
  if (match) {
    const hourNum = Math.min(23, Math.max(0, Number(match[2])));
    const minNum = Math.min(59, Math.max(0, Number(match[3])));
    return {
      datePart: match[1],
      hour: String(hourNum).padStart(2, '0'),
      minute: String(minNum).padStart(2, '0'),
    };
  }

  const parsed = new Date(trimmed);
  if (isNaN(parsed.getTime())) {
    return { datePart: '', hour: '08', minute: '00' };
  }

  const year = parsed.getFullYear();
  const month = String(parsed.getMonth() + 1).padStart(2, '0');
  const day = String(parsed.getDate()).padStart(2, '0');
  const hour = String(parsed.getHours()).padStart(2, '0');
  const minute = String(parsed.getMinutes()).padStart(2, '0');
  return { datePart: `${year}-${month}-${day}`, hour, minute };
}

/**
 * Ghép phần ngày và giờ/phút 24h thành chuỗi chuẩn YYYY-MM-DDTHH:mm.
 */
export function buildDateTime24hValue(datePart, hour = '08', minute = '00') {
  if (!datePart) return '';
  const hh = String(Math.min(23, Math.max(0, Number(hour) || 0))).padStart(2, '0');
  const mm = String(Math.min(59, Math.max(0, Number(minute) || 0))).padStart(2, '0');
  return `${datePart}T${hh}:${mm}`;
}

/**
 * Lấy phần YYYY-MM-DD từ chuỗi min/max dạng YYYY-MM-DDTHH:mm để ràng buộc input date.
 */
export function extractDateOnly(value) {
  if (!value || typeof value !== 'string') return undefined;
  const { datePart } = parseDateTime24hParts(value);
  return datePart || undefined;
}
