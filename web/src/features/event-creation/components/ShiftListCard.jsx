import React from 'react';
import { Clock, Copy, Pencil, Trash2 } from 'lucide-react';
import WageReviewBadge from '../../../components/common/WageReviewBadge';
import { normalizeChecklistItems } from '../../../pages/eo/hooks/useShifts';
import { computeShiftCost, formatShiftDuration, getShiftDurationMinutes } from '../../../pages/eo/utils/wageCalculationHelpers';

/**
 * ShiftListCard - Thẻ tóm tắt một ca làm việc trong danh sách Bước 2.
 */
export default function ShiftListCard({
  shift,
  index,
  isEditing,
  skillNameMap,
  onEdit,
  onDuplicate,
  onDelete,
  disableDelete,
}) {
  const duration = formatShiftDuration(getShiftDurationMinutes(shift.startTime, shift.endTime));
  const parsedTasks = normalizeChecklistItems(shift.checklistItems || shift.checklist);
  const hasSkills =
    Boolean(shift.performedSkillId || shift.performedSkillName) ||
    (Array.isArray(shift.skillRequirements) && shift.skillRequirements.length > 0) ||
    (Array.isArray(shift.requiredSkills) && shift.requiredSkills.length > 0);

  return (
    <div className={`ecw-shift-card ${isEditing ? 'is-editing' : ''}`}>
      <div className="ecw-shift-card-top">
        <div className="ecw-shift-card-info">
          <div className="ecw-shift-title-row">
            <span className="ecw-shift-index-badge">Ca #{index + 1}</span>
            <strong className="ecw-shift-job-name">{shift.jobType}</strong>
            <span className="ecw-shift-wage-inline">
              {shift.requiredWorkers} người × {Number(shift.hourlyWage || 0).toLocaleString('vi-VN')} đ/h
            </span>
            <span className={`ecw-pill-tag ${parsedTasks.length > 0 ? 'is-success' : 'is-warning'}`}>
              {parsedTasks.length > 0 ? `${parsedTasks.length} đầu việc` : 'Chưa có đầu việc'}
            </span>
            <WageReviewBadge wageReview={shift.wageReview} compact />
          </div>

          {shift.wageReview?.status === 'REJECTED' && shift.wageReview?.reviewNote && (
            <div
              style={{
                marginTop: '6px',
                padding: '6px 10px',
                borderRadius: '8px',
                background: '#fef2f2',
                border: '1px solid #fecaca',
                color: '#991b1b',
                fontSize: '0.8rem',
              }}
            >
              <strong>Lý do từ chối:</strong> {shift.wageReview.reviewNote}
            </div>
          )}

          {shift.wageReview?.pendingHourlyWage != null && shift.wageReview?.status !== 'APPROVED' && (
            <div style={{ marginTop: '4px', fontSize: '0.8rem', color: '#b45309' }}>
              Mức lương đề xuất chờ duyệt: <strong>{Number(shift.wageReview.pendingHourlyWage).toLocaleString('vi-VN')} đ/h</strong>
            </div>
          )}

          <div className="ecw-shift-meta-row">
            <span className="ecw-inline-icon-text">
              <Clock size={13} aria-hidden="true" />
              <span>
                {duration} (
                {new Date(shift.startTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })} –{' '}
                {new Date(shift.endTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })})
              </span>
            </span>
            {shift.arrivalTime &&
              new Date(shift.arrivalTime).getTime() !== new Date(shift.startTime).getTime() && (
                <span className="ecw-arrival-highlight">
                  Có mặt từ {new Date(shift.arrivalTime).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                </span>
              )}
            <span>
              Chi phí dự kiến: <strong className="ecw-text-ink">{computeShiftCost(shift).toLocaleString('vi-VN')} đ</strong>
            </span>
            {shift.allowance > 0 && <span>Phụ cấp: {Number(shift.allowance).toLocaleString('vi-VN')} đ</span>}
          </div>

          {hasSkills && (
            <div className="ecw-shift-skills-wrap">
              {(shift.performedSkillName || skillNameMap[shift.performedSkillId]) && (
                <span className="ecw-pill-tag is-success">
                  Kỹ năng chính: {shift.performedSkillName || skillNameMap[shift.performedSkillId]}
                </span>
              )}
              {Array.isArray(shift.skillRequirements) && shift.skillRequirements.length > 0
                ? shift.skillRequirements.map((req) => (
                    <span
                      key={req.skillId}
                      className={`ecw-pill-tag ${req.requirementType === 'PREFERRED' ? 'is-neutral' : 'is-primary'}`}
                    >
                      {req.requirementType === 'PREFERRED' ? 'Ưu tiên' : 'Bắt buộc'}:{' '}
                      {req.skillName || skillNameMap[req.skillId] || 'Kỹ năng'}
                    </span>
                  ))
                : (shift.requiredSkills || []).map((skillId) => (
                    <span key={skillId} className="ecw-pill-tag is-primary">
                      Bắt buộc: {skillNameMap[skillId] || 'Kỹ năng yêu cầu'}
                    </span>
                  ))}
            </div>
          )}

          {isEditing && shift.description && (
            <div className="ecw-shift-desc-quote">&ldquo;{shift.description}&rdquo;</div>
          )}
        </div>

        <div className="ecw-shift-card-actions">
          {onDuplicate && (
            <button
              type="button"
              onClick={onDuplicate}
              className="ecw-shift-btn-copy"
              title="Nhân bản thông số ca này sang ca mới"
            >
              <Copy size={13} aria-hidden="true" />
              <span>Nhân bản</span>
            </button>
          )}
          <button
            type="button"
            onClick={onEdit}
            className={`ecw-shift-btn-edit ${isEditing ? 'is-active' : ''}`}
          >
            <Pencil size={13} aria-hidden="true" />
            <span>{isEditing ? 'Đang sửa' : 'Sửa ca'}</span>
          </button>
          <button type="button" onClick={onDelete} disabled={disableDelete} className="ecw-shift-btn-delete">
            <Trash2 size={13} aria-hidden="true" />
            <span>Xóa</span>
          </button>
        </div>
      </div>

      {isEditing && shift.imageUrl && (
        <div className="ecw-poster-preview ecw-shift-thumb">
          <img src={shift.imageUrl} alt={shift.jobType} onError={(e) => (e.target.style.display = 'none')} />
        </div>
      )}
    </div>
  );
}
