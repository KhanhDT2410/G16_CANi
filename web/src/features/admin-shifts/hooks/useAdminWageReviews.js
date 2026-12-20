import { useCallback, useEffect, useState } from 'react';
import { adminWageReviewApi } from '../api/adminWageReviewApi';
import { showToast } from '../../../components/common/Toast';

export function useAdminWageReviews({ enabled = true } = {}) {
  const [reviews, setReviews] = useState([]);
  const [pendingCount, setPendingCount] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [statusFilter, setStatusFilter] = useState('PENDING');
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const [selectedReview, setSelectedReview] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [actionLoading, setActionLoading] = useState(false);

  const fetchPendingCount = useCallback(async () => {
    try {
      const count = await adminWageReviewApi.getPendingCount();
      setPendingCount(count);
    } catch {
      // silent
    }
  }, []);

  const fetchReviews = useCallback(async () => {
    if (!enabled) return;
    setLoading(true);
    setError(null);
    try {
      const data = await adminWageReviewApi.getWageReviews({
        status: statusFilter,
        keyword,
        page,
        size: 10,
      });
      setReviews(data?.content || []);
      setTotalPages(data?.totalPages || 0);
      setTotalElements(data?.totalElements || 0);
    } catch (err) {
      setError(err?.response?.data?.message || err?.message || 'Không thể tải danh sách kiểm duyệt lương.');
    } finally {
      setLoading(false);
    }
  }, [enabled, statusFilter, keyword, page]);

  useEffect(() => {
    fetchPendingCount();
  }, [fetchPendingCount]);

  useEffect(() => {
    fetchReviews();
  }, [fetchReviews]);

  useEffect(() => {
    const onDomainEvent = () => {
      fetchPendingCount();
      if (enabled) fetchReviews();
    };
    window.addEventListener('cani_domain_event', onDomainEvent);
    return () => window.removeEventListener('cani_domain_event', onDomainEvent);
  }, [enabled, fetchPendingCount, fetchReviews]);

  const openDetailModal = useCallback(async (shiftId) => {
    setDetailLoading(true);
    setSelectedReview({ shiftId });
    try {
      const detail = await adminWageReviewApi.getWageReviewDetails(shiftId);
      setSelectedReview(detail);
    } catch (err) {
      showToast(err?.response?.data?.message || err?.message || 'Không thể tải chi tiết yêu cầu.', 'error');
      setSelectedReview(null);
    } finally {
      setDetailLoading(false);
    }
  }, []);

  const closeDetailModal = useCallback(() => {
    if (!actionLoading) {
      setSelectedReview(null);
    }
  }, [actionLoading]);

  const handleApprove = useCallback(
    async (shiftId, requestId, note) => {
      setActionLoading(true);
      try {
        const updated = await adminWageReviewApi.approveWageReview(shiftId, { requestId, note });
        setSelectedReview(updated);
        showToast('Đã phê duyệt mức lương ca làm việc.', 'success');
        await Promise.all([fetchReviews(), fetchPendingCount()]);
        return true;
      } catch (err) {
        const msg = err?.response?.data?.message || err?.message || 'Không thể phê duyệt yêu cầu.';
        showToast(msg, 'error');
        await Promise.all([fetchReviews(), fetchPendingCount()]);
        if (err?.response?.status === 409) {
          openDetailModal(shiftId);
        }
        return false;
      } finally {
        setActionLoading(false);
      }
    },
    [fetchReviews, fetchPendingCount, openDetailModal]
  );

  const handleReject = useCallback(
    async (shiftId, requestId, reason) => {
      setActionLoading(true);
      try {
        const updated = await adminWageReviewApi.rejectWageReview(shiftId, { requestId, reason });
        setSelectedReview(updated);
        showToast('Đã từ chối yêu cầu kiểm duyệt mức lương.', 'success');
        await Promise.all([fetchReviews(), fetchPendingCount()]);
        return true;
      } catch (err) {
        const msg = err?.response?.data?.message || err?.message || 'Không thể từ chối yêu cầu.';
        showToast(msg, 'error');
        await Promise.all([fetchReviews(), fetchPendingCount()]);
        if (err?.response?.status === 409) {
          openDetailModal(shiftId);
        }
        return false;
      } finally {
        setActionLoading(false);
      }
    },
    [fetchReviews, fetchPendingCount, openDetailModal]
  );

  return {
    reviews,
    pendingCount,
    loading,
    error,
    statusFilter,
    setStatusFilter: (val) => {
      setStatusFilter(val);
      setPage(0);
    },
    keyword,
    setKeyword: (val) => {
      setKeyword(val);
      setPage(0);
    },
    page,
    setPage,
    totalPages,
    totalElements,
    selectedReview,
    detailLoading,
    actionLoading,
    fetchReviews,
    openDetailModal,
    closeDetailModal,
    handleApprove,
    handleReject,
  };
}
