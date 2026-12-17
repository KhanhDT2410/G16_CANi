import { apiClient } from './api';

const PRIVATE_PREFIX = 'priv:evidence/';
const CACHE_TTL_MS = 10 * 60 * 1000; // 10 phút (nhỏ hơn TTL 15 phút của Backend)

const urlCache = new Map();
const inflightRequests = new Map();

export function isPrivateMediaRef(rawUrl) {
  return typeof rawUrl === 'string' && rawUrl.trim().startsWith(PRIVATE_PREFIX);
}

export function getCachedSignedUrl(rawRef) {
  if (!isPrivateMediaRef(rawRef)) return null;
  const key = rawRef.trim();
  const entry = urlCache.get(key);
  if (!entry) return null;
  if (Date.now() > entry.expiresAt) {
    urlCache.delete(key);
    return null;
  }
  return entry.url;
}

export async function getSignedMediaUrl(rawRef, { refresh = false } = {}) {
  if (!isPrivateMediaRef(rawRef)) return rawRef || '';
  const key = rawRef.trim();

  if (refresh) urlCache.delete(key);
  const cached = getCachedSignedUrl(key);
  if (cached) return cached;

  if (inflightRequests.has(key)) {
    return inflightRequests.get(key);
  }

  const promise = apiClient
    .get('/v1/media/signed-url', { params: { ref: key }, timeout: 15_000 })
    .then((res) => {
      const signedUrl = res.data?.data?.signedUrl || '';
      if (signedUrl) {
        urlCache.set(key, { url: signedUrl, expiresAt: Date.now() + CACHE_TTL_MS });
      }
      return signedUrl;
    })
    .finally(() => {
      inflightRequests.delete(key);
    });

  inflightRequests.set(key, promise);
  return promise;
}

export async function resolveMediaUrlAsync(rawUrl, fallbackResolver = (u) => u) {
  if (!rawUrl) return '';
  if (isPrivateMediaRef(rawUrl)) {
    return getSignedMediaUrl(rawUrl);
  }
  return fallbackResolver(rawUrl);
}

export async function getSignedMediaUrlsBatch(rawRefs = []) {
  const uniqueRefs = [...new Set(
    (Array.isArray(rawRefs) ? rawRefs : [])
      .map((r) => (typeof r === 'string' ? r.trim() : ''))
      .filter((r) => isPrivateMediaRef(r) && !getCachedSignedUrl(r))
  )];

  if (uniqueRefs.length === 0) return;

  const res = await apiClient.post('/v1/media/signed-urls', { refs: uniqueRefs });
  const map = res.data?.data || {};
  const expiresAt = Date.now() + CACHE_TTL_MS;
  Object.entries(map).forEach(([ref, signedUrl]) => {
    if (signedUrl) {
      urlCache.set(ref, { url: signedUrl, expiresAt });
    }
  });
}
