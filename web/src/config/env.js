const DEV_API_BASE_URL_FALLBACK = 'http://localhost:8080';

/**
 * Chuẩn hóa và kiểm tra hợp lệ API base URL theo môi trường chạy.
 */
export function resolveApiBaseUrl({ rawUrl, isProd = false } = {}) {
  const normalized = rawUrl == null ? '' : String(rawUrl).trim().replace(/\/+$/, '');

  if (isProd) {
    if (!normalized) {
      throw new Error('Thiếu biến môi trường VITE_API_BASE_URL cho bản dựng production.');
    }
    const lower = normalized.toLowerCase();
    if (lower.includes('localhost') || lower.includes('127.0.0.1')) {
      throw new Error('VITE_API_BASE_URL ở môi trường production không được trỏ về localhost.');
    }
    return normalized;
  }

  return normalized || DEV_API_BASE_URL_FALLBACK;
}

const hasImportMetaEnv = typeof import.meta !== 'undefined' && Boolean(import.meta.env);

export const API_BASE_URL = resolveApiBaseUrl({
  rawUrl: hasImportMetaEnv ? import.meta.env.VITE_API_BASE_URL : undefined,
  isProd: hasImportMetaEnv ? Boolean(import.meta.env.PROD) : false,
});
