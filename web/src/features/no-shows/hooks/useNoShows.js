import { useState, useEffect, useCallback } from 'react';
import { noShowApi } from '../api/noShowApi';
import { showToast } from '../../../components/common/Toast';

export const useNoShows = () => {
  const [items, setItems] = useState([]);
  const [candidates, setCandidates] = useState([]);
  const [stats, setStats] = useState(null);
  const [totalElements, setTotalElements] = useState(0);
  const [currentPage, setCurrentPage] = useState(0);
  const [pageSize] = useState(15);
  const [keyword, setKeyword] = useState('');
  const [statusFilter, setStatusFilter] = useState('RECORDED'); // 'RECORDED' | 'CONFIRMED'

  const [selectedItem, setSelectedItem] = useState(null);
  const [preselectedAssignmentId, setPreselectedAssignmentId] = useState('');
  const [detailModalOpen, setDetailModalOpen] = useState(false);
  const [manualModalOpen, setManualModalOpen] = useState(false);

  const [loading, setLoading] = useState(true);
  const [scanning, setScanning] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  // Tải số liệu thống kê tổng hợp No-show
  const fetchStats = useCallback(async () => {
    try {
      const data = await noShowApi.getStats();
      setStats(data);
    } catch (err) {
      console.error('Lỗi khi tải thống kê No-show:', err);
    }
  }, []);

  // Tải danh sách phân công chưa điểm danh để chọn đánh dấu No-show
  const fetchCandidates = useCallback(async () => {
    try {
      const list = await noShowApi.getCandidates(keyword || undefined);
      setCandidates(list || []);
    } catch (err) {
      console.error('Lỗi khi tải danh sách phân công chưa điểm danh:', err);
    }
  }, [keyword]);

  const fetchItems = useCallback(async () => {
    try {
      setLoading(true);
      const data = await noShowApi.getNoShows({
        keyword: keyword || undefined,
        page: currentPage,
        size: pageSize,
      });
      setItems(data?.content || []);
      setTotalElements(data?.totalElements || 0);
    } catch (err) {
      const msg = err.response?.data?.message || 'Không thể tải danh sách vắng mặt không báo trước từ máy chủ';
      showToast(msg, 'error');
    } finally {
      setLoading(false);
    }
  }, [keyword, currentPage, pageSize]);

  useEffect(() => {
    fetchItems();
    fetchStats();
    fetchCandidates();
  }, [fetchItems, fetchStats, fetchCandidates]);

  const handleOpenDetail = (item) => {
    setSelectedItem(item);
    setDetailModalOpen(true);
  };

  const handleCloseDetail = () => {
    setSelectedItem(null);
    setDetailModalOpen(false);
  };

  const handleOpenManualModal = (assignmentId = '') => {
    setPreselectedAssignmentId(assignmentId);
    setManualModalOpen(true);
  };

  // Đánh dấu No-show thủ công cho một phân công ca làm việc
  const handleManualMark = async (assignmentId, { notes }) => {
    try {
      setSubmitting(true);
      await noShowApi.markNoShow(assignmentId, { notes });
      showToast('Đã xác nhận vắng mặt không báo trước thành công!', 'success');
      setManualModalOpen(false);
      setPreselectedAssignmentId('');
      fetchItems();
      fetchStats();
      fetchCandidates();
    } catch (err) {
      const msg = err.response?.data?.message || 'Không thể đánh dấu vắng mặt không báo trước cho ca này';
      showToast(msg, 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const handleUpdateRecord = async (noShowId, payload) => {
    try {
      setSubmitting(true);
      const updated = await noShowApi.updateNoShow(noShowId, payload);
      setSelectedItem(updated);
      showToast(
        payload.triggerReplacement
          ? 'Đã kích hoạt điều phối nhân sự thay thế khẩn cấp!'
          : 'Đã cập nhật hồ sơ vắng mặt thành công!',
        'success'
      );
      fetchItems();
      return updated;
    } catch (err) {
      const msg = err.response?.data?.message || 'Không thể cập nhật hồ sơ vắng mặt';
      showToast(msg, 'error');
      return null;
    } finally {
      setSubmitting(false);
    }
  };

  // Kích hoạt quét No-show tự động trên toàn hệ thống
  const handleTriggerScan = async () => {
    try {
      setScanning(true);
      const result = await noShowApi.triggerScan();
      showToast(result?.message || 'Đã hoàn tất quét vắng mặt không báo trước toàn hệ thống!', 'success');
      fetchItems();
      fetchStats();
      fetchCandidates();
    } catch (err) {
      const msg = err.response?.data?.message || 'Lỗi khi kích hoạt tiến trình quét vắng mặt không báo trước';
      showToast(msg, 'error');
    } finally {
      setScanning(false);
    }
  };

  return {
    items,
    candidates,
    stats,
    totalElements,
    currentPage,
    setCurrentPage,
    keyword,
    setKeyword,
    statusFilter,
    setStatusFilter,
    selectedItem,
    preselectedAssignmentId,
    detailModalOpen,
    manualModalOpen,
    setManualModalOpen,
    loading,
    scanning,
    submitting,
    handleOpenDetail,
    handleCloseDetail,
    handleOpenManualModal,
    handleManualMark,
    handleUpdateRecord,
    handleTriggerScan,
    refresh: () => {
      fetchItems();
      fetchStats();
      fetchCandidates();
    },
  };
};
