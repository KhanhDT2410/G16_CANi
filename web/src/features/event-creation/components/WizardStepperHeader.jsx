import React from 'react';
import { ArrowLeft, Check } from 'lucide-react';

const STEP_ITEMS = [
  { num: 1, title: 'Sự kiện & Địa điểm', sub: 'Tên, thời gian, bản đồ' },
  { num: 2, title: 'Danh sách ca làm', sub: 'Vị trí, thù lao, đầu việc' },
  { num: 3, title: 'Xác nhận & Đăng tuyển', sub: 'Dự toán & kích hoạt' },
];

/**
 * WizardStepperHeader - Thanh tiêu đề và điều hướng 3 bước tạo sự kiện.
 */
export default function WizardStepperHeader({
  title,
  currentStep,
  hasDraft,
  canJumpToStep,
  onJumpToStep,
  onCancel,
}) {
  return (
    <header className="ecw-header-card">
      <div className="ecw-header-top">
        <div className="ecw-header-left">
          <button type="button" className="ecw-back-btn" onClick={onCancel}>
            <ArrowLeft size={15} strokeWidth={2.2} aria-hidden="true" />
            <span>Quay lại danh sách sự kiện</span>
          </button>
          <div className="ecw-header-titles">
            <span className="ecw-eyebrow">Quy trình thiết lập 3 bước</span>
            <h1>{title || 'Tạo Sự Kiện & Ca Làm Việc Mới'}</h1>
          </div>
        </div>

        {hasDraft && (
          <span className="ecw-draft-pill">
            <span className="ecw-draft-dot" aria-hidden="true" />
            <span>Đã lưu bản nháp sự kiện</span>
          </span>
        )}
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
                <span className="ecw-step-sub">{st.sub}</span>
              </span>
            </button>
          );
        })}
      </div>
    </header>
  );
}
