import React from 'react';
import { Radar } from 'lucide-react';
import './EmergencyDispatch.css';

const RADIUS_OPTIONS = [
  { km: 5, label: '5 km', desc: 'Rất gần · Kịp ngay' },
  { km: 10, label: '10 km', desc: 'Nội thành gần' },
  { km: 15, label: '15 km', desc: 'Mặc định chuẩn' },
  { km: 20, label: '20 km', desc: 'Mở rộng tối đa' },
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
