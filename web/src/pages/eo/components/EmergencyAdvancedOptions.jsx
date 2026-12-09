import React from 'react';

const BONUS_PRESETS = [0, 30000, 50000, 100000];

export default function EmergencyAdvancedOptions({
  emergencyBonus,
  onChangeEmergencyBonus,
  disabled = false,
}) {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '0.4rem' }}>
      <label style={{ display: 'block', fontSize: '0.84rem', fontWeight: 700, color: '#1e293b' }}>
        Phụ cấp khẩn cấp / suất (đ):
      </label>
      <input
        type="number"
        min="0"
        step="10000"
        disabled={disabled}
        value={emergencyBonus}
        onChange={(e) => onChangeEmergencyBonus(e.target.value)}
        placeholder="0"
        style={{
          width: '100%',
          padding: '0.5rem 0.7rem',
          borderRadius: 8,
          border: '1.5px solid #cbd5e1',
          fontSize: '0.86rem',
          boxSizing: 'border-box',
        }}
      />
      <div style={{ display: 'flex', gap: '0.35rem', flexWrap: 'wrap', marginTop: '0.15rem' }}>
        {BONUS_PRESETS.map((amt) => (
          <button
            key={amt}
            type="button"
            disabled={disabled}
            onClick={() => onChangeEmergencyBonus(amt)}
            style={{
              padding: '3px 9px',
              fontSize: '0.73rem',
              fontWeight: 600,
              borderRadius: 6,
              border: Number(emergencyBonus) === amt ? '1px solid #dc2626' : '1px solid #cbd5e1',
              background: Number(emergencyBonus) === amt ? '#fee2e2' : '#f8fafc',
              color: Number(emergencyBonus) === amt ? '#b91c1c' : '#475569',
              cursor: disabled ? 'not-allowed' : 'pointer',
            }}
          >
            {amt === 0 ? '0đ' : `+${amt / 1000}k`}
          </button>
        ))}
      </div>
    </div>
  );
}
