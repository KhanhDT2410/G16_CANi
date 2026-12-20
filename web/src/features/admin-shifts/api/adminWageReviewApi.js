import { apiClient } from '../../../services/api';

const BASE = '/v1/admin/wage-reviews';

export const adminWageReviewApi = {
  getWageReviews: async ({ status, keyword, page = 0, size = 10 } = {}) => {
    const params = { page, size };
    if (status && status !== 'ALL') {
      params.status = status;
    }
    if (keyword && keyword.trim()) {
      params.keyword = keyword.trim();
    }
    const res = await apiClient.get(BASE, { params });
    return res.data?.data;
  },

  getPendingCount: async () => {
    const res = await apiClient.get(`${BASE}/pending-count`);
    return Number(res.data?.data?.pendingCount ?? 0);
  },

  getWageReviewDetails: async (shiftId) => {
    const res = await apiClient.get(`${BASE}/${shiftId}`);
    return res.data?.data;
  },

  approveWageReview: async (shiftId, { requestId, note }) => {
    const res = await apiClient.post(`${BASE}/${shiftId}/approve`, {
      requestId,
      note: note?.trim() || undefined,
    });
    return res.data?.data;
  },

  rejectWageReview: async (shiftId, { requestId, reason }) => {
    const res = await apiClient.post(`${BASE}/${shiftId}/reject`, {
      requestId,
      reason: reason?.trim(),
    });
    return res.data?.data;
  },
};
