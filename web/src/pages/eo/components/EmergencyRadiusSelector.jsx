import React from 'react';
import { Radar } from 'lucide-react';
import './EmergencyDispatch.css';

const RADIUS_OPTIONS = [
  { km: 15, label: '15 km', desc: 'Gần điểm tổ chức' },
  { km: 25, label: '25 km', desc: 'Mặc định chuẩn' },
  { km: 30, label: '30 km', desc: 'Mở rộng khu vực' },
  { km: 50, label: '50 km', desc: 'Toàn thành phố' },
];

/**
 * EmergencyRadiusSelector - Bộ chọn bán kính quét mở rộng.
 */
export default function EmergencyRadiusSelector({ radiusKm, onChange, disabled }) {
  return (
    <div>
      <label className="emg-field-label">
        <Radar size={15} aria-hidden="true" />
        <span>Phạm vi bán kính quét tìm Nhân sự:</span>
      </label>
      <div className="emg-radius-grid">
        {RADIUS_OPTIONS.map((opt) => {
          const selected = Number(radiusKm) === opt.km;
          return (
            <button
              key={opt.km}
              type="button"
              disabled={disabled}
              onClick={() => onChange(opt.km)}
              className={`emg-radius-btn ${selected ? 'is-selected' : ''}`}
            >
              <span className="emg-radius-km">{opt.label}</span>
              <span className="emg-radius-desc">{opt.desc}</span>
            </button>
          );
        })}
      </div>
    </div>
  );
}
