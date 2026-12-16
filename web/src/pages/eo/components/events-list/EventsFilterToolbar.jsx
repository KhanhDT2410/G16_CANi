import { useState } from 'react';
import {
  Search,
  X,
  SlidersHorizontal,
  ArrowUpDown,
  RotateCcw,
  AlertTriangle,
} from 'lucide-react';

const STATUS_FILTER_OPTIONS = [
  { key: 'ALL', label: 'Tất cả' },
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
  const [showAdvanced, setShowAdvanced] = useState(false);

  const activeAdvancedCount = modeFilter !== 'ALL' ? 1 : 0;

  const hasAnyFilter =
    Boolean(searchQuery) ||
    statusFilter !== 'ALL' ||
    modeFilter !== 'ALL' ||
    understaffedOnly;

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

          <button type="button" className={`ev-adv-toggle-btn ${understaffedOnly ? 'is-active' : ''}`}
            aria-pressed={understaffedOnly} onClick={() => onUnderstaffedOnlyChange(!understaffedOnly)}>
            <AlertTriangle size={15} aria-hidden="true" />
            <span>Thiếu người sát giờ ({understaffedCount})</span>
          </button>

          <button
            type="button"
            className={`ev-adv-toggle-btn ${
              showAdvanced || activeAdvancedCount > 0 ? 'is-active' : ''
            }`}
            onClick={() => setShowAdvanced((prev) => !prev)}
            aria-expanded={showAdvanced}
          >
            <SlidersHorizontal size={15} />
            <span>Bộ lọc nâng cao</span>
            {activeAdvancedCount > 0 && (
              <span className="ev-adv-badge">{activeAdvancedCount}</span>
            )}
          </button>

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
        </div>
      </div>

      {showAdvanced && (
        <div className="ev-advanced-drawer">
          <div className="ev-adv-group">
            <span className="ev-adv-label">Chế độ tuyển dụng</span>
            <div className="ev-adv-segmented" role="group" aria-label="Chế độ tuyển dụng">
              {[
                { key: 'ALL', label: 'Tất cả' },
                { key: 'MATCHING', label: 'Điều phối tự động' },
                { key: 'INVITE', label: 'Mời trực tiếp' },
              ].map((opt) => (
                <button
                  key={opt.key}
                  type="button"
                  className={`ev-adv-seg-btn ${modeFilter === opt.key ? 'is-active' : ''}`}
                  onClick={() => onModeFilterChange(opt.key)}
                >
                  {opt.label}
                </button>
              ))}
            </div>
          </div>

          {hasAnyFilter && (
            <button
              type="button"
              className="ev-adv-reset-btn"
              onClick={onResetFilters}
            >
              <RotateCcw size={13} />
              <span>Đặt lại bộ lọc</span>
            </button>
          )}
        </div>
      )}

      <div className="ev-status-pills" role="tablist" aria-label="Lọc theo trạng thái">
        {STATUS_FILTER_OPTIONS.map((opt) => {
          const count = statusCounts[opt.key] ?? 0;
          const isActive = statusFilter === opt.key;
          return (
            <button
              key={opt.key}
              type="button"
              role="tab"
              aria-selected={isActive}
              className={`ev-status-pill ${isActive ? 'is-active' : ''}`}
              onClick={() => onStatusChange(opt.key)}
            >
              <span>{opt.label}</span>
              <span className="ev-status-pill-count">{count}</span>
            </button>
          );
        })}
      </div>
    </div>
  );
}
