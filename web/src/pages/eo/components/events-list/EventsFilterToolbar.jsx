import {
  Search,
  X,
  Filter,
  SlidersHorizontal,
  ArrowUpDown,
  RotateCcw,
  AlertTriangle,
} from 'lucide-react';

const STATUS_FILTER_OPTIONS = [
  { key: 'ALL', label: 'Tất cả trạng thái' },
  { key: 'IN_PROGRESS', label: 'Đang diễn ra' },
  { key: 'RECRUITING', label: 'Đang tìm nhân sự' },
  { key: 'READY', label: 'Đủ nhân sự' },
  { key: 'DRAFT', label: 'Bản nháp' },
  { key: 'COMPLETED', label: 'Đã kết thúc' },
];

export default function EventsFilterToolbar({
  searchQuery,
  onSearchChange,
  statusFilter,
  onStatusChange,
  sortBy,
  onSortChange,
  statusCounts,
  modeFilter,
  onModeFilterChange,
  understaffedOnly,
  understaffedCount,
  onUnderstaffedOnlyChange,
  onResetFilters,
  resultCount,
}) {
  const hasAnyFilter =
    Boolean(searchQuery) ||
    statusFilter !== 'ALL' ||
    modeFilter !== 'ALL' ||
    understaffedOnly;

  const showUnderstaffedBtn = understaffedCount > 0 || understaffedOnly;

  return (
    <div className="ev-toolbar-shell">
      <div className="ev-toolbar-top">
        <div className="ev-toolbar-heading">
          <h2 className="ev-toolbar-title">Danh sách sự kiện</h2>
          <span className="ev-toolbar-count">{resultCount} kết quả</span>
        </div>

        <div className="ev-toolbar-controls">
          <div className="ev-search-box">
            <Search size={15} className="ev-search-icon" aria-hidden="true" />
            <input
              type="text"
              className="ev-search-input"
              aria-label="Tìm kiếm sự kiện"
              placeholder="Tên, mã hoặc địa điểm"
              value={searchQuery}
              onChange={(e) => onSearchChange(e.target.value)}
            />
            {searchQuery && (
              <button
                type="button"
                className="ev-search-clear"
                onClick={() => onSearchChange('')}
                aria-label="Xóa từ khóa tìm kiếm"
              >
                <X size={14} />
              </button>
            )}
          </div>

          <div className="ev-sort-wrap">
            <Filter size={14} className="ev-sort-icon" aria-hidden="true" />
            <select
              className={`ev-sort-select ${statusFilter !== 'ALL' ? 'is-filtered' : ''}`}
              aria-label="Lọc theo trạng thái sự kiện"
              value={statusFilter}
              onChange={(e) => onStatusChange(e.target.value)}
            >
              {STATUS_FILTER_OPTIONS.map((opt) => (
                <option key={opt.key} value={opt.key}>
                  {`${opt.label} (${statusCounts[opt.key] ?? 0})`}
                </option>
              ))}
            </select>
          </div>

          <div className="ev-sort-wrap">
            <SlidersHorizontal size={14} className="ev-sort-icon" aria-hidden="true" />
            <select
              className={`ev-sort-select ${modeFilter !== 'ALL' ? 'is-filtered' : ''}`}
              aria-label="Lọc theo hình thức tuyển dụng"
              value={modeFilter}
              onChange={(e) => onModeFilterChange(e.target.value)}
            >
              <option value="ALL">Hình thức: Tất cả</option>
              <option value="MATCHING">Điều phối tự động</option>
              <option value="INVITE">Mời trực tiếp</option>
            </select>
          </div>

          {showUnderstaffedBtn && (
            <button
              type="button"
              className={`ev-understaffed-btn ${understaffedOnly ? 'is-active' : ''}`}
              aria-pressed={understaffedOnly}
              onClick={() => onUnderstaffedOnlyChange(!understaffedOnly)}
            >
              <AlertTriangle size={14} aria-hidden="true" />
              <span>Thiếu người ({understaffedCount})</span>
            </button>
          )}

          <div className="ev-sort-wrap">
            <ArrowUpDown size={14} className="ev-sort-icon" aria-hidden="true" />
            <select
              className="ev-sort-select"
              aria-label="Sắp xếp danh sách sự kiện"
              value={sortBy}
              onChange={(e) => onSortChange(e.target.value)}
            >
              <option value="NEWEST">Mới nhất</option>
              <option value="UPCOMING">Sắp diễn ra</option>
              <option value="OLDEST">Cũ nhất</option>
              <option value="WORKERS">Nhiều nhân sự nhất</option>
              <option value="NAME">Tên A–Z</option>
            </select>
          </div>

          {hasAnyFilter && (
            <button
              type="button"
              className="ev-adv-reset-btn"
              onClick={onResetFilters}
              title="Đặt lại bộ lọc"
            >
              <RotateCcw size={13} />
              <span>Đặt lại</span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
