import { useState, useCallback, useEffect, useRef } from 'react';
import { disputeApi } from '../api/disputeApi';
import { showToast } from '../../../components/common/Toast';

const SILENT_ERROR_TOAST_COOLDOWN_MS = 30000;

export const useDisputes = (initialTab = 'queue') => {
  const [activeTab, setActiveTab] = useState(initialTab);
  const [queue, setQueue] = useState([]);
  const [myQueue, setMyQueue] = useState([]);
  const [resolvedQueue, setResolvedQueue] = useState([]);
  const [ccStaff, setCcStaff] = useState([]);
  const [myDisputes, setMyDisputes] = useState([]);
  const [selectedDispute, setSelectedDispute] = useState(null);
  const [loading, setLoading] = useState(false);
  const [detailLoading, setDetailLoading] = useState(false);
  const [listError, setListError] = useState(null);

  const inFlightRef = useRef({
    queue: false,
    myQueue: false,
    resolved: false,
    myDisputes: false,
  });
  const silentFailuresRef = useRef(0);
  const lastSilentToastAtRef = useRef(0);

  const notifyLoadError = useCallback((err, fallbackMsg, silent) => {
    const msg = err?.response?.data?.message || err?.userMessage || fallbackMsg;
    if (!silent) {
      showToast(msg, 'warning');
      return;
    }
    silentFailuresRef.current += 1;
    const now = Date.now();
    if (
      silentFailuresRef.current >= 2 &&
      now - lastSilentToastAtRef.current >= SILENT_ERROR_TOAST_COOLDOWN_MS
    ) {
      lastSilentToastAtRef.current = now;
      showToast(msg, 'warning');
    }
  }, []);

  // Helper dùng chung cho các luồng tải danh sách: chống chồng request & bảo toàn state khi silent poll lỗi
  const runListFetch = useCallback(
    async ({ key, fetcher, setter, fallbackMsg, silent = false, toggleLoading = true }) => {
      if (inFlightRef.current[key]) return;
      inFlightRef.current[key] = true;
      if (!silent && toggleLoading) setLoading(true);
      try {
        const data = await fetcher();
        silentFailuresRef.current = 0;
        setListError(null);
        setter(data || []);
      } catch (err) {
        const errMsg = err?.response?.data?.message || err?.userMessage || fallbackMsg;
        if (!silent) setListError(errMsg);
        notifyLoadError(err, fallbackMsg, silent);
        if (!silent) {
          setter((prev) => (prev.length > 0 ? prev : []));
        }
      } finally {
        inFlightRef.current[key] = false;
        if (!silent && toggleLoading) setLoading(false);
      }
    },
    [notifyLoadError]
  );

  // Tải hàng đợi tranh chấp chưa xử lý (dành cho Admin/CSKH)
  const loadQueue = useCallback(
    ({ silent = false } = {}) =>
      runListFetch({
        key: 'queue',
        fetcher: disputeApi.getDisputeQueue,
        setter: setQueue,
        fallbackMsg: 'Không thể tải hàng đợi tranh chấp từ máy chủ',
        silent,
      }),
    [runListFetch]
  );

  // Tải hàng đợi tranh chấp được giao riêng cho CSKH hiện tại (UC-109)
  const loadMyQueue = useCallback(
    ({ silent = false } = {}) =>
      runListFetch({
        key: 'myQueue',
        fetcher: disputeApi.getMyDisputeQueue,
        setter: setMyQueue,
        fallbackMsg: 'Không thể tải hàng đợi tranh chấp được giao',
        silent,
      }),
    [runListFetch]
  );

  // Tải danh sách tranh chấp đã giải quyết xong
  const loadResolvedQueue = useCallback(
    ({ silent = false } = {}) =>
      runListFetch({
        key: 'resolved',
        fetcher: disputeApi.getResolvedDisputes,
        setter: setResolvedQueue,
        fallbackMsg: 'Không thể tải danh sách tranh chấp đã giải quyết',
        silent,
        toggleLoading: false,
      }),
    [runListFetch]
  );

  // Danh sách nhân sự CC để chuyển đơn (UC-99)
  const loadCcStaff = useCallback(async () => {
    try {
      const data = await disputeApi.getCustomerCareStaff();
      setCcStaff(data || []);
    } catch {
      setCcStaff([]);
    }
  }, []);

  // Tải lịch sử tranh chấp của tài khoản hiện tại (Worker / Event Organizer)
  const loadMyDisputes = useCallback(
    ({ silent = false } = {}) =>
      runListFetch({
        key: 'myDisputes',
        fetcher: disputeApi.getMyDisputes,
        setter: setMyDisputes,
        fallbackMsg: 'Không thể tải lịch sử tranh chấp cá nhân',
        silent,
      }),
    [runListFetch]
  );

  // Lấy chi tiết một tranh chấp theo ID
  const loadDisputeDetail = useCallback(async (id) => {
    setDetailLoading(true);
    try {
      const detail = await disputeApi.getDisputeDetail(id);
      setSelectedDispute(detail);
      return detail;
    } catch (err) {
      const msg = err.response?.data?.message || `Không tìm thấy tranh chấp với mã: ${id}`;
      showToast(msg, 'error');
      return null;
    } finally {
      setDetailLoading(false);
    }
  }, []);

  // UC-96: Nộp tranh chấp mới
  const createDispute = async (payload) => {
    try {
      const result = await disputeApi.createDispute(payload);
      showToast('Đã nộp đơn tranh chấp thành công đến bộ phận CSKH', 'success');
      await loadMyDisputes();
      // Chỉ tải hàng đợi nếu là Arbitrator (Admin / Customer Care) để tránh lỗi 403 cho EO / Worker
      if (initialTab === 'queue' || activeTab === 'queue') {
        loadQueue();
      }
      return result;
    } catch (err) {
      const msg = err.response?.data?.message || 'Lỗi khi gửi đơn tranh chấp';
      showToast(msg, 'error');
      throw err;
    }
  };

  // UC-98: Bổ sung bằng chứng
  const addEvidence = async (disputeId, payload) => {
    try {
      const updated = await disputeApi.addEvidence(disputeId, payload);
      showToast('Đã lưu bằng chứng mới thành công', 'success');
      setSelectedDispute(updated);
      loadDisputeDetail(disputeId);
      loadMyDisputes({ silent: true });
      return updated;
    } catch (err) {
      const msg = err.response?.data?.message || 'Không thể tải lên bằng chứng';
      showToast(msg, 'error');
      throw err;
    }
  };

  // UC-99: Phân công hoặc tự nhận xử lý (targetCcUserId = null → tự nhận)
  // Phân công hoặc tự nhận xử lý tranh chấp
  const assignDispute = async (disputeId, targetCcUserId = null) => {
    try {
      const updated = await disputeApi.assignDispute(disputeId, targetCcUserId);
      showToast(
        targetCcUserId
          ? 'Đã chuyển tranh chấp cho nhân sự phụ trách'
          : 'Đã tiếp nhận phân công xử lý tranh chấp',
        'success'
      );
      setSelectedDispute(updated);
      loadQueue();
      loadMyQueue();
      return updated;
    } catch (err) {
      const msg = err.response?.data?.message || 'Lỗi khi phân công tranh chấp';
      showToast(msg, 'error');
      throw err;
    }
  };

  // UC-100 (CC) / UC-102 (Admin): Ban hành phán quyết
  // Ra quyết định xử lý tranh chấp (CC cấp 1 hoặc Admin quyết định cuối)
  const issueDecision = async (disputeId, payload) => {
    try {
      const updated = await disputeApi.issueDecision(disputeId, payload);
      showToast('Đã ghi nhận và ban hành quyết định giải quyết tranh chấp', 'success');
      setSelectedDispute(updated);
      loadQueue();
      loadMyQueue();
      loadResolvedQueue();
      loadMyDisputes();
      return updated;
    } catch (err) {
      const msg = err.response?.data?.message || 'Không thể ban hành quyết định';
      showToast(msg, 'error');
      throw err;
    }
  };

  // UC-101: Kháng nghị lên Ban Quản trị viên
  const escalateDispute = async (disputeId, payload) => {
    try {
      const updated = await disputeApi.escalateDispute(disputeId, payload);
      showToast('Đã chuyển kháng nghị lên Quản trị viên thẩm định', 'success');
      setSelectedDispute(updated);
      loadQueue();
      loadMyDisputes();
      return updated;
    } catch (err) {
      const msg = err.response?.data?.message || 'Lỗi khi gửi kháng nghị';
      showToast(msg, 'error');
      throw err;
    }
  };

  useEffect(() => {
    if (activeTab === 'queue') {
      loadQueue();
      loadResolvedQueue();
    } else if (activeTab === 'my-queue') {
      loadMyQueue();
    } else if (activeTab === 'my') {
      loadMyDisputes();
    }
  }, [activeTab, loadQueue, loadMyQueue, loadResolvedQueue, loadMyDisputes]);

  return {
    activeTab,
    setActiveTab,
    queue,
    myQueue,
    resolvedQueue,
    ccStaff,
    myDisputes,
    selectedDispute,
    setSelectedDispute,
    loading,
    detailLoading,
    listError,
    loadQueue,
    loadMyQueue,
    loadResolvedQueue,
    loadCcStaff,
    loadMyDisputes,
    loadDisputeDetail,
    createDispute,
    addEvidence,
    assignDispute,
    issueDecision,
    escalateDispute,
  };
};
