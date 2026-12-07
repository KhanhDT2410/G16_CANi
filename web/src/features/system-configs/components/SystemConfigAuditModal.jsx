import React, { useState, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { systemConfigApi } from '../api/systemConfigApi';

export const SystemConfigAuditModal = ({ isOpen, filterKey, onClose }) => {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    let mounted = true;
    setLoading(true);
    systemConfigApi
      .getAuditHistory(filterKey || undefined)
      .then((data) => {
        if (mounted) setItems(data || []);
      })
      .catch(() => {
        if (mounted) setItems([]);
      })
      .finally(() => {
        if (mounted) setLoading(false);
      });
    return () => {
      mounted = false;
    };
  }, [isOpen, filterKey]);

  if (!isOpen || typeof document === 'undefined') return null;

  return createPortal(
    <div
      style={{
        position: 'fixed',
        inset: 0,
        backgroundColor: 'rgba(15, 23, 42, 0.6)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        zIndex: 100000,
        padding: '1rem',
      }}
      onClick={onClose}
    >
      <div
        style={{
          width: '100%',
          maxWidth: '820px',
          maxHeight: '82vh',
          background: '#fff',
          borderRadius: '14px',
          boxShadow: '0 20px 25px -5px rgba(0, 0, 0, 0.15)',
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ padding: '1.1rem 1.4rem', borderBottom: '1px solid #e2e8f0', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div>
            <h3 style={{ margin: 0, fontSize: '1.05rem', fontWeight: 800, color: '#0f172a' }}>
              Lịch Sử Kiểm Toán Cấu Hình Hệ Thống
            </h3>
            <p style={{ margin: '3px 0 0', fontSize: '0.8rem', color: '#64748b' }}>
              Đối soát giá trị cũ, giá trị mới, người thực hiện và thời điểm cập nhật
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            style={{ background: 'transparent', border: 'none', fontSize: '1.2rem', cursor: 'pointer', color: '#64748b' }}
          >
            ✕
          </button>
        </div>

        <div style={{ padding: '1rem 1.4rem', overflowY: 'auto', flex: 1 }}>
          {loading ? (
            <div style={{ padding: '2rem', textAlign: 'center', color: '#64748b' }}>Đang tải lịch sử kiểm toán...</div>
          ) : items.length === 0 ? (
            <div style={{ padding: '2rem', textAlign: 'center', color: '#64748b' }}>Chưa có lịch sử thay đổi tham số nào được ghi nhận.</div>
          ) : (
            <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '0.84rem' }}>
              <thead>
                <tr style={{ background: '#f8fafc', textAlign: 'left', borderBottom: '1px solid #e2e8f0' }}>
                  <th style={{ padding: '10px 8px' }}>Thời Gian</th>
                  <th style={{ padding: '10px 8px' }}>Tham Số (Key)</th>
                  <th style={{ padding: '10px 8px' }}>Giá Trị Cũ</th>
                  <th style={{ padding: '10px 8px' }}>Giá Trị Mới</th>
                  <th style={{ padding: '10px 8px' }}>Người Thực Hiện</th>
                </tr>
              </thead>
              <tbody>
                {items.map((row) => (
                  <tr key={row.auditId} style={{ borderBottom: '1px solid #f1f5f9' }}>
                    <td style={{ padding: '10px 8px', whiteSpace: 'nowrap', color: '#475569' }}>
                      {row.createdAt ? new Date(row.createdAt).toLocaleString('vi-VN') : '—'}
                    </td>
                    <td style={{ padding: '10px 8px', fontFamily: 'monospace', fontWeight: 700, color: '#0f172a' }}>
                      {row.key}
                    </td>
                    <td style={{ padding: '10px 8px', color: '#dc2626', fontWeight: 600 }}>
                      {row.oldValue}
                    </td>
                    <td style={{ padding: '10px 8px', color: '#16a34a', fontWeight: 700 }}>
                      {row.newValue}
                    </td>
                    <td style={{ padding: '10px 8px' }}>
                      <div style={{ fontWeight: 600, color: '#0f172a' }}>{row.actorName || 'Quản trị viên'}</div>
                      {row.actorEmail && <div style={{ fontSize: '0.75rem', color: '#64748b' }}>{row.actorEmail}</div>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>

        <div style={{ padding: '0.9rem 1.4rem', borderTop: '1px solid #e2e8f0', display: 'flex', justifyContent: 'flex-end' }}>
          <button
            type="button"
            onClick={onClose}
            style={{ padding: '0.5rem 1.15rem', borderRadius: '8px', border: '1px solid #cbd5e1', background: '#fff', fontWeight: 600, cursor: 'pointer' }}
          >
            Đóng
          </button>
        </div>
      </div>
    </div>,
    document.body
  );
};

export default SystemConfigAuditModal;
