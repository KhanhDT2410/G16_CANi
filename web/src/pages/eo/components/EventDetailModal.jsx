import React, { useEffect, useMemo, useState } from 'react';
import { createPortal } from 'react-dom';
import { Plus } from 'lucide-react';
import { eoService } from '../../../services/eoService';
import { blockListService } from '../../../services/blockListService';
import { showToast } from '../../../components/common/Toast';
import { showPrompt } from '../../../components/common/PromptModal';
import ShiftEmergencyBanner from './ShiftEmergencyBanner';
import ShiftChromeTabs from './ShiftChromeTabs';
import {
  getActiveEmergencyAlerts,
  getDynamicEventStatus,
  getShiftStaffingAlerts,
  resolveEventEstimatedCost,
} from '../utils/eventHelpers';
import { WorkerProfileModal } from './worker-profile';
import { useWorkerProfile } from '../hooks/useWorkerProfile';
import {
  EventChromeTabs,
  EventDetailKpiGrid,
  EventDetailOverviewCard,
  EventDetailShiftCard,
  EventDetailTopBar,
  EventDetailWorkersSection,
} from './event-detail';
import './EventDetailModal.css';

const HIDDEN_TABS_KEY = 'cani_eo_hidden_event_tabs';

function readHiddenTabs() {
  try {
    const raw = typeof window !== 'undefined' ? sessionStorage.getItem(HIDDEN_TABS_KEY) : null;
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function writeHiddenTabs(ids) {
  try {
    if (typeof window !== 'undefined') {
      sessionStorage.setItem(HIDDEN_TABS_KEY, JSON.stringify(ids));
    }
  } catch {
    // ignore storage errors
  }
}

export default function EventDetailModal({
  isOpen,
  onClose,
  event,
  allEvents = [],
  onSelectEvent,
  asPage = false,
  initialTab = 'SHIFTS',
  onOpenAddShift,
  onOpenInvite,
  onOpenConfirmPublish,
  onOpenEditEvent,
  onEditShift,
  onCancelShift,
  onReloadEvents,
  onOpenShiftQr,
  onOpenShiftWorkspace,
  skillTaxonomy = [],
}) {
  const [activeTab, setActiveTab] = useState(initialTab === 'WORKERS' ? 'WORKERS' : 'SHIFTS');
  const [eventWorkers, setEventWorkers] = useState([]);
  const [loadingWorkers, setLoadingWorkers] = useState(false);
  const [searchWorker, setSearchWorker] = useState('');
  const [workerShiftFilter, setWorkerShiftFilter] = useState('ALL');
  const [workerStatusFilter, setWorkerStatusFilter] = useState('ALL');
  const [workerPage, setWorkerPage] = useState(1);
  const workerPageSize = 15;
  const workerProfile = useWorkerProfile();
  const [activeDetailShiftId, setActiveDetailShiftId] = useState(null);
  const [shiftsViewMode, setShiftsViewMode] = useState('TAB');
  const [showCancelledShifts, setShowCancelledShifts] = useState(false);
  const [dispatchResultsByShiftId] = useState({});
  const [hiddenEventIds, setHiddenEventIds] = useState(() => readHiddenTabs());

  useEffect(() => {
    if (!event?.eventId) return;
    setHiddenEventIds((prev) => {
      if (!prev.includes(event.eventId)) return prev;
      const next = prev.filter((id) => id !== event.eventId);
      writeHiddenTabs(next);
      return next;
    });
  }, [event?.eventId]);

  const handleCloseEventTab = (targetEvent, visibleList) => {
    if (!targetEvent?.eventId || visibleList.length <= 1) return;
    setHiddenEventIds((prev) => {
      if (prev.includes(targetEvent.eventId)) return prev;
      const next = [...prev, targetEvent.eventId];
      writeHiddenTabs(next);
      return next;
    });
    if (targetEvent.eventId === event?.eventId && onSelectEvent) {
      const idx = visibleList.findIndex((e) => e.eventId === targetEvent.eventId);
      const fallback = visibleList[idx + 1] || visibleList[idx - 1];
      if (fallback) onSelectEvent(fallback);
    }
  };

  const handleRestoreEventTab = (targetEvent) => {
    if (!targetEvent?.eventId) return;
    setHiddenEventIds((prev) => {
      const next = prev.filter((id) => id !== targetEvent.eventId);
      writeHiddenTabs(next);
      return next;
    });
    onSelectEvent?.(targetEvent);
  };

  const handleRestoreAllTabs = () => {
    setHiddenEventIds([]);
    writeHiddenTabs([]);
  };

  useEffect(() => {
    setActiveTab(initialTab === 'WORKERS' ? 'WORKERS' : 'SHIFTS');
  }, [initialTab, event?.eventId]);

  useEffect(() => {
    if (isOpen && event?.eventId) {
      const validShifts = (event.shifts || []).filter((s) => s.status !== 'CANCELLED');
      setActiveDetailShiftId((prev) =>
        validShifts.length > 0
          ? validShifts.some((s) => s.shiftId === prev)
            ? prev
            : validShifts[0].shiftId
          : null
      );
      setLoadingWorkers(true);
      eoService
        .getEventWorkers(event.eventId)
        .then((data) => setEventWorkers(Array.isArray(data) ? data : []))
        .catch((err) => {
          console.warn('Lỗi khi tải danh sách nhân sự sự kiện:', err);
          setEventWorkers([]);
        })
        .finally(() => setLoadingWorkers(false));
    }
  }, [isOpen, event?.eventId, event?.shifts]);

  const handleBlockWorker = async (worker) => {
    if (!worker?.userId) {
      showToast('Không tìm thấy thông tin tài khoản để chặn.', 'error');
      return;
    }
    const reason = await showPrompt({
      title: `Chặn nhân sự "${worker.workerName}"`,
      description: 'Người này sẽ không thể nhận ca làm việc của bạn trong tương lai.',
      type: 'danger',
      confirmText: 'Xác nhận chặn',
      inputLabel: 'Lý do chặn (tùy chọn)',
      initialValue: 'Không tuân thủ quy định ca làm',
      isMultiline: true,
      allowEmpty: true,
    });
    if (reason === null) return;
    try {
      await blockListService.blockUser(worker.userId, reason);
      showToast(`Đã đưa nhân sự "${worker.workerName}" vào danh sách chặn thành công.`, 'success');
      if (event?.eventId) {
        const data = await eoService.getEventWorkers(event.eventId);
        setEventWorkers(Array.isArray(data) ? data : []);
      }
    } catch (err) {
      showToast(err.response?.data?.message || err.message || 'Lỗi khi chặn nhân sự', 'error');
    }
  };

  const rawShifts = useMemo(() => event?.shifts || [], [event?.shifts]);
  const shifts = useMemo(
    () =>
      rawShifts
        .filter((sh) => sh.status !== 'CANCELLED')
        .sort((a, b) => {
          const pA = a.status === 'ACTIVE' || a.status === 'OPEN' ? 1 : a.status === 'DRAFT' ? 2 : 1;
          const pB = b.status === 'ACTIVE' || b.status === 'OPEN' ? 1 : b.status === 'DRAFT' ? 2 : 1;
          return pA - pB;
        }),
    [rawShifts]
  );
  const cancelledShifts = rawShifts.filter((sh) => sh.status === 'CANCELLED');
  const staffingAlerts = useMemo(() => getShiftStaffingAlerts(shifts, event), [shifts, event]);
  const activeEmergencyAlerts = useMemo(
    () => getActiveEmergencyAlerts(shifts, event, dispatchResultsByShiftId),
    [shifts, event, dispatchResultsByShiftId]
  );

  const skillNameMap = useMemo(() => {
    const m = {};
    (Array.isArray(skillTaxonomy) ? skillTaxonomy : []).forEach((sk) => {
      if (sk?.skillId) m[sk.skillId] = sk.name;
    });
    return m;
  }, [skillTaxonomy]);

  const selectableEventsCount = useMemo(
    () => (Array.isArray(allEvents) ? allEvents.filter((e) => e && e.status !== 'CANCELLED').length : 0),
    [allEvents]
  );

  if (!isOpen) return null;
  if (!event) {
    if (!asPage) return null;
    return (
      <div className="ed-empty-page-card animate-fade-in-up">
        <h3>Chưa chọn sự kiện để xem chi tiết</h3>
        <p>Vui lòng chọn một sự kiện từ danh sách để xem đầy đủ thông tin, ca làm việc và nhân sự.</p>
        <button type="button" className="ed-btn-primary" onClick={onClose}>
          Quay lại Danh sách sự kiện
        </button>
      </div>
    );
  }

  const totalRequired = event.totalRequiredWorkers || shifts.reduce((s, sh) => s + (sh.requiredWorkers || 0), 0);
  const totalConfirmed = event.totalConfirmedWorkers || shifts.reduce((s, sh) => s + (sh.confirmedWorkers || 0), 0);
  const fillRate = totalRequired > 0 ? Math.round((totalConfirmed / totalRequired) * 100) : 0;
  const hasStaffingShortage = staffingAlerts.length > 0 || (totalRequired > 0 && fillRate < 50);
  const totalCost = resolveEventEstimatedCost(event);

  const formatTime = (timeStr, fallback = '--:--') => {
    if (!timeStr) return fallback;
    try {
      return new Date(timeStr).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
    } catch {
      return fallback;
    }
  };

  const formatDate = (dateStr) => {
    if (!dateStr) return 'Chưa ấn định ngày';
    try {
      return new Date(dateStr).toLocaleDateString('vi-VN', {
        weekday: 'short',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
      });
    } catch {
      return dateStr;
    }
  };

  const formatDateTimeRange = (start, end) => {
    if (!start && !end) return formatDate(event.eventDate);
    try {
      const s = start ? new Date(start) : null;
      const e = end ? new Date(end) : null;
      if (s && e) {
        return `${s.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })} ${s.toLocaleDateString('vi-VN')} – ${e.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' })} ${e.toLocaleDateString('vi-VN')}`;
      }
      return formatDate(start || end);
    } catch {
      return formatDate(event.eventDate);
    }
  };

  const buildSkillSummary = (shift) => {
    const parts = [];
    const performedName = shift.performedSkillName || skillNameMap[shift.performedSkillId];
    if (performedName) parts.push(`Chính: ${performedName}`);
    if (Array.isArray(shift.skillRequirements) && shift.skillRequirements.length > 0) {
      parts.push(
        shift.skillRequirements
          .map((r) => `${r.requirementType === 'PREFERRED' ? 'Ưu tiên' : 'Bắt buộc'}: ${r.skillName || skillNameMap[r.skillId] || 'Kỹ năng'}`)
          .join(', ')
      );
    } else if (Array.isArray(shift.requiredSkills) && shift.requiredSkills.length > 0) {
      parts.push(
        shift.requiredSkills.map((id) => skillNameMap[id]).filter(Boolean).join(', ') ||
          `${shift.requiredSkills.length} kỹ năng`
      );
    }
    return parts.join(' • ');
  };

  const filteredWorkers = eventWorkers.filter((w) => {
    if (workerShiftFilter !== 'ALL' && String(w.shiftId || w.jobType || '') !== workerShiftFilter) return false;
    if (
      workerStatusFilter === 'CHECKED_IN' &&
      (!w.checkinTime || w.assignmentStatus === 'NO_SHOW' || w.assignmentStatus === 'CANCELLED')
    ) {
      return false;
    }
    if (
      workerStatusFilter === 'WAITING' &&
      (w.checkinTime || ['NO_SHOW', 'CANCELLED', 'REJECTED'].includes(w.assignmentStatus))
    ) {
      return false;
    }
    if (workerStatusFilter === 'NO_SHOW' && w.assignmentStatus !== 'NO_SHOW') return false;
    if (!searchWorker.trim()) return true;
    const q = searchWorker.toLowerCase();
    return (
      (w.workerName && w.workerName.toLowerCase().includes(q)) ||
      (w.jobType && w.jobType.toLowerCase().includes(q)) ||
      (w.workerPhone && w.workerPhone.includes(q))
    );
  });

  const workerTotalPages = Math.max(1, Math.ceil(filteredWorkers.length / workerPageSize));
  const safeWorkerPage = Math.min(Math.max(1, workerPage), workerTotalPages);
  const paginatedEventWorkers = filteredWorkers.slice(
    (safeWorkerPage - 1) * workerPageSize,
    safeWorkerPage * workerPageSize
  );
  const selectedDetailShift = shifts.find((s) => s.shiftId === activeDetailShiftId) || shifts[0] || null;
  const eventDynStatus = getDynamicEventStatus(event);
  const isEventEndedOrCancelled =
    eventDynStatus.code === 'COMPLETED' ||
    eventDynStatus.code === 'CANCELLED' ||
    event?.status === 'COMPLETED' ||
    event?.status === 'CANCELLED';

  const showEventChromeTabs = asPage && selectableEventsCount > 0;

  const contentBox = (
    <div
      className={asPage ? 'ed-workspace-shell' : 'event-detail-modal-box'}
      onClick={(e) => e.stopPropagation()}
    >
      {asPage && (
        <EventDetailTopBar
          event={event}
          activeShiftCount={shifts.length || Number(event.totalShifts || 0)}
          selectedShift={selectedDetailShift}
          onBack={onClose}
          onSaveDraftToast={() => {
            showToast('Đã lưu sự kiện ở trạng thái Bản nháp!', 'success');
            onReloadEvents?.();
          }}
          onOpenConfirmPublish={onOpenConfirmPublish}
          onOpenShiftQr={onOpenShiftQr}
          onOpenShiftWorkspace={onOpenShiftWorkspace}
          onOpenEditEvent={onOpenEditEvent}
        />
      )}

      <div className="ed-workspace-body">
        <div className={showEventChromeTabs ? 'ed-event-tabs-shell' : ''}>
          {showEventChromeTabs && (
            <EventChromeTabs
              events={allEvents}
              activeEventId={event.eventId}
              hiddenEventIds={hiddenEventIds}
              onSelectEvent={onSelectEvent}
              onCloseTab={handleCloseEventTab}
              onRestoreEvent={handleRestoreEventTab}
              onRestoreAll={handleRestoreAllTabs}
              accentColor="#5B86E5"
            />
          )}

          <EventDetailOverviewCard
            event={event}
            asPage={asPage}
            chromeConnected={showEventChromeTabs}
            formatDate={formatDate}
            formatDateTimeRange={formatDateTimeRange}
            onClose={onClose}
          />
        </div>

        <EventDetailKpiGrid
          totalShifts={shifts.length}
          totalRequired={totalRequired}
          totalConfirmed={totalConfirmed}
          fillRate={fillRate}
          hasStaffingShortage={hasStaffingShortage}
          totalCost={totalCost}
        />

        {/* Khối quản lý Ca & Nhân sự với 2 tab sạch */}
        <section className="ed-main-panel">
          <div className="event-detail-tabs-header">
            <button
              type="button"
              className={`event-detail-tab-btn ${activeTab === 'SHIFTS' ? 'active' : ''}`}
              onClick={() => setActiveTab('SHIFTS')}
            >
              Ca làm việc ({shifts.length})
            </button>
            <button
              type="button"
              className={`event-detail-tab-btn ${activeTab === 'WORKERS' ? 'active' : ''}`}
              onClick={() => setActiveTab('WORKERS')}
            >
              Nhân sự ({eventWorkers.length || totalConfirmed})
            </button>
          </div>

          {activeTab === 'SHIFTS' && (
            <div className="event-detail-shifts-section">
              <div className="shifts-section-header">
                <h4 className="shifts-title">Danh sách ca</h4>
                <div className="ed-shifts-toolbar">
                  {shifts.length > 1 && (
                    <div className="shifts-view-toggle" role="group" aria-label="Kiểu hiển thị ca làm việc">
                      <button
                        type="button"
                        className={`shifts-view-toggle-btn ${shiftsViewMode === 'TAB' ? 'is-active' : ''}`}
                        onClick={() => setShiftsViewMode('TAB')}
                      >
                        Kiểu tab
                      </button>
                      <button
                        type="button"
                        className={`shifts-view-toggle-btn ${shiftsViewMode === 'LIST' ? 'is-active' : ''}`}
                        onClick={() => setShiftsViewMode('LIST')}
                      >
                        Danh sách
                      </button>
                    </div>
                  )}
                  {!isEventEndedOrCancelled && (
                    <button
                      type="button"
                      className="btn-add-shift-pill"
                      onClick={() => {
                        if (!asPage) onClose();
                        onOpenAddShift(event.eventId);
                      }}
                    >
                      <Plus size={14} aria-hidden="true" />
                      <span>Thêm ca làm việc</span>
                    </button>
                  )}
                </div>
              </div>

              {onOpenShiftWorkspace && staffingAlerts.length > 0 && (
                <div className="ed-shortage-actions">
                  {staffingAlerts.filter(({ shift }) => shift?.shiftId).map(({ shift, missing }) => (
                    <button key={shift.shiftId} type="button" className="ed-shortage-button"
                      onClick={() => onOpenShiftWorkspace(shift)}>
                      {shift.jobType} · {formatTime(shift.startTime, '—')}–{formatTime(shift.endTime, '—')} · Thiếu {missing} người
                    </button>
                  ))}
                </div>
              )}

              {activeEmergencyAlerts.length > 0 && (
                <div className="ed-emergency-stack">
                  <div className="ed-emergency-heading">
                    Đang điều phối khẩn cấp ({activeEmergencyAlerts.length} ca)
                  </div>
                  {activeEmergencyAlerts.map((alertSummary) => (
                    <ShiftEmergencyBanner
                      key={alertSummary.shift.shiftId}
                      shift={alertSummary.shift}
                      event={event}
                      localDispatchResult={dispatchResultsByShiftId[alertSummary.shift.shiftId]}
                      onOpenInvite={onOpenInvite}
                    />
                  ))}
                </div>
              )}

              {shifts.length === 0 ? (
                <div className="detail-empty-shifts">
                  <p>Chưa có ca làm việc.</p>
                  {!isEventEndedOrCancelled && (
                    <button
                      type="button"
                      className="btn-add-shift-primary"
                      onClick={() => {
                        if (!asPage) onClose();
                        onOpenAddShift(event.eventId);
                      }}
                    >
                      + Thêm ca làm việc
                    </button>
                  )}
                </div>
              ) : (
                <div>
                  {shiftsViewMode === 'TAB' ? (
                    <div className="shift-chrome-tabs-wrapper">
                      <ShiftChromeTabs
                        shifts={shifts}
                        activeShiftId={selectedDetailShift?.shiftId}
                        event={event}
                        accentColor="#5B86E5"
                        onSelectShift={(nextShift) => setActiveDetailShiftId(nextShift.shiftId)}
                      />
                      <div className="shift-chrome-connected-panel">
                        {selectedDetailShift && (
                          <EventDetailShiftCard
                            shift={selectedDetailShift}
                            event={event}
                            inChromeTab
                            asPage={asPage}
                            skillSummaryText={buildSkillSummary(selectedDetailShift)}
                            dispatchResult={dispatchResultsByShiftId[selectedDetailShift.shiftId]}
                            formatTime={formatTime}
                            onCloseModal={onClose}
                            onOpenInvite={onOpenInvite}
                            onEditShift={onEditShift}
                            onCancelShift={onCancelShift}
                            onOpenShiftQr={onOpenShiftQr}
                            onOpenShiftWorkspace={onOpenShiftWorkspace}
                          />
                        )}
                      </div>
                    </div>
                  ) : (
                    <div className="detail-shifts-list">
                      {shifts.map((shift, sIdx) => (
                        <EventDetailShiftCard
                          key={shift.shiftId || sIdx}
                          shift={shift}
                          event={event}
                          asPage={asPage}
                          skillSummaryText={buildSkillSummary(shift)}
                          dispatchResult={dispatchResultsByShiftId[shift.shiftId]}
                          formatTime={formatTime}
                          onCloseModal={onClose}
                          onOpenInvite={onOpenInvite}
                          onEditShift={onEditShift}
                          onCancelShift={onCancelShift}
                          onOpenShiftQr={onOpenShiftQr}
                          onOpenShiftWorkspace={onOpenShiftWorkspace}
                        />
                      ))}
                    </div>
                  )}

                  {cancelledShifts.length > 0 && (
                    <div className="ed-cancelled-wrap">
                      <button
                        type="button"
                        className="ed-cancelled-toggle"
                        onClick={() => setShowCancelledShifts((prev) => !prev)}
                      >
                        {showCancelledShifts
                          ? `Ẩn ${cancelledShifts.length} ca đã hủy ▲`
                          : `Xem ${cancelledShifts.length} ca đã hủy (${cancelledShifts.length}) ▼`}
                      </button>
                      {showCancelledShifts && (
                        <div className="ed-cancelled-list">
                          {cancelledShifts.map((shift, idx) => (
                            <div key={shift.shiftId || idx} className="ed-cancelled-item">
                              <span className="ed-cancelled-name">
                                {shift.jobType} ({formatTime(shift.startTime, '08:00')} – {formatTime(shift.endTime, '12:00')})
                              </span>
                              <span className="ed-cancelled-badge">Đã hủy</span>
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                  )}
                </div>
              )}
            </div>
          )}

          {activeTab === 'WORKERS' && (
            <EventDetailWorkersSection
              shifts={shifts}
              eventWorkers={eventWorkers}
              filteredWorkers={filteredWorkers}
              paginatedWorkers={paginatedEventWorkers}
              loadingWorkers={loadingWorkers}
              workerShiftFilter={workerShiftFilter}
              setWorkerShiftFilter={setWorkerShiftFilter}
              workerStatusFilter={workerStatusFilter}
              setWorkerStatusFilter={setWorkerStatusFilter}
              searchWorker={searchWorker}
              setSearchWorker={setSearchWorker}
              safeWorkerPage={safeWorkerPage}
              workerTotalPages={workerTotalPages}
              workerPageSize={workerPageSize}
              setWorkerPage={setWorkerPage}
              formatTime={formatTime}
              onOpenProfile={(id) => workerProfile.openProfile(id)}
              onBlockWorker={handleBlockWorker}
            />
          )}
        </section>
      </div>

      {!asPage && (
        <div className="event-detail-modal-footer">
          <button type="button" className="btn-footer-primary" onClick={onClose}>
            Đóng
          </button>
        </div>
      )}

      <WorkerProfileModal
        isOpen={workerProfile.isOpen}
        loading={workerProfile.loading}
        error={workerProfile.error}
        profile={workerProfile.profile}
        onClose={workerProfile.closeProfile}
      />
    </div>
  );

  if (asPage) return contentBox;

  const modalNode = (
    <div className="event-detail-modal-overlay" onClick={onClose} role="dialog" aria-modal="true">
      {contentBox}
    </div>
  );
  return typeof document !== 'undefined' ? createPortal(modalNode, document.body) : null;
}
