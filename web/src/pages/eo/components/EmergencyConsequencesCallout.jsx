import React from 'react';

/**
 * EmergencyConsequencesCallout (Ticket EO-010)
 * Khối cảnh báo chi tiết các hệ quả thực tế khi kích hoạt điều phối khẩn cấp.
 */
export default function EmergencyConsequencesCallout({
  radiusKm,
  wageFormatted,
  emergencyBonus = 0,
}) {
  const bonusFormatted =
    Number(emergencyBonus) > 0
      ? new Intl.NumberFormat('vi-VN').format(Number(emergencyBonus)) + ' đ/suất'
      : null;

  return (
    <div
      style={{
        background: '#fffbeb',
        border: '1.5px solid #fde68a',
        borderRadius: 10,
        padding: '0.85rem 1rem',
        display: 'flex',
        flexDirection: 'column',
        gap: '0.45rem',
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: '0.45rem', fontWeight: 800, color: '#92400e', fontSize: '0.88rem' }}>
        <span>Lưu ý khi kích hoạt điều phối khẩn cấp:</span>
      </div>
      <ul style={{ margin: 0, paddingLeft: '1.2rem', fontSize: '0.81rem', color: '#78350f', lineHeight: 1.5 }}>
        <li>
          <strong>Mở rộng bán kính ({radiusKm} km):</strong> Tìm kiếm nhân sự đang sẵn sàng nhận việc trong phạm vi {radiusKm} km và mở ứng tuyển trực tiếp trên Bản đồ việc làm.
        </li>
        <li>
          <strong>Giữ nguyên tiêu chuẩn ca:</strong> Vẫn giữ nguyên các yêu cầu về kỹ năng, chứng chỉ và điểm uy tín của ca.
        </li>
        <li>
          <strong>Thời hạn đề xuất:</strong> Lời mời gửi đến nhân sự hết hạn sau <strong>30 phút</strong>; hệ thống tự tắt điều phối khẩn cấp ngay khi chốt đủ người.
        </li>
        <li>
          <strong>Thù lao:</strong> Giữ mức <strong>{wageFormatted}</strong>
          {bonusFormatted ? (
            <>
              {' '}và cộng thêm <strong>{bonusFormatted}</strong> cho nhân sự nhận ca trong đợt khẩn cấp (không ảnh hưởng người đã chốt trước đó).
            </>
          ) : (
            <> theo thỏa thuận ban đầu.</>
          )}
        </li>
      </ul>
    </div>
  );
}
