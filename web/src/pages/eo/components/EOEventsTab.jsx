import { useEffect, useMemo, useState } from 'react';
import {
  AlertCircle,
  CalendarPlus,
  CalendarX2,
  ClipboardCheck,
  LayoutList,
  Plus,
  RefreshCw,
  SearchX,
} from 'lucide-react';
import EOEventDataState from './EOEventDataState';
import {
  EventsArchivePanel,
  EventsFilterToolbar,
  EventsKpiGrid,
  EventsPaginationBar,
  EventsTableRow,
  computeEventDashboardStats,
} from './events-list';
import { getEventUnderstaffedSummary } from '../utils/eventHelpers';
import './EOEventsTab.css';

export default function EOEventsTab({
  loading,
  loadError,
  allEvents = [],
  filteredEvents = [],
  paginatedEvents,
  currentPage: controlledPage,
  setCurrentPage: setControlledPage,
  pageSize = 10,
  totalPages: controlledTotalPages,
  searchQuery = '',
  setSearchQuery,
  statusFilter = 'ALL',
  setStatusFilter,
  sortBy = 'NEWEST',
  setSortBy,
  activeSubTab = 'list',
  onSubTabChange,
  onOpenEventDetail,
  onOpenShiftWorkspace,
  onDeleteEvent,
  onOpenCreateEvent,
  onOpenAddShift,
  onOpenEditEvent,
  onCancelEvent,
  onOpenConfirmPublish,
  onReloadEvents,
}) {
  const [localPage, setLocalPage] = useState(1);
  const [modeFilter, setModeFilter] = useState('ALL');
  const [understaffedOnly, setUnderstaffedOnly] = useState(false);
  const [openMenuId, setOpenMenuId] = useState(null);

  const currentPage = controlledPage ?? localPage;
  const setCurrentPage = setControlledPage ?? setLocalPage;

  const stats = useMemo(() => computeEventDashboardStats(allEvents), [allEvents]);
  const hasEventData = allEvents.length > 0;

  const hasAdvancedFilter = modeFilter !== 'ALL' || understaffedOnly;
  const understaffedCount = filteredEvents.filter((evt) =>
    (modeFilter === 'ALL' || String(evt.mode || 'MATCHING').toUpperCase() === modeFilter) &&
    getEventUnderstaffedSummary(evt).count > 0
  ).length;

  const effectiveFilteredEvents = useMemo(() => {
    if (!hasAdvancedFilter) return filteredEvents;
    return filteredEvents.filter((evt) => {
      if (modeFilter !== 'ALL') {
        const evtMode = String(evt.mode || 'MATCHING').toUpperCase();
        if (evtMode !== modeFilter) return false;
      }
      if (understaffedOnly && getEventUnderstaffedSummary(evt).count === 0) {
        return false;
      }
      return true;
    });
  }, [filteredEvents, hasAdvancedFilter, modeFilter, understaffedOnly]);

  const totalPages = hasAdvancedFilter
    ? Math.max(1, Math.ceil(effectiveFilteredEvents.length / pageSize))
    : controlledTotalPages ?? Math.max(1, Math.ceil(filteredEvents.length / pageSize));

  const safePage = Math.min(Math.max(1, currentPage), totalPages);

  const displayedEvents = useMemo(() => {
    if (!hasAdvancedFilter && paginatedEvents) {
      return paginatedEvents;
    }
    const startIdx = (safePage - 1) * pageSize;
    return effectiveFilteredEvents.slice(startIdx, startIdx + pageSize);
  }, [hasAdvancedFilter, paginatedEvents, effectiveFilteredEvents, safePage, pageSize]);

  useEffect(() => {
    if (!openMenuId) return undefined;
    const handleOutside = (e) => {
      if (!e.target.closest('.ev-kebab-wrap')) {
        setOpenMenuId(null);
      }
    };
    const handleEsc = (e) => {
      if (e.key === 'Escape') setOpenMenuId(null);
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleEsc);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleEsc);
    };
  }, [openMenuId]);

  const handleResetFilters = () => {
    setSearchQuery?.('');
    setStatusFilter?.('ALL');
    setModeFilter('ALL');
    setUnderstaffedOnly(false);
    setCurrentPage(1);
  };

  if (!hasEventData && (loading || loadError)) {
    return <EOEventDataState loading={loading} onRetry={onReloadEvents} />;
  }

  return (
    <div className="ev-dashboard">
      <header className="ev-page-header">
        <div className="ev-page-header-copy">
          <h1 className="ev-page-title">Quản lý sự kiện</h1>
          <p className="ev-page-subtitle">
            Theo dõi lịch tổ chức, ca làm và tiến độ tuyển nhân sự.
          </p>
        </div>

        <div className="ev-page-header-actions">
          <button
            type="button"
            className="ev-primary-cta"
            onClick={onOpenCreateEvent}
          >
            <Plus size={16} strokeWidth={2.4} />
            <span>Tạo sự kiện</span>
          </button>
        </div>
      </header>

      <nav className="ev-subtabs" aria-label="Điều hướng quản lý sự kiện">
        <button
          type="button"
          className={`ev-subtab-btn ${activeSubTab === 'list' ? 'is-active' : ''}`}
          onClick={() => onSubTabChange?.('list')}
        >
          <LayoutList size={15} />
          <span>Danh sách sự kiện</span>
          <span className="ev-subtab-badge">{stats.nonCancelled.length}</span>
        </button>

        <button
          type="button"
          className={`ev-subtab-btn ${activeSubTab === 'detail' ? 'is-active' : ''}`}
          onClick={() => onSubTabChange?.('detail')}
        >
          <ClipboardCheck size={15} />
          <span>Chi tiết sự kiện & Điểm danh</span>
        </button>

        <button
          type="button"
          className={`ev-subtab-btn ${activeSubTab === 'cancelled' ? 'is-active' : ''}`}
          onClick={() => onSubTabChange?.('cancelled')}
        >
          <CalendarX2 size={15} />
          <span>Sự kiện đã hủy</span>
          {stats.cancelledEvents.length > 0 && (
            <span className="ev-subtab-badge is-danger">
              {stats.cancelledEvents.length}
            </span>
          )}
        </button>
      </nav>

      {loadError && hasEventData && (
        <div className="ev-inline-error" role="alert">
          <AlertCircle size={16} />
          <span>Không thể làm mới dữ liệu mới nhất. Đang hiển thị dữ liệu hiện có.</span>
          <button type="button" className="ev-inline-retry" onClick={onReloadEvents}>
            <RefreshCw size={13} />
            <span>Thử lại</span>
          </button>
        </div>
      )}

      {activeSubTab === 'list' && <EventsKpiGrid stats={stats} />}

      {activeSubTab === 'cancelled' ? (
        <EventsArchivePanel
          cancelledEvents={stats.cancelledEvents}
          cancelledShifts={stats.cancelledShifts}
          onOpenEventDetail={onOpenEventDetail}
          onDeleteEvent={onDeleteEvent}
        />
      ) : (
        <section className="ev-surface-card">
          <EventsFilterToolbar
            searchQuery={searchQuery}
            onSearchChange={(val) => {
              setSearchQuery?.(val);
              setCurrentPage(1);
            }}
            statusFilter={statusFilter}
            onStatusChange={(val) => {
              setStatusFilter?.(val);
              setCurrentPage(1);
            }}
            sortBy={sortBy}
            onSortChange={(val) => {
              setSortBy?.(val);
              setCurrentPage(1);
            }}
            statusCounts={stats.statusCounts}
            modeFilter={modeFilter}
            onModeFilterChange={(val) => {
              setModeFilter(val);
              setCurrentPage(1);
            }}
            understaffedOnly={understaffedOnly}
            understaffedCount={understaffedCount}
            onUnderstaffedOnlyChange={(checked) => {
              setUnderstaffedOnly(checked);
              setCurrentPage(1);
            }}
            onResetFilters={handleResetFilters}
            resultCount={effectiveFilteredEvents.length}
          />

          {displayedEvents.length === 0 ? (
            <div className="ev-empty-state">
              {stats.nonCancelled.length === 0 ? (
                <>
                  <div className="ev-empty-icon">
                    <CalendarPlus size={26} />
                  </div>
                  <h3>Chưa có sự kiện nào</h3>
                  <p>
                    Bắt đầu tạo sự kiện đầu tiên để thiết lập ca làm và tuyển dụng nhân sự.
                  </p>
                  <button
                    type="button"
                    className="ev-primary-cta"
                    onClick={onOpenCreateEvent}
                  >
                    <Plus size={16} />
                    <span>Tạo sự kiện đầu tiên</span>
                  </button>
                </>
              ) : (
                <>
                  <div className="ev-empty-icon is-muted">
                    <SearchX size={26} />
                  </div>
                  <h3>Không tìm thấy sự kiện phù hợp</h3>
                  <p>
                    Thử thay đổi từ khóa tìm kiếm, trạng thái hoặc bộ lọc nâng cao hiện tại.
                  </p>
                  <button
                    type="button"
                    className="ev-secondary-btn"
                    onClick={handleResetFilters}
                  >
                    Đặt lại bộ lọc
                  </button>
                </>
              )}
            </div>
          ) : (
            <div
              className={`ev-table-scroll ${
                openMenuId && displayedEvents.length <= 2 ? 'has-short-open-menu' : ''
              }`}
            >
              <table className="ev-table">
                <thead>
                  <tr>
                    <th>Sự kiện</th>
                    <th>Địa điểm</th>
                    <th>Nhân sự & Tiến độ</th>
                    <th>Dự toán ngân sách</th>
                    <th>Trạng thái</th>
                    <th className="is-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {displayedEvents.map((evt, idx) => (
                    <EventsTableRow
                      key={evt.eventId}
                      evt={evt}
                      isMenuOpen={openMenuId === evt.eventId}
                      openUpward={
                        displayedEvents.length > 2 && idx >= displayedEvents.length - 2
                      }
                      onToggleMenu={() =>
                        setOpenMenuId((prev) =>
                          prev === evt.eventId ? null : evt.eventId
                        )
                      }
                      onCloseMenu={() => setOpenMenuId(null)}
                      onOpenEventDetail={onOpenEventDetail}
                      onOpenShiftWorkspace={onOpenShiftWorkspace}
                      onOpenAddShift={onOpenAddShift}
                      onOpenEditEvent={onOpenEditEvent}
                      onOpenConfirmPublish={onOpenConfirmPublish}
                      onCancelEvent={onCancelEvent}
                      onDeleteEvent={onDeleteEvent}
                    />
                  ))}
                </tbody>
              </table>
            </div>
          )}

          <EventsPaginationBar
            currentPage={safePage}
            totalPages={totalPages}
            pageSize={pageSize}
            totalItems={effectiveFilteredEvents.length}
            onPageChange={setCurrentPage}
          />
        </section>
      )}
    </div>
  );
}
