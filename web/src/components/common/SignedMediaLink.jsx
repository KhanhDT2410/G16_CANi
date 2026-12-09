import React from 'react';
import { useSignedMediaUrl } from '../../hooks/useSignedMediaUrl';

/**
 * Thẻ liên kết <a> tự động resolve tham chiếu Private Bucket (priv:evidence/...) sang Signed URL.
 */
const SignedMediaLink = ({
  href,
  children,
  fallback = 'span',
  ...rest
}) => {
  const resolvedUrl = useSignedMediaUrl(href);

  if (!href) return null;

  if (!resolvedUrl) {
    const FallbackTag = fallback;
    return (
      <FallbackTag className={rest.className} title={rest.title}>
        {children}
      </FallbackTag>
    );
  }

  return (
    <a href={resolvedUrl} {...rest}>
      {children}
    </a>
  );
};

export default SignedMediaLink;
