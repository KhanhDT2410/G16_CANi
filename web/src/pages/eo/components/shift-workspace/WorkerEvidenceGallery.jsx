import React, { useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { getSignedMediaUrl, isPrivateMediaRef } from '../../../../services/mediaService';
import { resolveAssetUrl } from '../../../../utils/assetUrl';
import './WorkerEvidenceGallery.css';

function EvidencePhoto({ photo }) {
  const [attempt, setAttempt] = useState(0);
  const [url, setUrl] = useState('');
  const [status, setStatus] = useState('loading');

  useEffect(() => {
    let active = true;
    const resolveUrl = async () => {
      try {
        const resolved = isPrivateMediaRef(photo.url)
          ? await getSignedMediaUrl(photo.url, { refresh: attempt > 0 })
          : resolveAssetUrl(photo.url);
        if (!active) return;
        if (resolved) setUrl(resolved);
        else setStatus('failed');
      } catch {
        if (active) setStatus('failed');
      }
    };
    resolveUrl();
    return () => { active = false; };
  }, [photo.url, attempt]);

  if (status === 'failed') {
    return (
      <div className="worker-evidence-gallery__message">
        <p role="status">Không thể tải ảnh minh chứng.</p>
        <button
          type="button"
          className="worker-evidence-gallery__button"
          onClick={() => {
            setUrl('');
            setStatus('loading');
            setAttempt((current) => current + 1);
          }}
        >
          Thử lại
        </button>
      </div>
    );
  }

  if (!url) return <p role="status">Đang tải ảnh…</p>;

  return (
    <img
      src={url}
      alt={photo.title}
      className="worker-evidence-gallery__image"
      onError={() => setStatus('failed')}
    />
  );
}

export default function WorkerEvidenceGallery({ photos, onClose }) {
  const dialogRef = useRef(null);
  const titleId = useId();
  const [index, setIndex] = useState(0);
  const photo = photos[index];
  const lastIndex = photos.length - 1;

  useLayoutEffect(() => {
    const dialog = dialogRef.current;
    dialog.showModal();
    return () => dialog.close();
  }, []);

  function closeGallery() {
    dialogRef.current.close();
    onClose();
  }

  function movePhoto(offset) {
    setIndex((current) => Math.min(lastIndex, Math.max(0, current + offset)));
  }

  function handleKeyDown(event) {
    if (event.key === 'Escape') {
      event.stopPropagation();
    } else if (lastIndex > 0 && (event.key === 'ArrowLeft' || event.key === 'ArrowRight')) {
      event.preventDefault();
      movePhoto(event.key === 'ArrowLeft' ? -1 : 1);
    }
  }

  return (
    <dialog
      ref={dialogRef}
      className="worker-evidence-gallery"
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault();
        closeGallery();
      }}
      onKeyDown={handleKeyDown}
      onClick={(event) => {
        if (event.target === event.currentTarget) closeGallery();
      }}
    >
      <h2 id={titleId} className="worker-evidence-gallery__title">{photo.title}</h2>
      <EvidencePhoto key={index} photo={photo} />
      <div className="worker-evidence-gallery__controls">
        {lastIndex > 0 && (
          <div className="worker-evidence-gallery__navigation" aria-label="Chuyển ảnh">
            <button
              type="button"
              className="worker-evidence-gallery__button"
              aria-label="Ảnh trước"
              disabled={index === 0}
              onClick={() => movePhoto(-1)}
            >
              <ChevronLeft size={20} aria-hidden="true" />
            </button>
            <span role="status">Ảnh {index + 1} / {photos.length}</span>
            <button
              type="button"
              className="worker-evidence-gallery__button"
              aria-label="Ảnh tiếp theo"
              disabled={index === lastIndex}
              onClick={() => movePhoto(1)}
            >
              <ChevronRight size={20} aria-hidden="true" />
            </button>
          </div>
        )}
        <button type="button" className="worker-evidence-gallery__button" onClick={closeGallery} autoFocus>
          Đóng ảnh
        </button>
      </div>
    </dialog>
  );
}
