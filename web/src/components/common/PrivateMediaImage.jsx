import React from 'react';
import { useSignedMediaUrl } from '../../hooks/useSignedMediaUrl';

/**
 * Hiển thị ảnh hỗ trợ cả URL công khai và tham chiếu Private Bucket (priv:evidence/...) qua Signed URL.
 */
const PrivateMediaImage = ({ src, alt = 'Hình ảnh', className = '', style = {}, onClick, ...rest }) => {
  const resolvedUrl = useSignedMediaUrl(src);

  if (!src) return null;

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
      onClick={onClick ? () => onClick(resolvedUrl) : undefined}
      {...rest}
    />
  );
};

export default PrivateMediaImage;
