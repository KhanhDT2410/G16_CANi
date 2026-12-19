import { useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  ArrowUpDown,
  Calendar,
  ChevronLeft,
  ChevronRight,
  Search,
  X,
} from 'lucide-react';
import { formatCurrencyVnd } from './overviewHelpers';

const PAGE_SIZE = 5;

const STATUS_OPTIONS = [
  { key: 'ALL', label: 'Tất cả trạng thái' },
  { key: 'IN_PROGRESS', label: 'Đang diễn ra' },
  { key: 'RECRUITING', label: 'Đang tìm kiếm nhân sự' },
  { key: 'READY', label: 'Đủ nhân sự • Chờ diễn ra' },
];

export default function OverviewEventsTable({
  eventsFinancialData = [],
  onSelectEvent,
}) {
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [sortBy, setSortBy] = useState('NEWEST');
  const [page, setPage] = useState(1);

  const filteredAndSorted = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = eventsFinancialData.filter((item) => {
      if (q) {
        const hit =
          item.name.toLowerCase().includes(q) ||
          item.venueAddress.toLowerCase().includes(q);
        if (!hit) return false;
      }

      if (statusFilter !== 'ALL' && item.dynamicStatus?.code !== statusFilter) {
        return false;
      }
      return true;
    });

    const sorted = [...list];
    sorted.sort((a, b) => {
      if (sortBy === 'UPCOMING') {
        const now = Date.now();
        const aTime = new Date(a.eventDate || 0).getTime();
        const bTime = new Date(b.eventDate || 0).getTime();
        const aUpcoming = aTime >= now ? aTime : Infinity;
        const bUpcoming = bTime >= now ? bTime : Infinity;
        return aUpcoming - bUpcoming;
      }
      if (sortBy === 'BUDGET_DESC') return b.estimatedBudget - a.estimatedBudget;
      if (sortBy === 'OUTSTANDING_DESC') return b.remainingAmount - a.remainingAmount;
      if (sortBy === 'FILL_ASC') return a.fillRate - b.fillRate;
      return (
        new Date(b.event?.createdAt || b.eventDate || 0) -
        new Date(a.event?.createdAt || a.eventDate || 0)
      );
    });
    return sorted;
  }, [eventsFinancialData, search, statusFilter, sortBy]);

  const totalPages = Math.max(1, Math.ceil(filteredAndSorted.length / PAGE_SIZE));
  const safePage = Math.min(Math.max(1, page), totalPages);
  const rows = filteredAndSorted.slice(
    (safePage - 1) * PAGE_SIZE,
    safePage * PAGE_SIZE
  );

  return (
    <div className="eod-panel-card">
      <div className="eod-panel-head eod-table-head-wrap">
        <div>
          <h3 className="eod-panel-title">
            Sự kiện đang hoạt động <span className="eod-role-count-pill">{filteredAndSorted.length}</span>
          </h3>
        </div>

        <div className="eod-table-controls">
          <div className="eod-table-search">
            <Search size={14} className="eod-table-search-icon" aria-hidden="true" />
            <input
              type="text"
              placeholder="Tìm sự kiện, địa điểm..."
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(1);
              }}
            />
            {search && (
              <button
                type="button"
                className="eod-table-search-clear"
                onClick={() => {
                  setSearch('');
                  setPage(1);
                }}
                aria-label="Xóa từ khóa"
              >
                <X size={13} />
              </button>
            )}
          </div>

          <select
            className="eod-table-select"
            aria-label="Lọc trạng thái sự kiện"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value);
              setPage(1);
            }}
          >
            {STATUS_OPTIONS.map((opt) => (
              <option key={opt.key} value={opt.key}>
                {opt.label}
              </option>
            ))}
          </select>

          <div className="eod-table-sort">
            <ArrowUpDown size={13} className="eod-table-sort-icon" aria-hidden="true" />
            <select
              className="eod-table-select is-with-icon"
              aria-label="Sắp xếp danh sách sự kiện đang hoạt động"
              value={sortBy}
              onChange={(e) => {
                setSortBy(e.target.value);
                setPage(1);
              }}
            >
              <option value="NEWEST">Mới nhất</option>
              <option value="UPCOMING">Sắp diễn ra</option>
              <option value="BUDGET_DESC">Chi phí dự kiến cao nhất</option>
              <option value="OUTSTANDING_DESC">Chờ thanh toán nhiều</option>
              <option value="FILL_ASC">Thiếu nhân sự trước</option>
            </select>
          </div>
        </div>
      </div>

      {rows.length === 0 ? (
        <div className="eod-panel-empty">
          <strong>
            {eventsFinancialData.length === 0
              ? 'Chưa có sự kiện đang hoạt động'
              : 'Không tìm thấy sự kiện theo bộ lọc đã chọn'}
          </strong>
          <span>
            {eventsFinancialData.length === 0
              ? 'Các sự kiện bản nháp hoặc đã kết thúc nằm ở mục Quản lý sự kiện.'
              : 'Thử thay đổi từ khóa hoặc chọn lại trạng thái hiển thị.'}
          </span>
        </div>
      ) : (
        <div className="eod-table-wrap">
          <table className="eod-table">
            <thead>
              <tr>
                <th>Sự kiện &amp; Địa điểm</th>
                <th className="is-center">Số ca</th>
                <th>Nhân sự</th>
                <th className="is-right">Chi phí dự kiến</th>
                <th className="is-right">Đã trả</th>
                <th className="is-right">Chờ thanh toán</th>
                <th className="is-center">Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((item) => {
                const dateLabel = item.eventDate
                  ? new Date(item.eventDate).toLocaleDateString('vi-VN', {
                      day: '2-digit',
                      month: '2-digit',
                      year: 'numeric',
                    })
                  : 'Chưa định ngày';

                return (
                  <tr
                    key={item.eventId}
                    className="eod-table-row"
                    onClick={() => onSelectEvent?.(item.event)}
                  >
                    <td>
                      <div className="eod-evt-cell">
                        <div className="eod-evt-name-row">
                          <span className="eod-evt-name" title={item.name}>
                            {item.name}
                          </span>
                          {item.understaffedCount > 0 && (
                            <span
                              className="eod-evt-warn-dot"
                              title={`Thiếu nhân sự sát giờ (${item.understaffedCount} ca)`}
                            >
                              <AlertTriangle size={12} />
                            </span>
                          )}
                        </div>
                        <div className="eod-evt-meta">
                          <span className="eod-evt-meta-item">
                            <Calendar size={11} aria-hidden="true" />
                            <span>{dateLabel}</span>
                          </span>
                          {item.dynamicStatus?.label && (
                            <span
                              className={`eod-evt-status-pill is-${item.dynamicStatus.code.toLowerCase()}`}
                            >
                              {item.dynamicStatus.label}
                            </span>
                          )}
                        </div>
                      </div>
                    </td>

                    <td className="is-center">
                      <span className="eod-shift-pill">{item.shiftsCount} ca</span>
                    </td>

                    <td>
                      <div className="eod-fill-cell">
                        <div className="eod-fill-meta">
                          <span className="eod-fill-fraction">
                            {item.totalConfirmed}/{item.totalRequired}
                          </span>
                          <span
                            className={`eod-fill-pct ${
                              item.fillRate >= 100 ? 'is-full' : ''
                            }`}
                          >
                            {item.fillRate}%
                          </span>
                        </div>
                        <div className="eod-fill-track">
                          <div
                            className={`eod-fill-bar ${
                              item.fillRate >= 100
                                ? 'is-full'
                                : item.understaffedCount > 0
                                ? 'is-warn'
                                : 'is-partial'
                            }`}
                            style={{
                              width: `${Math.min(100, Math.max(item.fillRate > 0 ? 6 : 0, item.fillRate))}%`,
                            }}
                          />
                        </div>
                      </div>
                    </td>

                    <td className="eod-table-num">
                      {formatCurrencyVnd(item.estimatedBudget)}
                    </td>

                    <td className="eod-table-num is-success">
                      {formatCurrencyVnd(item.paidAmount)}
                    </td>

                    <td
                      className={`eod-table-num ${
                        item.remainingAmount > 0 ? 'is-warn' : 'is-muted'
                      }`}
                    >
                      {formatCurrencyVnd(item.remainingAmount)}
                    </td>

                    <td className="is-center" onClick={(e) => e.stopPropagation()}>
                      <button
                        type="button"
                        className="eod-btn-detail"
                        onClick={() => onSelectEvent?.(item.event)}
                      >
                        <span>Chi tiết</span>
                        <ArrowRight size={13} />
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {filteredAndSorted.length > PAGE_SIZE && (
        <div className="eod-table-pagination">
          <span className="eod-page-summary">
            Trang <strong>{safePage}</strong> / {totalPages}
          </span>
          <div className="eod-page-btns">
            <button
              type="button"
              className="eod-page-nav"
              disabled={safePage <= 1}
              onClick={() => setPage((p) => Math.max(1, p - 1))}
              aria-label="Trang trước"
            >
              <ChevronLeft size={14} />
            </button>
            <button
              type="button"
              className="eod-page-nav"
              disabled={safePage >= totalPages}
              onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
              aria-label="Trang sau"
            >
              <ChevronRight size={14} />
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
