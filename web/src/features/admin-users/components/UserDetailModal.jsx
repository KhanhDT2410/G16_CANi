import { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import { X } from 'lucide-react';
import { showToast } from '../../../components/common/Toast';
import { userManagementApi } from '../api/userManagementApi';
import {
  USER_ROLE_LABELS,
  USER_STATUS_LABELS,
  KYC_STATUS_LABELS,
  SKILL_STATUS_LABELS,
} from '../types/userManagement.constants';

const DetailItem = ({ label, value, color, badgeClass }) => (
  <div>
    <span className="detail-label">{label}:</span>{' '}
    {badgeClass ? (
      <span className={badgeClass}>{value}</span>
    ) : (
      <span className="detail-value" style={color ? { color } : undefined}>{value || '—'}</span>
    )}
  </div>
);

const UserDetailModal = ({ user, loading, onClose, onOpenStatusModal, onUserUpdated }) => {
  const [rsInput, setRsInput] = useState('');
  const [rsReason, setRsReason] = useState('');
  const [savingRs, setSavingRs] = useState(false);

  useEffect(() => {
    if (user?.workerProfile?.reliabilityScore != null) {
      setRsInput(String(user.workerProfile.reliabilityScore));
    } else {
      setRsInput('');
    }
    setRsReason('');
  }, [user?.userId, user?.workerProfile?.reliabilityScore]);

  const handleSaveRs = async () => {
    const parsed = Number(rsInput);
    if (!Number.isInteger(parsed) || parsed < 0 || parsed > 100) {
      showToast('Điểm uy tín (RS) phải là số nguyên từ 0 đến 100', 'warning');
      return;
    }
    setSavingRs(true);
    try {
      const updated = await userManagementApi.updateReliabilityScore(user.userId, {
        reliabilityScore: parsed,
        reason: rsReason.trim() || undefined,
      });
      showToast('Đã cập nhật điểm uy tín thành công', 'success');
      if (onUserUpdated) onUserUpdated(updated);
    } catch (err) {
      showToast(err?.message || 'Không thể cập nhật điểm uy tín', 'error');
    } finally {
      setSavingRs(false);
    }
  };
  useEffect(() => {
    if (!user && !loading) return;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleKeyDown);
    const originalOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    return () => {
      document.removeEventListener('keydown', handleKeyDown);
      document.body.style.overflow = originalOverflow;
    };
  }, [user, loading, onClose]);

  if (!user && !loading) return null;

  const roleInfo = user?.role ? (USER_ROLE_LABELS[user.role] || { label: user.role }) : null;
  const statusInfo = user?.status ? (USER_STATUS_LABELS[user.status] || { label: user.status }) : null;

  const modalNode = (
    <div className="user-modal-overlay" onClick={onClose} role="dialog" aria-modal="true">
      <div className="user-modal-box" onClick={(e) => e.stopPropagation()}>
        <div className="user-modal-header">
          <h3>Chi Tiết Tài Khoản Người Dùng</h3>
          <button type="button" className="btn-modal-close" onClick={onClose} aria-label="Đóng cửa sổ">
            <X size={16} />
          </button>
        </div>

        {loading ? (
          <div className="user-modal-body is-loading">
            <div className="cani-spinner user-modal-spinner" />
            <span>Đang tải thông tin chi tiết...</span>
          </div>
        ) : (
          <>
            <div className="user-modal-body">
              {/* Thông tin cơ bản */}
              <div className="user-detail-section">
                <div className="detail-section-title">
                  <h4>Thông Tin Cơ Bản</h4>
                </div>
                <div className="detail-grid">
                  <DetailItem label="Họ và tên" value={user.fullName} />
                  <DetailItem label="Email" value={user.email} />
                  <DetailItem label="Số điện thoại" value={user.phone} />
                  <DetailItem label="Vai trò" value={roleInfo?.label} badgeClass={roleInfo?.badgeClass} />
                  <DetailItem label="Trạng thái" value={statusInfo?.label} badgeClass={statusInfo?.badgeClass} />
                  <DetailItem label="Đã xác thực Email" value={user.emailVerified ? 'Đã xác thực' : 'Chưa xác thực'} />
                  <DetailItem label="Ngày tạo" value={user.createdAt ? new Date(user.createdAt).toLocaleString('vi-VN') : null} />
                  <DetailItem label="Đăng nhập gần nhất" value={user.lastLoginAt ? new Date(user.lastLoginAt).toLocaleString('vi-VN') : null} />
                </div>
              </div>

              {/* Hồ sơ Worker nếu có */}
              {user.workerProfile && (
                <div className="user-detail-section">
                  <div className="detail-section-title">
                    <h4>Hồ Sơ Nhân Sự</h4>
                    <span className="detail-section-subtitle">Thông tin chi tiết nhân sự</span>
                  </div>
                  <div className="detail-grid">
                    <DetailItem label="Số CCCD (đã che)" value={user.workerProfile.cccdNumber} />
                    <DetailItem
                      label="Trạng thái xác thực danh tính"
                      value={KYC_STATUS_LABELS[user.workerProfile.kycStatus]?.label || user.workerProfile.kycStatus}
                      badgeClass={KYC_STATUS_LABELS[user.workerProfile.kycStatus]?.badgeClass}
                    />
                    <DetailItem
                      label="Trạng thái kỹ năng"
                      value={SKILL_STATUS_LABELS[user.workerProfile.skillStatus]?.label || user.workerProfile.skillStatus || 'Chưa kê khai'}
                      badgeClass={SKILL_STATUS_LABELS[user.workerProfile.skillStatus]?.badgeClass || 'badge-status-pending'}
                    />
                    <DetailItem label="Điểm uy tín" value={`${user.workerProfile.reliabilityScore} / 100`} color="#15803d" />
                    <DetailItem label="Đánh giá trung bình" value={`${user.workerProfile.ratingAvg} (${user.workerProfile.ratingCount || 0} lượt)`} color="#b45309" />
                    <DetailItem label="Ca hoàn thành" value={`${user.workerProfile.totalShiftsCompleted} ca`} />
                    <DetailItem label="Hủy ca / Bỏ ca" value={`${user.workerProfile.totalCancellations} hủy / ${user.workerProfile.totalNoshows} bỏ`} color="#b91c1c" />
                  </div>
                </div>
              )}

              {/* Chỉnh điểm uy tín (RS) cho Nhân sự */}
              {user.workerProfile && (
                <div className="user-detail-section">
                  <div className="detail-section-title">
                    <h4>Điều Chỉnh Điểm Uy Tín (RS)</h4>
                    <span className="detail-section-subtitle">Giới hạn từ 0 đến 100 điểm</span>
                  </div>
                  <div style={{ display: 'flex', gap: '0.65rem', flexWrap: 'wrap', alignItems: 'center' }}>
                    <input
                      type="number"
                      min={0}
                      max={100}
                      value={rsInput}
                      onChange={(e) => setRsInput(e.target.value)}
                      placeholder="0 - 100"
                      style={{
                        width: 110,
                        padding: '0.45rem 0.65rem',
                        borderRadius: 8,
                        border: '1px solid #cbd5e1',
                        fontSize: '0.85rem',
                        fontWeight: 600,
                      }}
                    />
                    <input
                      type="text"
                      value={rsReason}
                      onChange={(e) => setRsReason(e.target.value)}
                      placeholder="Lý do điều chỉnh (tùy chọn)"
                      style={{
                        flex: 1,
                        minWidth: 180,
                        padding: '0.45rem 0.65rem',
                        borderRadius: 8,
                        border: '1px solid #cbd5e1',
                        fontSize: '0.85rem',
                      }}
                    />
                    <button
                      type="button"
                      className="btn-action-unlock btn-action-footer"
                      style={{ background: 'transparent' }}
                      disabled={savingRs}
                      onClick={handleSaveRs}
                    >
                      {savingRs ? 'Đang lưu...' : 'Lưu Điểm RS'}
                    </button>
                  </div>
                </div>
              )}

              {/* Hồ sơ Nhà tổ chức nếu có */}
              {user.eoProfile && (
                <div className="user-detail-section">
                  <div className="detail-section-title">
                    <h4>Hồ Sơ Ban Tổ Chức</h4>
                    <span className="detail-section-subtitle">Thông tin chi tiết đơn vị tổ chức</span>
                  </div>
                  <div className="detail-grid">
                    <DetailItem label="Tên đơn vị / Thương hiệu" value={user.eoProfile.companyName} />
                    <DetailItem label="Địa chỉ" value={user.eoProfile.address} />
                    <DetailItem
                      label="Trạng thái xác thực danh tính"
                      value={KYC_STATUS_LABELS[user.eoProfile.verificationStatus]?.label || user.eoProfile.verificationStatus || 'Chưa xác thực'}
                      badgeClass={KYC_STATUS_LABELS[user.eoProfile.verificationStatus]?.badgeClass || 'badge-status-pending'}
                    />
                    <DetailItem label="Đánh giá trung bình" value={`${user.eoProfile.ratingAvg} (${user.eoProfile.ratingCount || 0} lượt)`} color="#b45309" />
                    <DetailItem label="Sự kiện đã hoàn tất" value={`${user.eoProfile.totalEventsCompleted} sự kiện`} />
                  </div>
                </div>
              )}
            </div>

            {/* Modal Footer Actions */}
            <div className="user-modal-footer">
              <button
                type="button"
                className="btn-filter-reset"
                onClick={onClose}
              >
                Đóng
              </button>
              {user.status === 'LOCKED' ? (
                <button
                  type="button"
                  className="btn-action-unlock btn-action-footer"
                  onClick={() => {
                    onClose();
                    if (onOpenStatusModal) onOpenStatusModal(user);
                  }}
                >
                  Mở Khóa Tài Khoản
                </button>
              ) : (
                <button
                  type="button"
                  className="btn-action-lock btn-action-footer"
                  onClick={() => {
                    onClose();
                    if (onOpenStatusModal) onOpenStatusModal(user);
                  }}
                >
                  Khóa Tài Khoản
                </button>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  );

  return typeof document !== 'undefined' ? createPortal(modalNode, document.body) : modalNode;
};

export default UserDetailModal;
