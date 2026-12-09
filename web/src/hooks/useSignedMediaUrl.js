import { useState, useEffect } from 'react';
import { resolveAssetUrl } from '../utils/assetUrl';
import { getCachedSignedUrl, getSignedMediaUrl, isPrivateMediaRef } from '../services/mediaService';

/**
 * Resolve URL ảnh công khai (Cloudinary/http) hoặc gọi endpoint riêng lấy Signed URL cho priv:evidence/...
 */
export function useSignedMediaUrl(rawUrl) {
  const isPrivate = isPrivateMediaRef(rawUrl);
  const [resolved, setResolved] = useState(() => {
    if (!rawUrl) return '';
    if (!isPrivate) return resolveAssetUrl(rawUrl);
    return getCachedSignedUrl(rawUrl) || '';
  });

  useEffect(() => {
    if (!rawUrl) {
      setResolved('');
      return undefined;
    }
    if (!isPrivate) {
      setResolved(resolveAssetUrl(rawUrl));
      return undefined;
    }
    const cached = getCachedSignedUrl(rawUrl);
    if (cached) {
      setResolved(cached);
      return undefined;
    }
    let cancelled = false;
    getSignedMediaUrl(rawUrl)
      .then((url) => {
        if (!cancelled) setResolved(url || '');
      })
      .catch(() => {
        if (!cancelled) setResolved('');
      });
    return () => {
      cancelled = true;
    };
  }, [rawUrl, isPrivate]);

  return resolved;
}
