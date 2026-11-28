import { API_BASE_URL } from '../config/env.js';

/**
 * Chuẩn hóa URL ảnh / tệp đính kèm (URL tương đối /api/..., Data URI, Blob, hoặc URL tuyệt đối).
 */
export function resolveAssetUrl(url, apiBaseUrl = API_BASE_URL) {
  if (!url) return '';
  const trimmed = String(url).trim();
  if (!trimmed) return '';

  if (
    trimmed.startsWith('data:') ||
    trimmed.startsWith('http://') ||
    trimmed.startsWith('https://') ||
    trimmed.startsWith('blob:')
  ) {
    return trimmed;
  }

  const normalizedBaseUrl = String(apiBaseUrl ?? API_BASE_URL).trim().replace(/\/+$/, '');
  if (trimmed.startsWith('/api/')) {
    return `${normalizedBaseUrl}${trimmed}`;
  }
  return `${normalizedBaseUrl}/${trimmed.replace(/^\/+/, '')}`;
}
