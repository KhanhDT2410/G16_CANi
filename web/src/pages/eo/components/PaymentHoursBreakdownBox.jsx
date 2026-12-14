import React from 'react';
import { formatVndWhole } from '../utils/eventHelpers';
import { formatHoursVi } from '../utils/wageCalculationHelpers';

/**
 * Khối hiển thị minh bạch bảng tính thù lao theo giờ thực tế (UC-85)
 * bên trong PaymentDeclarationModal.
 */
export default function PaymentHoursBreakdownBox({
  breakdown,
  currentAmount,
  onApplyAmount,
}) {
  if (!breakdown) return null;

  const {
    plannedHours,
    actualHours,
    isEstimatedFromCheckin,
    hourlyWage,
    allowance,
    emergencyBonus,
    plannedPay,
    actualPay,
  } = breakdown;

  if (plannedPay <= 0 && actualPay <= 0 && hourlyWage <= 0) return null;

  const hasActual = actualHours > 0;
  const hasDiff = hasActual && plannedPay > 0 && actualPay !== plannedPay;
  const numericCurrent = Math.round(Number(currentAmount) || 0);

  const badgeStyle = hasActual
    ? isEstimatedFromCheckin
      ? { background: '#fef3c7', color: '#92400e', label: 'Tạm tính đến hiện tại' }
      : { background: '#dcfce7', color: '#166534', label: 'Đã kết ca' }
    : { background: '#e2e8f0', color: '#475569', label: 'Theo kế hoạch ca' };

  const btnStyle = (isSelected) => ({
    flex: 1,
    minWidth: '150px',
    padding: '0.4rem 0.65rem',
    borderRadius: '6px',
    fontSize: '0.76rem',
    fontWeight: 700,
    cursor: 'pointer',
    border: isSelected ? '1.5px solid #2563eb' : '1px solid #cbd5e1',
    background: isSelected ? '#eff6ff' : '#ffffff',
    color: isSelected ? '#1d4ed8' : '#334155',
  });

  return (
    <div
      style={{
        marginBottom: '0.9rem',
        padding: '0.85rem',
        borderRadius: '8px',
        backgroundColor: '#f8fafc',
        border: '1px solid #cbd5e1',
        fontSize: '0.8rem',
      }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.5rem', marginBottom: '0.55rem', flexWrap: 'wrap' }}>
        <strong style={{ color: '#0f172a', fontSize: '0.83rem' }}>
          Chi tiết tính thù lao theo giờ thực tế
        </strong>
        <span style={{ fontSize: '0.7rem', fontWeight: 700, padding: '2px 8px', borderRadius: 999, background: badgeStyle.background, color: badgeStyle.color }}>
          {badgeStyle.label}
        </span>
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: '0.3rem', color: '#334155' }}>
        {hourlyWage > 0 && (hasActual || plannedHours > 0) && (
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
            <span>
              Đơn giá/giờ × Số giờ {hasActual ? (isEstimatedFromCheckin ? 'tạm tính' : 'thực tế') : 'kế hoạch'}:
            </span>
            <strong>
              {formatVndWhole(hourlyWage)} × {formatHoursVi(hasActual ? actualHours : plannedHours)} giờ
            </strong>
          </div>
        )}

        {allowance > 0 && (
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
            <span>Phụ cấp ca:</span>
            <strong>+{formatVndWhole(allowance)}</strong>
          </div>
        )}

        {emergencyBonus > 0 && (
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
            <span>Thưởng điều phối khẩn cấp:</span>
            <strong style={{ color: '#b45309' }}>+{formatVndWhole(emergencyBonus)}</strong>
          </div>
        )}

        <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem', paddingTop: '0.35rem', borderTop: '1px dashed #cbd5e1', marginTop: '0.15rem' }}>
          <span>
            Tổng thực tính: <strong style={{ color: hasActual ? '#059669' : '#64748b' }}>{hasActual ? formatVndWhole(actualPay) : 'Chưa vào ca'}</strong>
          </span>
          <span>
            Mức kế hoạch ({plannedHours > 0 ? `${formatHoursVi(plannedHours)} giờ` : 'thỏa thuận'}):{' '}
            <strong style={{ color: '#0f172a' }}>{formatVndWhole(plannedPay)}</strong>
          </span>
        </div>
      </div>

      {hasActual && (hasDiff || actualPay > 0 || plannedPay > 0) && (
        <div style={{ display: 'flex', gap: '0.5rem', marginTop: '0.6rem', flexWrap: 'wrap' }}>
          {actualPay > 0 && (
            <button
              type="button"
              onClick={() => onApplyAmount(actualPay)}
              style={btnStyle(numericCurrent === actualPay)}
            >
              Áp dụng theo giờ thực tế ({formatVndWhole(actualPay)})
            </button>
          )}
          {plannedPay > 0 && (
            <button
              type="button"
              onClick={() => onApplyAmount(plannedPay)}
              style={btnStyle(numericCurrent === plannedPay)}
            >
              Áp dụng theo kế hoạch ({formatVndWhole(plannedPay)})
            </button>
          )}
        </div>
      )}
    </div>
  );
}
