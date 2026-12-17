import { useState, useEffect } from 'react';
import { resolveAssetUrl } from '../utils/assetUrl';
import { getCachedSignedUrl, getSignedMediaUrl, isPrivateMediaRef } from '../services/mediaService';

/**
 * Resolve URL ảnh công khai (Cloudinary/http) hoặc gọi endpoint riêng lấy Signed URL cho priv:evidence/...
 * Trả về { url, status: 'empty' | 'loading' | 'ready' | 'error' }.
 */
export function useSignedMediaState(rawUrl) {
  const isPrivate = isPrivateMediaRef(rawUrl);
  const [state, setState] = useState(() => {
    if (!rawUrl) return { url: '', status: 'empty' };
    if (!isPrivate) return { url: resolveAssetUrl(rawUrl), status: 'ready' };
    const cached = getCachedSignedUrl(rawUrl);
    return cached ? { url: cached, status: 'ready' } : { url: '', status: 'loading' };
  });

  useEffect(() => {
    if (!rawUrl) {
      setState({ url: '', status: 'empty' });
      return undefined;
    }
    if (!isPrivate) {
      setState({ url: resolveAssetUrl(rawUrl), status: 'ready' });
      return undefined;
    }
    const cached = getCachedSignedUrl(rawUrl);
    if (cached) {
      setState({ url: cached, status: 'ready' });
      return undefined;
    }
    let cancelled = false;
    setState({ url: '', status: 'loading' });
    getSignedMediaUrl(rawUrl)
      .then((url) => {
        if (!cancelled) {
          setState(url ? { url, status: 'ready' } : { url: '', status: 'error' });
        }
      })
      .catch(() => {
        if (!cancelled) setState({ url: '', status: 'error' });
      });
    return () => {
      cancelled = true;
    };
  }, [rawUrl, isPrivate]);

  return state;
}

/**
 * Resolve URL ảnh công khai (Cloudinary/http) hoặc gọi endpoint riêng lấy Signed URL cho priv:evidence/...
 */
export function useSignedMediaUrl(rawUrl) {
  return useSignedMediaState(rawUrl).url;
}
