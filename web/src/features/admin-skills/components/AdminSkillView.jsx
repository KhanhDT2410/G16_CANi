import { useState } from 'react';
import { useAdminSkills } from '../hooks/useAdminSkills';
import { SkillTable } from './SkillTable';
import { SkillFormModal } from './SkillFormModal';
import { SkillVerificationAuditTab } from './SkillVerificationAuditTab';
import { DEFAULT_SKILL_CATEGORIES, getSkillCategoryLabel } from '../types/adminSkill.constants';
import './AdminSkills.css';

/**
 * Màn hình Quản trị Kỹ năng & Hậu kiểm Chứng chỉ AI (UC-47)
 */
export const AdminSkillView = () => {
  const [activeTab, setActiveTab] = useState('TAXONOMY');
  const {
    skills,
    categories,
    loading,
    page,
    totalPages,
    totalElements,
    filters,
    modalState,
    submitting,
    togglingId,
    openCreateModal,
    openEditModal,
    closeModal,
    handleSaveSkill,
    handleToggleStatus,
    handleFilterChange,
    handlePageChange,
  } = useAdminSkills();

  const allCategories = Array.from(
    new Set([...DEFAULT_SKILL_CATEGORIES, ...categories])
  ).filter(Boolean);

  const handleResetFilters = () => {
    handleFilterChange('keyword', '');
    handleFilterChange('category', 'ALL');
    handleFilterChange('isActive', 'ALL');
  };

  return (
    <div className="admin-skills-container">
      {/* Tabs & Header Action */}
      <div className="admin-skills-topbar">
        <div className="admin-skills-tabs" role="tablist">
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'TAXONOMY'}
            className={`admin-skills-tab-btn ${activeTab === 'TAXONOMY' ? 'is-active' : ''}`}
            onClick={() => setActiveTab('TAXONOMY')}
          >
            Danh mục kỹ năng
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'VERIFICATIONS'}
            className={`admin-skills-tab-btn ${activeTab === 'VERIFICATIONS' ? 'is-active' : ''}`}
            onClick={() => setActiveTab('VERIFICATIONS')}
          >
            Hồ sơ chứng chỉ AI
          </button>
        </div>

        {activeTab === 'TAXONOMY' && (
          <button
            type="button"
            className="admin-skills-btn-primary"
            onClick={openCreateModal}
          >
            Thêm kỹ năng mới
          </button>
        )}
      </div>

      {activeTab === 'VERIFICATIONS' ? (
        <SkillVerificationAuditTab />
      ) : (
        <>
          <div className="admin-skills-filter-bar">
            <input
              type="text"
              className="admin-skills-search-input"
              placeholder="Tìm theo tên kỹ năng hoặc mô tả..."
              value={filters.keyword}
              onChange={(e) => handleFilterChange('keyword', e.target.value)}
            />

            <select
              className="admin-skills-select"
              value={filters.category}
              onChange={(e) => handleFilterChange('category', e.target.value)}
            >
              <option value="ALL">Tất cả danh mục</option>
              {allCategories.map((cat) => (
                <option key={cat} value={cat}>
                  {getSkillCategoryLabel(cat)}
                </option>
              ))}
            </select>

            <select
              className="admin-skills-select"
              value={filters.isActive}
              onChange={(e) => handleFilterChange('isActive', e.target.value)}
            >
              <option value="ALL">Tất cả trạng thái</option>
              <option value="true">Đang hoạt động</option>
              <option value="false">Tạm ẩn</option>
            </select>

            <button
              type="button"
              className="admin-skills-btn-secondary"
              onClick={handleResetFilters}
            >
              Đặt lại
            </button>
          </div>

          <SkillTable
            skills={skills}
            loading={loading}
            onEdit={openEditModal}
            onToggleStatus={handleToggleStatus}
            togglingId={togglingId}
          />

          {totalPages > 1 && (
            <div className="admin-skills-pagination">
              <div>
                Trang <strong>{page + 1}</strong> / {totalPages} (Tổng số <strong>{totalElements}</strong> kỹ năng)
              </div>
              <div className="admin-skills-page-btns">
                <button
                  type="button"
                  className="admin-skills-page-btn"
                  disabled={page === 0 || loading}
                  onClick={() => handlePageChange(page - 1)}
                >
                  Trang trước
                </button>
                <button
                  type="button"
                  className="admin-skills-page-btn"
                  disabled={page >= totalPages - 1 || loading}
                  onClick={() => handlePageChange(page + 1)}
                >
                  Trang sau
                </button>
              </div>
            </div>
          )}

          <SkillFormModal
            isOpen={modalState.isOpen}
            mode={modalState.mode}
            initialData={modalState.initialData}
            categories={allCategories}
            onClose={closeModal}
            onSubmit={handleSaveSkill}
            submitting={submitting}
          />
        </>
      )}
    </div>
  );
};
