import React, { useEffect, useRef } from 'react';
import { ArrowLeft, ArrowRight, Plus, Scissors } from 'lucide-react';
import { ROLES } from '../../../pages/eo/hooks/useShifts';
import { formatDateTimeDisplay } from '../utils/shiftFormHelpers';
import ShiftTimelineBar from './ShiftTimelineBar';
import ShiftListCard from './ShiftListCard';
import ShiftFormPanel from './ShiftFormPanel';

/**
 * EventStepShifts - Bước 2: Quản lý danh sách ca, Timeline trực quan & Biểu mẫu tạo/sửa ca.
 */
export default function EventStepShifts({
  eventName,
  eventStart,
  eventEnd,
  floorInfo,
  shiftsList,
  totalWorkers,
  totalEstimatedCost,
  isAddingShift,
  onOpenShiftForm,
  editingShiftIndex,
  hasUnsavedShift,
  shiftNavigationPending,
  onKeepEditing,
  onResolveNavigation,
  onCloseShiftForm,
  shiftErrors,
  setShiftErrors,
  currentShift,
  setCurrentShift,
  wageMode,
  onSwitchWageMode,
  shiftPackageWage,
  setShiftPackageWage,
  onPackageWageChange,
  currentDurationHours,
  currentShiftTotal,
  riskAnalysis,
  skillTaxonomy,
  skillNameMap,
  activeAddress,
  activeLat,
  activeLng,
  submitting,
  onQuickSplit,
  onStartEditShift,
  onDuplicateShift,
  onDeleteShift,
  onRoleChange,
  onShiftTimeChange,
  onBenchmarkLoaded,
  onSaveShift,
  onBackToStep1,
  onProceedToStep3,
}) {
  const formRef = useRef(null);
  const formTitleRef = useRef(null);
  const saveAndContinueRef = useRef(null);

  useEffect(() => {
    if (!isAddingShift || (!shiftsList.length && editingShiftIndex === null)) return;
    formTitleRef.current?.focus({ preventScroll: true });
    formTitleRef.current?.scrollIntoView({ block: 'center' });
  }, [editingShiftIndex, isAddingShift, shiftsList.length]);

  useEffect(() => {
    if (shiftNavigationPending) saveAndContinueRef.current?.focus();
  }, [shiftNavigationPending]);

  return (
    <div className="animate-fade-in-up">
      <div className="ecw-step-intro">
        <div>
          <h3>{eventName ? `Danh Sách Ca Làm — ${eventName}` : 'Danh Sách Ca Làm Việc'}</h3>
        </div>

        {!isAddingShift && (
          <button
            type="button"
            className="ecw-btn-primary"
            onClick={onOpenShiftForm}
            disabled={submitting}
          >
            <Plus size={16} aria-hidden="true" />
            <span>Thêm Ca Mới</span>
          </button>
        )}
      </div>

      <div className="ecw-context-banner">
        <div>
          <div className="ecw-context-label">Khung giờ ({floorInfo.regionLabel}):</div>
          <div className="ecw-context-value">
            {formatDateTimeDisplay(eventStart)} – {formatDateTimeDisplay(eventEnd)}
          </div>
        </div>

        <div className="ecw-split-actions">
          <span className="ecw-split-label">
            <Scissors size={13} aria-hidden="true" />
            <span>Chia nhanh:</span>
          </span>
          {[2, 3].map((cnt) => (
            <button
              key={cnt}
              type="button"
              disabled={submitting || hasUnsavedShift}
              onClick={() => onQuickSplit(cnt)}
              className="ecw-split-btn"
            >
              Chia {cnt} Ca
            </button>
          ))}
        </div>
      </div>

      <ShiftTimelineBar
        eventStart={eventStart}
        eventEnd={eventEnd}
        shifts={shiftsList}
        editingIndex={isAddingShift ? editingShiftIndex : null}
        onSelectShift={(idx) => onStartEditShift(shiftsList[idx], idx)}
      />

      {shiftsList.length > 0 && (
        <div className="ecw-shifts-stack">
          <div className="ecw-shifts-header-row">
            <span>Danh sách ca đã thêm ({shiftsList.length} ca):</span>
            <span className="ecw-shifts-totals">
              Tổng: {totalWorkers} nhân sự • Chi phí dự kiến: {totalEstimatedCost.toLocaleString('vi-VN')} đ
            </span>
          </div>

          {shiftsList.map((shift, idx) => (
            <ShiftListCard
              key={shift.shiftId || idx}
              shift={shift}
              index={idx}
              isEditing={editingShiftIndex === idx && isAddingShift}
              skillNameMap={skillNameMap}
              onEdit={() => onStartEditShift(shift, idx)}
              onDuplicate={() => onDuplicateShift(shift)}
              onDelete={() => onDeleteShift(shift.shiftId, idx)}
              disableDelete={submitting || hasUnsavedShift}
            />
          ))}
        </div>
      )}

      {isAddingShift && (
        <form
          ref={formRef}
          onSubmit={shiftNavigationPending ? (event) => {
            event.preventDefault();
            onResolveNavigation(true);
          } : onSaveShift}
          className={`ecw-shift-form-card ${editingShiftIndex !== null ? 'is-editing' : ''}`}
        >
          <div className="ecw-shift-form-head">
            <h4 ref={formTitleRef} tabIndex={-1}>
              {editingShiftIndex !== null
                ? `Đang Chỉnh Sửa Ca #${editingShiftIndex + 1}`
              : `Thông Tin Ca Làm Việc ${shiftsList.length > 0 ? `Thứ ${shiftsList.length + 1}` : 'Đầu Tiên'}`}
            </h4>
            {hasUnsavedShift && <span className="ecw-unsaved-label">Có thay đổi chưa lưu</span>}
            {shiftsList.length > 0 && (
              <button
                type="button"
                onClick={onCloseShiftForm}
                className="ecw-text-btn is-muted"
              >
                Thu gọn
              </button>
            )}
          </div>

          <ShiftFormPanel
            shiftData={currentShift}
            setShiftData={setCurrentShift}
            errors={shiftErrors}
            setErrors={setShiftErrors}
            roles={ROLES}
            onRoleChange={onRoleChange}
            wageMode={wageMode}
            onSwitchWageMode={onSwitchWageMode}
            shiftPackageWage={shiftPackageWage}
            onPackageWageChange={(val, isSync) =>
              isSync ? setShiftPackageWage(val) : onPackageWageChange(val)
            }
            durationHours={currentDurationHours}
            shiftTotalCost={currentShiftTotal}
            riskAnalysis={riskAnalysis}
            onShiftTimeChange={onShiftTimeChange}
            onBenchmarkLoaded={onBenchmarkLoaded}
            venueAddress={activeAddress}
            venueLat={activeLat}
            venueLng={activeLng}
            eventStartTime={eventStart}
            eventEndTime={eventEnd}
            skillTaxonomy={skillTaxonomy}
            datalistId="wizard-roles-list"
          />

          <div className="ecw-form-submit-row">
            {editingShiftIndex !== null && (
              <button
                type="button"
                className="ecw-btn-secondary"
                onClick={onCloseShiftForm}
              >
                Hủy sửa ca
              </button>
            )}
            <button type="submit" disabled={submitting} className="ecw-btn-primary">
              {submitting
                ? 'Đang lưu...'
                : shiftNavigationPending ? 'Lưu ca và tiếp tục' : editingShiftIndex !== null
                  ? `Lưu Cập Nhật Ca #${editingShiftIndex + 1}`
                  : 'Lưu Ca Làm Việc'}
            </button>
          </div>
        </form>
      )}

      <div className="ecw-footer-bar ecw-sticky-footer">
        {shiftNavigationPending ? (
          <div className="ecw-unsaved-actions">
            <span role="status">Ca này có thay đổi chưa lưu.</span>
            <button ref={saveAndContinueRef} type="button" className="ecw-btn-primary" disabled={submitting}
              onClick={() => formRef.current?.requestSubmit()}>
              Lưu ca và tiếp tục
            </button>
            <button type="button" className="ecw-btn-secondary" disabled={submitting} onClick={() => onResolveNavigation(false)}>
              Bỏ thay đổi
            </button>
            <button type="button" className="ecw-text-btn" disabled={submitting} onClick={onKeepEditing}>
              Tiếp tục chỉnh sửa
            </button>
          </div>
        ) : <>
        <button type="button" className="ecw-btn-secondary" onClick={onBackToStep1}>
          <ArrowLeft size={16} aria-hidden="true" />
          <span>Quay Lại Bước 1</span>
        </button>
        <button
          type="button"
          className="ecw-btn-primary"
          disabled={submitting || (shiftsList.length === 0 && !hasUnsavedShift)}
          onClick={onProceedToStep3}
        >
          <span>Tiếp Tục Sang Bước 3</span>
          <ArrowRight size={16} aria-hidden="true" />
        </button>
        </>}
      </div>
    </div>
  );
}
