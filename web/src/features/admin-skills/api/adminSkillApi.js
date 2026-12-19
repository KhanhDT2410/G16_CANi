import { apiClient } from '../../../services/api';

/**
 * Admin Skill API Service
 */
export const adminSkillApi = {
  /**
   * Lấy danh sách kỹ năng có tìm kiếm, lọc danh mục, trạng thái và phân trang
   */
  getSkills: async (params = {}) => {
    const response = await apiClient.get('/v1/admin/skills', { params });
    return response.data?.data;
  },

  /**
   * Lấy danh sách các nhóm danh mục hiện có
   */
  getCategories: async () => {
    const response = await apiClient.get('/v1/admin/skills/categories');
    return response.data?.data;
  },

  /**
   * Tạo kỹ năng mới
   */
  createSkill: async (payload) => {
    const response = await apiClient.post('/v1/admin/skills', payload);
    return response.data?.data;
  },

  /**
   * Cập nhật thông tin kỹ năng
   */
  updateSkill: async (id, payload) => {
    const response = await apiClient.put(`/v1/admin/skills/${id}`, payload);
    return response.data?.data;
  },

  /**
   * Bật / Tắt trạng thái hoạt động của kỹ năng
   */
  toggleStatus: async (id) => {
    const response = await apiClient.patch(`/v1/admin/skills/${id}/toggle-status`);
    return response.data?.data;
  },

  /**
   * Lấy toàn bộ lịch sử thẩm định chứng chỉ AI để Admin/CC hậu kiểm (UC-47)
   */
  getSkillVerifications: async (status = null) => {
    const params = status && status !== 'ALL' ? { status } : {};
    const response = await apiClient.get('/v1/workers/skills/admin/all', { params });
    return response.data?.data || [];
  },

  /**
   * Xem chi tiết một hồ sơ thẩm định chứng chỉ (kèm Signed URL tài liệu)
   */
  getSkillVerificationDetail: async (id) => {
    const response = await apiClient.get(`/v1/workers/skills/admin/${id}`);
    return response.data?.data;
  },

  /**
   * Thu hồi chứng nhận kỹ năng đã duyệt & khấu trừ SP_verify (BR-65, BR-68, BR-70)
   */
  revokeSkillVerification: async (id, reason) => {
    const response = await apiClient.post(`/v1/workers/skills/admin/${id}/revoke`, null, {
      params: { reason },
    });
    return response.data?.data;
  },
};
