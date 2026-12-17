import { useState, useEffect, useMemo } from 'react';
import { createPortal } from 'react-dom';
import { faqApi } from '../../faqs/api/faqApi';
import { FAQ_CATEGORY, FAQ_CATEGORY_CONFIG } from '../../faqs/types/faq.constants';
import './SupportChatFaqModal.css';

const DEFAULT_FALLBACK_FAQS = [
  {
    id: 'fb-1',
    category: 'ACCOUNT',
    question: 'Quy trình xác thực danh tính trên ứng dụng CANi diễn ra như thế nào?',
    answer: 'Chụp rõ hai mặt căn cước gắn chip và một ảnh chân dung của bạn. CANi đọc thông tin trên thẻ và so sánh khuôn mặt trong ảnh để xác minh danh tính. Quá trình này mất khoảng 1–3 phút.',
    summary: 'Hướng dẫn chụp ảnh CCCD gắn chip và quét khuôn mặt xác thực danh tính.',
  },
  {
    id: 'fb-2',
    category: 'SHIFT',
    question: 'Quy trình quét mã QR Điểm danh vào ca và Điểm danh kết ca tại sự kiện được thực hiện ra sao?',
    answer: 'Trước giờ bắt đầu ca làm 15-30 phút, nhân sự có mặt tại địa điểm tổ chức, mở ứng dụng CANi và quét mã QR do Quản lý sự kiện hiển thị. Khi kết thúc ca, nhân sự quét mã QR Điểm danh kết ca lần 2 để chốt giờ làm thực tế.',
    summary: 'Cách quét mã QR điểm danh đầu ca và chốt ca làm việc thực tế.',
  },
  {
    id: 'fb-3',
    category: 'PAYMENT',
    question: 'Phương thức thanh toán thù lao trực tiếp (không giữ cọc) trên CANi vận hành như thế nào?',
    answer: 'Sau khi ca làm việc kết thúc và hoàn tất Điểm danh kết ca, Ban tổ chức có thời hạn 48 giờ để thực hiện chuyển khoản thù lao trực tiếp vào số tài khoản ngân hàng của nhân sự và đính kèm ủy nhiệm chi.',
    summary: 'Quy định về kiểm tra và chuyển tiền công trong vòng 48 giờ.',
  },
  {
    id: 'fb-4',
    category: 'DISPUTE',
    question: 'Cần chuẩn bị những bằng chứng nào khi tạo khiếu nại tranh chấp thù lao hoặc giờ làm việc?',
    answer: 'Bạn cần cung cấp: 1) Ảnh chụp màn hình tin nhắn hoặc thỏa thuận với Quản lý sự kiện; 2) Biên bản xác nhận giờ làm thực tế tại sự kiện (nếu có); 3) Sao kê tài khoản ngân hàng thể hiện chưa nhận được tiền trong vòng 48 giờ.',
    summary: 'Hồ sơ minh chứng cần thiết khi kích hoạt giải quyết tranh chấp.',
  },
];

/**
 * Bảng chọn câu hỏi thường gặp FAQ tích hợp trong khung Chat hỗ trợ.
 * Luôn ghim cổng createPortal vào document.body để tránh lỗi layout flex / transform.
 * Tiêu chuẩn < 200 dòng theo AGENTS.md.
 */
const FAQ_PAGE_SIZE = 10;

export const SupportChatFaqModal = ({ isOpen, onClose, onSelectFaq }) => {
  const [faqs, setFaqs] = useState(DEFAULT_FALLBACK_FAQS);
  const [activeCategory, setActiveCategory] = useState('ALL');
  const [searchTerm, setSearchTerm] = useState('');
  const [currentPage, setCurrentPage] = useState(1);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    let isMounted = true;
    setLoading(true);

    faqApi.getPublicFaqs()
      .then((data) => {
        if (isMounted && Array.isArray(data) && data.length > 0) {
          setFaqs(data);
        }
      })
      .catch(() => {
        // Giữ fallback FAQs
      })
      .finally(() => {
        if (isMounted) setLoading(false);
      });

    return () => { isMounted = false; };
  }, [isOpen]);

  const filteredFaqs = useMemo(() => {
    return faqs.filter((f) => {
      if (activeCategory !== 'ALL' && f.category !== activeCategory) return false;
      if (searchTerm.trim()) {
        const term = searchTerm.toLowerCase();
        const qMatch = (f.question || f.q || '').toLowerCase().includes(term);
        const aMatch = (f.answer || f.a || '').toLowerCase().includes(term);
        if (!qMatch && !aMatch) return false;
      }
      return true;
    });
  }, [faqs, activeCategory, searchTerm]);

  useEffect(() => {
    setCurrentPage(1);
  }, [activeCategory, searchTerm, isOpen]);

  const totalPages = Math.max(1, Math.ceil(filteredFaqs.length / FAQ_PAGE_SIZE));
  const safePage = Math.min(currentPage, totalPages);
  const paginatedFaqs = useMemo(() => {
    const start = (safePage - 1) * FAQ_PAGE_SIZE;
    return filteredFaqs.slice(start, start + FAQ_PAGE_SIZE);
  }, [filteredFaqs, safePage]);

  if (!isOpen || typeof document === 'undefined') return null;

  const modalContent = (
    <div className="support-faq-modal-overlay" onClick={onClose}>
      <div className="support-faq-modal-panel animate-scale-in" onClick={(e) => e.stopPropagation()}>
        <div className="support-faq-modal-header">
          <div className="support-faq-modal-title">
            <span>Câu hỏi thường gặp</span>
          </div>
          <button type="button" className="support-faq-modal-close" onClick={onClose} aria-label="Đóng">
            ✕
          </button>
        </div>

        <div className="support-faq-search-wrap">
          <input
            type="text"
            className="support-faq-search-input"
            placeholder="Tìm nhanh câu hỏi trợ giúp..."
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
            autoFocus
          />
        </div>

        <div className="support-faq-category-pills">
          <button
            type="button"
            className={`support-faq-cat-btn ${activeCategory === 'ALL' ? 'active' : ''}`}
            onClick={() => setActiveCategory('ALL')}
          >
            Tất cả
          </button>
          {Object.keys(FAQ_CATEGORY).map((catKey) => (
            <button
              key={catKey}
              type="button"
              className={`support-faq-cat-btn ${activeCategory === catKey ? 'active' : ''}`}
              onClick={() => setActiveCategory(catKey)}
            >
              {FAQ_CATEGORY_CONFIG[catKey]?.label || catKey}
            </button>
          ))}
        </div>

        <div className="support-faq-items-list">
          {loading ? (
            <div className="support-faq-empty">Đang tải danh mục câu hỏi...</div>
          ) : filteredFaqs.length === 0 ? (
            <div className="support-faq-empty">Không tìm thấy câu hỏi phù hợp.</div>
          ) : (
            paginatedFaqs.map((item, idx) => (
              <div
                key={item.id || idx}
                className="support-faq-item-row"
                onClick={() => onSelectFaq(item)}
                role="button"
                tabIndex={0}
              >
                <div className="support-faq-item-q">{item.question || item.q}</div>
              </div>
            ))
          )}
        </div>

        {!loading && totalPages > 1 && (
          <div className="support-faq-pagination">
            <button
              type="button"
              className="support-faq-page-btn"
              onClick={() => setCurrentPage((p) => Math.max(1, p - 1))}
              disabled={safePage <= 1}
            >
              ‹ Trước
            </button>
            <span className="support-faq-page-info">
              Trang {safePage} / {totalPages}
            </span>
            <button
              type="button"
              className="support-faq-page-btn"
              onClick={() => setCurrentPage((p) => Math.min(totalPages, p + 1))}
              disabled={safePage >= totalPages}
            >
              Sau ›
            </button>
          </div>
        )}
      </div>
    </div>
  );

  return createPortal(modalContent, document.body);
};

export default SupportChatFaqModal;
