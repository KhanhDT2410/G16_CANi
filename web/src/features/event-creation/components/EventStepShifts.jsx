import React from 'react';
import { ArrowLeft, ArrowRight, Plus, Scissors } from 'lucide-react';
import { ROLES } from '../../../pages/eo/hooks/useShifts';
import { formatDateTimeDisplay, getDurationHours } from '../utils/shiftFormHelpers';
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
  setIsAddingShift,
  editingShiftIndex,
  setEditingShiftIndex,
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
  return (
    <div className="animate-fade-in-up">
      <div className="ecw-step-intro">
        <div>
          <h3>Bước 2: Thiết Lập Danh Sách Ca Làm Việc</h3>
          <p>
            Sự kiện: <strong>{eventName}</strong>. Các ca làm việc phải nằm trong khung giờ sự kiện.
          </p>
        </div>

        {!isAddingShift && (
          <button
            type="button"
            className="ecw-btn-primary"
            onClick={() => {
              setEditingShiftIndex(null);
              setShiftErrors({});
              setIsAddingShift(true);
            }}
          >
            <Plus size={16} aria-hidden="true" />
            <span>Thêm Ca Mới</span>
          </button>
        )}
      </div>

      <div className="ecw-context-banner">
        <div>
          <div className="ecw-context-label">Khung giờ sự kiện ({floorInfo.regionLabel}):</div>
          <div className="ecw-context-value">
            {formatDateTimeDisplay(eventStart)} đến {formatDateTimeDisplay(eventEnd)}
            <span className="ecw-context-duration">({getDurationHours(eventStart, eventEnd)} giờ)</span>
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
              disabled={submitting}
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
              Tổng: {totalWorkers} nhân sự • Dự toán: {totalEstimatedCost.toLocaleString('vi-VN')} đ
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
            />
          ))}
        </div>
      )}

      {isAddingShift && (
        <form
          onSubmit={onSaveShift}
          className={`ecw-shift-form-card ${editingShiftIndex !== null ? 'is-editing' : ''}`}
        >
          <div className="ecw-shift-form-head">
            <h4>
              {editingShiftIndex !== null
                ? `Đang Chỉnh Sửa Ca #${editingShiftIndex + 1}`
                : `Thông Tin Ca Làm Việc ${shiftsList.length > 0 ? `Thứ ${shiftsList.length + 1}` : 'Đầu Tiên'}`}
            </h4>
            {shiftsList.length > 0 && (
              <button
                type="button"
                onClick={() => {
                  setEditingShiftIndex(null);
                  setShiftErrors({});
                  setIsAddingShift(false);
                }}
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
                onClick={() => {
                  setEditingShiftIndex(null);
                  setShiftErrors({});
                  setIsAddingShift(false);
                }}
              >
                Hủy sửa ca
              </button>
            )}
            <button type="submit" disabled={submitting} className="ecw-btn-primary">
              {submitting
                ? 'Đang lưu...'
                : editingShiftIndex !== null
                  ? `Lưu Cập Nhật Ca #${editingShiftIndex + 1}`
                  : 'Lưu Ca Làm Việc'}
            </button>
          </div>
        </form>
      )}

      <div className="ecw-footer-bar ecw-sticky-footer">
        <button type="button" className="ecw-btn-secondary" onClick={onBackToStep1}>
          <ArrowLeft size={16} aria-hidden="true" />
          <span>Quay Lại Bước 1</span>
        </button>
        <button
          type="button"
          className="ecw-btn-primary"
          disabled={shiftsList.length === 0}
          onClick={onProceedToStep3}
        >
          <span>Tiếp Tục Sang Bước 3</span>
          <ArrowRight size={16} aria-hidden="true" />
        </button>
      </div>
    </div>
  );
}
