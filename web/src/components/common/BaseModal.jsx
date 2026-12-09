import React, { useEffect } from 'react';
import { createPortal } from 'react-dom';
import { X } from 'lucide-react';
import './BaseModal.css';

/**
 * BaseModal - Hộp thoại chuẩn hóa dùng chung cho toàn nền tảng CANi.
 * Hỗ trợ portal, Escape để đóng, sticky header/footer và biến thể kích thước.
 */
export default function BaseModal({
  isOpen,
  onClose,
  title,
  subtitle = null,
  eyebrow = null,
  headerIcon = null,
  size = 'md', // 'sm' | 'md' | 'lg' | 'xl'
  tone = 'default', // 'default' | 'danger' | 'warning' | 'brand'
  disableClose = false,
  closeOnBackdrop = true,
  footer = null,
  titleId = 'cani-dialog-title',
  children,
}) {
  useEffect(() => {
    if (!isOpen) return undefined;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && !disableClose) {
        onClose?.();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, disableClose, onClose]);

  if (!isOpen) return null;

  const modalNode = (
    <div
      className="cani-dialog-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby={title ? titleId : undefined}
      onClick={() => {
        if (closeOnBackdrop && !disableClose) onClose?.();
      }}
    >
      <div
        className={`cani-dialog-panel is-${size} tone-${tone}`}
        onClick={(e) => e.stopPropagation()}
      >
        {(title || eyebrow || onClose) && (
          <header className="cani-dialog-header">
            <div className="cani-dialog-header-main">
              {headerIcon && <div className="cani-dialog-icon">{headerIcon}</div>}
              <div className="cani-dialog-titles">
                {eyebrow && <div className="cani-dialog-eyebrow">{eyebrow}</div>}
                {title && (
                  <h3 id={titleId} className="cani-dialog-title">
                    {title}
                  </h3>
                )}
                {subtitle && <p className="cani-dialog-subtitle">{subtitle}</p>}
              </div>
            </div>
            {onClose && (
              <button
                type="button"
                className="cani-dialog-close"
                onClick={() => !disableClose && onClose?.()}
                disabled={disableClose}
                aria-label="Đóng hộp thoại"
              >
                <X size={18} strokeWidth={2.2} aria-hidden="true" />
              </button>
            )}
          </header>
        )}

        <div className="cani-dialog-body">{children}</div>

        {footer && <footer className="cani-dialog-footer">{footer}</footer>}
      </div>
    </div>
  );

  if (typeof document !== 'undefined' && document.body) {
    return createPortal(modalNode, document.body);
  }
  return modalNode;
}
