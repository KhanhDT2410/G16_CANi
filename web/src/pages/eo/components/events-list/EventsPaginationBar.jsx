import { ChevronLeft, ChevronRight } from 'lucide-react';

export default function EventsPaginationBar({
  currentPage,
  totalPages,
  pageSize,
  totalItems,
  onPageChange,
}) {
  if (totalItems === 0) return null;

  const startItem = (currentPage - 1) * pageSize + 1;
  const endItem = Math.min(currentPage * pageSize, totalItems);

  return (
    <div className="ev-pagination-bar">
      <div className="ev-pagination-info">
        Hiển thị <strong>{startItem}–{endItem}</strong> trong tổng số{' '}
        <strong>{totalItems}</strong> sự kiện
      </div>

      <div className="ev-pagination-controls">
        <button
          type="button"
          className="ev-page-btn"
          disabled={currentPage <= 1}
          onClick={() => onPageChange(Math.max(1, currentPage - 1))}
        >
          <ChevronLeft size={15} />
          <span>Trước</span>
        </button>

        {Array.from({ length: totalPages }, (_, idx) => idx + 1).map((pageNum) => (
          <button
            key={pageNum}
            type="button"
            className={`ev-page-num ${currentPage === pageNum ? 'is-active' : ''}`}
            onClick={() => onPageChange(pageNum)}
          >
            {pageNum}
          </button>
        ))}

        <button
          type="button"
          className="ev-page-btn"
          disabled={currentPage >= totalPages}
          onClick={() => onPageChange(Math.min(totalPages, currentPage + 1))}
        >
          <span>Sau</span>
          <ChevronRight size={15} />
        </button>
      </div>
    </div>
  );
}
