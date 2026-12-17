import React, { useEffect, useState } from 'react';
import { useSignedMediaState } from '../../hooks/useSignedMediaUrl';

/**
 * Hiển thị ảnh hỗ trợ cả URL công khai và tham chiếu Private Bucket (priv:evidence/...) qua Signed URL.
 */
const PrivateMediaImage = ({ src, alt = 'Hình ảnh', className = '', style = {}, onClick, ...rest }) => {
  const { url: resolvedUrl, status } = useSignedMediaState(src);
  const [imgFailed, setImgFailed] = useState(false);

  useEffect(() => {
    setImgFailed(false);
  }, [src, resolvedUrl]);

  if (!src) return null;

  if (status === 'error' || imgFailed) {
    return (
      <div
        className={className}
        style={{
          background: '#fef2f2',
          color: '#b91c1c',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          textAlign: 'center',
          padding: 4,
          fontSize: '0.72rem',
          minHeight: style?.height || 44,
          minWidth: style?.width || 44,
          borderRadius: style?.borderRadius || 6,
          ...style,
        }}
      >
        Lỗi ảnh
      </div>
    );
  }

  if (!resolvedUrl) {
    return (
      <div
        className={className}
        style={{
          background: '#f1f5f9',
          color: '#64748b',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          fontSize: '0.75rem',
          minHeight: style?.height || 44,
          minWidth: style?.width || 44,
          borderRadius: style?.borderRadius || 6,
          ...style,
        }}
      >
        Đang tải...
      </div>
    );
  }

  return (
    <img
      src={resolvedUrl}
      alt={alt}
      className={className}
      style={style}
      onError={() => setImgFailed(true)}
      onClick={onClick ? () => onClick(resolvedUrl) : undefined}
      {...rest}
    />
  );
};

export default PrivateMediaImage;
