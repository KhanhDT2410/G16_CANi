import React from 'react';
import { ArrowLeft, Check } from 'lucide-react';

const STEP_ITEMS = [
  { num: 1, title: 'Sự kiện & Địa điểm' },
  { num: 2, title: 'Danh sách ca làm' },
  { num: 3, title: 'Xác nhận & Đăng tuyển' },
];

/**
 * WizardStepperHeader - Thanh tiêu đề và điều hướng 3 bước tạo sự kiện.
 */
export default function WizardStepperHeader({
  title,
  currentStep,
  canJumpToStep,
  onJumpToStep,
  onCancel,
  helpLink,
}) {
  return (
    <header className="ecw-header-card">
      <div className="ecw-header-top">
        <div className="ecw-header-left">
          <button type="button" className="ecw-back-btn" onClick={onCancel}>
            <ArrowLeft size={15} strokeWidth={2.2} aria-hidden="true" />
            <span>Quay lại</span>
          </button>
          <div className="ecw-header-titles">
            <h1 className="ecw-truncated-title" title={title || undefined}>
              {title || 'Tạo sự kiện mới'}
            </h1>
          </div>
        </div>
        {helpLink}
      </div>

      <div className="ecw-stepper">
        {STEP_ITEMS.map((st) => {
          const isActive = currentStep === st.num;
          const isPassed = currentStep > st.num;
          const clickable = canJumpToStep(st.num);
          return (
            <button
              key={st.num}
              type="button"
              disabled={!clickable}
              onClick={() => clickable && onJumpToStep(st.num)}
              className={`ecw-step-item ${isActive ? 'is-active' : ''} ${isPassed ? 'is-passed' : ''} ${clickable ? 'is-clickable' : ''}`}
            >
              <span className="ecw-step-num">
                {isPassed ? <Check size={14} strokeWidth={2.8} aria-hidden="true" /> : st.num}
              </span>
              <span className="ecw-step-meta">
                <span className="ecw-step-title">
                  {st.num}. {st.title}
                </span>
              </span>
            </button>
          );
        })}
      </div>
    </header>
  );
}
