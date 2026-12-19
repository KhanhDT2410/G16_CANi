import { useCallback, useEffect, useMemo, useState } from 'react';
import { adminSkillApi } from '../api/adminSkillApi';
import { showToast } from '../../../components/common/Toast';

export const VERIFICATION_STATUS_OPTIONS = [
  { value: 'ALL', label: 'Tất cả trạng thái' },
  { value: 'APPROVED', label: 'Đã duyệt' },
  { value: 'REJECTED', label: 'Từ chối' },
  { value: 'VERIFICATION_FAILED', label: 'Lỗi tạm thời' },
  { value: 'REVOKED', label: 'Đã thu hồi' },
];

export const VERIFICATION_STATUS_LABELS = {
  APPROVED: 'Đã duyệt',
  REJECTED: 'Từ chối',
  VERIFICATION_FAILED: 'Lỗi tạm thời',
  REVOKED: 'Đã thu hồi',
  NEEDS_MORE_INFO: 'Cần bổ sung',
  PENDING_REVIEW: 'Chờ kiểm tra',
};

export const useSkillVerificationAudit = () => {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [keyword, setKeyword] = useState('');
  const [selectedDetail, setSelectedDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [revoking, setRevoking] = useState(false);

  const fetchVerifications = useCallback(async (status = statusFilter) => {
    setLoading(true);
    try {
      const data = await adminSkillApi.getSkillVerifications(status);
      setItems(Array.isArray(data) ? data : []);
    } catch (err) {
      showToast(err.response?.data?.message || 'Không thể tải danh sách hồ sơ chứng chỉ AI.', 'error');
      setItems([]);
    } finally {
      setLoading(false);
    }
  }, [statusFilter]);

  useEffect(() => {
    fetchVerifications(statusFilter);
  }, [statusFilter, fetchVerifications]);

  const filteredItems = useMemo(() => {
    const q = keyword.trim().toLowerCase();
    if (!q) return items;
    return items.filter((item) => {
      const hay = [
        item.workerName,
        item.skillName,
        item.jobType,
        item.institution,
        item.certificateNumber,
        item.recipientName,
      ]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();
      return hay.includes(q);
    });
  }, [items, keyword]);

  const openDetail = async (id) => {
    setDetailLoading(true);
    try {
      const detail = await adminSkillApi.getSkillVerificationDetail(id);
      setSelectedDetail(detail);
    } catch (err) {
      showToast(err.response?.data?.message || 'Không thể tải chi tiết hồ sơ thẩm định.', 'error');
    } finally {
      setDetailLoading(false);
    }
  };

  const closeDetail = () => setSelectedDetail(null);

  const handleRevoke = async (id, reason) => {
    const trimmed = String(reason || '').trim();
    if (trimmed.length < 5) {
      showToast('Vui lòng nhập lý do thu hồi rõ ràng (tối thiểu 5 ký tự).', 'error');
      return false;
    }
    setRevoking(true);
    try {
      const updated = await adminSkillApi.revokeSkillVerification(id, trimmed);
      setSelectedDetail(updated);
      setItems((prev) => prev.map((it) => (it.id === id ? updated : it)));
      showToast('Đã thu hồi chứng nhận kỹ năng và khấu trừ SP_verify thành công.', 'success');
      return true;
    } catch (err) {
      showToast(err.response?.data?.message || 'Không thể thu hồi hồ sơ thẩm định.', 'error');
      return false;
    } finally {
      setRevoking(false);
    }
  };

  return {
    items: filteredItems,
    totalCount: items.length,
    loading,
    statusFilter,
    setStatusFilter,
    keyword,
    setKeyword,
    selectedDetail,
    detailLoading,
    revoking,
    openDetail,
    closeDetail,
    handleRevoke,
    refresh: () => fetchVerifications(statusFilter),
  };
};
