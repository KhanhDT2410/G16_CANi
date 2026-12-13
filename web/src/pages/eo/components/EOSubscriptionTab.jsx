import React from 'react';
import { useSubscription } from '../hooks/useSubscription';
import PayOSQrModal from './PayOSQrModal';
import './EOSubscriptionTab.css';

const formatCurrency = (val) => new Intl.NumberFormat('vi-VN').format(val || 0);

const formatDate = (dateStr) => {
  if (!dateStr) return '—';
  try {
    return new Date(dateStr).toLocaleString('vi-VN', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    });
  } catch {
    return dateStr;
  }
};

function getRecruitmentModeLabel(isActive, planType) {
  if (!isActive) return 'Mời trực tiếp';
  switch (planType) {
    case 'ENTERPRISE':
      return 'Ưu tiên & hỗ trợ khẩn cấp';
    case 'MATCHING_PLUS':
      return 'Tìm tự động (Tiêu chuẩn)';
    case 'FREE_TRIAL':
      return 'Tìm tự động (Dùng thử)';
    default:
      return 'Mời trực tiếp';
  }
}

function getHeroStatusMeta(currentSubscription, isCurrentActive) {
  if (isCurrentActive) {
    return {
      variant: 'status-active',
      label: `Đang hoạt động: ${currentSubscription.planName}`,
    };
  }
  if (currentSubscription?.subscriptionId && currentSubscription.remainingEvents === 0) {
    return {
      variant: 'status-consumed',
      label: 'Đã hết lượt đăng tuyển',
    };
  }
  if (currentSubscription?.subscriptionId && currentSubscription.isExpired) {
    return {
      variant: 'status-expired',
      label: 'Gói dịch vụ đã hết hạn',
    };
  }
  return {
    variant: 'status-none',
    label: 'Chưa có gói dịch vụ',
  };
}

function getPlanTierMeta(plan) {
  if (plan.planType === 'MATCHING_PLUS') {
    return {
      cardClass: 'tier-featured',
      badgeText: 'Khuyên dùng',
      badgeClass: 'badge-featured',
    };
  }
  if (plan.planType === 'ENTERPRISE') {
    return {
      cardClass: 'tier-enterprise',
      badgeText: 'Quy mô lớn',
      badgeClass: 'badge-enterprise',
    };
  }
  if (plan.price === 0 || plan.planType === 'FREE_TRIAL') {
    return {
      cardClass: 'tier-free',
      badgeText: 'Miễn phí',
      badgeClass: 'badge-free',
    };
  }
  return {
    cardClass: '',
    badgeText: null,
    badgeClass: '',
  };
}

export default function EOSubscriptionTab({
  ekycStatus = null,
  onRequireEkyc = null,
  onGoToEkyc = null,
}) {
  const {
    plans,
    currentSubscription,
    history,
    loading,
    purchasingPlan,
    activeSubTab,
    setActiveSubTab,
    payOSModalData,
    setPayOSModalData,
    handlePurchasePayOS,
    handleConfirmPayOS,
  } = useSubscription();

  const isEkycApproved = ekycStatus === 'APPROVED';
  const showEkycWarning = ekycStatus !== null && !isEkycApproved;

  const handlePlanAction = (plan) => {
    if (!isEkycApproved) {
      if (typeof onRequireEkyc === 'function') {
        onRequireEkyc();
      } else if (typeof onGoToEkyc === 'function') {
        onGoToEkyc();
      }
      return;
    }
    handlePurchasePayOS(plan);
  };

  const isCurrentActive = Boolean(
    currentSubscription?.subscriptionId &&
      currentSubscription.status === 'ACTIVE' &&
      currentSubscription.remainingEvents > 0
  );

  const statusMeta = getHeroStatusMeta(currentSubscription, isCurrentActive);
  const recruitmentLabel = getRecruitmentModeLabel(isCurrentActive, currentSubscription?.planType);
  const expiryValue =
    currentSubscription?.expiresAt || currentSubscription?.endDate
      ? formatDate(currentSubscription.expiresAt || currentSubscription.endDate)
      : 'Theo số lượng sự kiện';

  const activeHistoryCount = history.filter((item) => item.status === 'ACTIVE').length;
  const totalPaidAmount = history.reduce(
    (sum, item) => sum + Number(item.price ?? item.amountPaid ?? 0),
    0
  );

  return (
    <div className="eo-subscription-container">
      {/* 1. HERO BANNER (Dark stage + 3D VIP pass artwork) */}
      <section className="sub-hero-banner" aria-label="Thông tin gói dịch vụ sự kiện">
        <div className="sub-hero-overlay" />

        <div className="sub-hero-content">
          <div className="sub-hero-top">
            <div className="sub-hero-heading">
              <span className="sub-hero-eyebrow">GÓI DỊCH VỤ SỰ KIỆN</span>
              <h2>
                {isCurrentActive
                  ? `Đang sử dụng ${currentSubscription.planName}`
                  : 'Chọn gói phù hợp cho tổ chức của bạn'}
              </h2>
              <p className="sub-hero-subtitle">
                {isCurrentActive
                  ? 'Tài khoản đã bật tính năng tự động tìm và đề xuất nhân sự gần địa điểm sự kiện.'
                  : 'Quản lý sự kiện, tuyển dụng nhân sự và điều phối ca làm hiệu quả trên CANi.'}
              </p>
            </div>

            <div className="sub-hero-status-wrap">
              <span className={`sub-hero-status-pill ${statusMeta.variant}`}>
                {isCurrentActive && <span className="status-pulse-dot" />}
                {statusMeta.label}
              </span>
            </div>
          </div>

          <div className="sub-hero-metrics">
            <div className="sub-hero-metric">
              <div className="sub-hero-metric-text">
                <span className={`sub-hero-metric-value ${isCurrentActive ? 'is-active' : ''}`}>
                  {currentSubscription?.remainingEvents ?? 0}
                </span>
                <span className="sub-hero-metric-label">Sự kiện còn lại</span>
              </div>
            </div>

            <div className="sub-hero-metric">
              <div className="sub-hero-metric-text">
                <span className="sub-hero-metric-value">{recruitmentLabel}</span>
                <span className="sub-hero-metric-label">Chế độ tuyển dụng</span>
              </div>
            </div>

            <div className="sub-hero-metric">
              <div className="sub-hero-metric-text">
                <span className="sub-hero-metric-value">{expiryValue}</span>
                <span className="sub-hero-metric-label">
                  {currentSubscription?.subscriptionId
                    ? `Giới hạn sử dụng • Mã ${currentSubscription.subscriptionId.substring(0, 8)}`
                    : 'Giới hạn sử dụng'}
                </span>
              </div>
            </div>
          </div>
        </div>
      </section>

      {showEkycWarning && (
        <div className="eo-ekyc-warning-banner" style={{ marginBottom: '1rem' }}>
          <div className="warning-banner-left">
            <div>
              <strong>Chưa xác thực danh tính</strong>
              <p>
                {ekycStatus === 'PENDING_REVIEW'
                  ? 'Vui lòng xác thực lại CCCD & khuôn mặt để đăng ký hoặc thanh toán gói dịch vụ.'
                  : 'Hoàn tất xác thực danh tính (CCCD & khuôn mặt) để đăng ký và thanh toán gói dịch vụ.'}
              </p>
            </div>
          </div>
          <button
            type="button"
            className="btn-verify-ekyc-now"
            onClick={() => (onGoToEkyc || onRequireEkyc)?.()}
          >
            {ekycStatus === 'PENDING_REVIEW' ? 'Xác thực lại →' : 'Xác thực ngay →'}
          </button>
        </div>
      )}

      {/* 2. SUB-NAVIGATION TABS */}
      <div className="sub-tabs-bar" role="tablist" aria-label="Điều hướng gói dịch vụ">
        <button
          type="button"
          role="tab"
          aria-selected={activeSubTab === 'plans'}
          className={`sub-tab-btn ${activeSubTab === 'plans' ? 'active' : ''}`}
          onClick={() => setActiveSubTab('plans')}
        >
          Danh mục gói dịch vụ
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={activeSubTab === 'history'}
          className={`sub-tab-btn ${activeSubTab === 'history' ? 'active' : ''}`}
          onClick={() => setActiveSubTab('history')}
        >
          <span>Lịch sử giao dịch</span>
          <span className="sub-tab-count">{history.length}</span>
        </button>
      </div>

      {/* 3. SUB-TAB: PLANS & PURCHASE */}
      {activeSubTab === 'plans' && (
        <section className="sub-plans-section" aria-label="Danh sách gói dịch vụ">
          {loading ? (
            <div className="sub-loading-state">
              <div className="sub-loading-spinner" />
              <span>Đang tải các gói dịch vụ...</span>
            </div>
          ) : plans.length === 0 ? (
            <div className="sub-loading-state">
              <span>Hiện chưa có gói dịch vụ nào đang mở bán. Vui lòng liên hệ bộ phận hỗ trợ.</span>
            </div>
          ) : (
            <div className="sub-pricing-grid">
              {plans.map((plan) => {
                const tier = getPlanTierMeta(plan);
                const isFree = plan.price === 0 || plan.planType === 'FREE_TRIAL';
                const isActiveThisPlan =
                  isCurrentActive &&
                  (currentSubscription?.planId && plan.planId
                    ? currentSubscription.planId === plan.planId
                    : currentSubscription?.planName
                    ? currentSubscription.planName === plan.name
                    : currentSubscription?.planType === plan.planType);
                const maxEvents = plan.maxEvents || plan.eventQuota || 1;
                const pricePerEvent =
                  !isFree && maxEvents > 1 ? Math.round(Number(plan.price) / maxEvents) : null;

                return (
                  <article
                    key={plan.planId || plan.name || plan.planType}
                    className={`pricing-card ${tier.cardClass} ${isActiveThisPlan ? 'is-current-plan' : ''}`}
                  >
                    <div className="pricing-top-badges">
                      {tier.badgeText && (
                        <span className={`pricing-badge ${tier.badgeClass}`}>
                          {tier.badgeText}
                        </span>
                      )}
                      {isActiveThisPlan && (
                        <span className="pricing-current-tag">Đang sử dụng</span>
                      )}
                    </div>

                    <div className="pricing-header">
                      <h3 className="pricing-title">{plan.name}</h3>
                      <p className="pricing-desc">{plan.description}</p>
                    </div>

                    <div className="pricing-cost">
                      <div className="pricing-cost-main">
                        <span className="cost-amount">{formatCurrency(plan.price)}</span>
                        <span className="cost-currency">đ</span>
                        <span className="cost-period">/ {maxEvents} sự kiện</span>
                      </div>
                      {pricePerEvent !== null && (
                        <span className="pricing-unit-hint">
                          Chỉ khoảng {formatCurrency(pricePerEvent)} đ / sự kiện
                        </span>
                      )}
                    </div>

                    <ul className="pricing-features">
                      {(plan.features || []).map((feat, idx) => (
                        <li key={idx}>
                          <span>• {feat}</span>
                        </li>
                      ))}
                    </ul>

                    <div className="pricing-actions">
                      {isFree ? (
                        currentSubscription?.planType === 'FREE_TRIAL' ? (
                          <div className="pricing-disabled-note">
                            {currentSubscription.remainingEvents > 0
                              ? 'Đang kích hoạt gói dùng thử'
                              : 'Đã sử dụng hết lượt trải nghiệm'}
                          </div>
                        ) : currentSubscription?.subscriptionId ? (
                          <div className="pricing-disabled-note">
                            Đang sử dụng gói trả phí
                          </div>
                        ) : (
                          <button
                            type="button"
                            className="sub-cta-btn cta-free"
                            disabled={purchasingPlan !== null}
                            onClick={() => handlePlanAction(plan)}
                          >
                            {!isEkycApproved
                              ? 'Xác thực danh tính để dùng thử'
                              : purchasingPlan === (plan.planId || plan.planType)
                              ? 'Đang kích hoạt...'
                              : 'Dùng thử miễn phí (0 đ)'}
                          </button>
                        )
                      ) : (
                        <button
                          type="button"
                          className={`sub-cta-btn ${
                            plan.planType === 'MATCHING_PLUS'
                              ? 'cta-featured'
                              : plan.planType === 'ENTERPRISE'
                              ? 'cta-enterprise'
                              : 'cta-primary'
                          }`}
                          disabled={purchasingPlan !== null}
                          onClick={() => handlePlanAction(plan)}
                        >
                          {!isEkycApproved
                            ? 'Xác thực danh tính để mua gói'
                            : purchasingPlan === (plan.planId || plan.planType)
                            ? 'Đang mở cổng thanh toán...'
                            : isActiveThisPlan
                            ? 'Mua thêm lượt qua VietQR'
                            : 'Thanh toán qua VietQR'}
                        </button>
                      )}
                    </div>
                  </article>
                );
              })}
            </div>
          )}
        </section>
      )}

      {/* 4. SUB-TAB: TRANSACTION HISTORY */}
      {activeSubTab === 'history' && (
        <section className="sub-history-section" aria-label="Lịch sử giao dịch gói dịch vụ">
          {history.length > 0 && (
            <div className="sub-history-summary">
              <div className="history-stat-box">
                <span className="history-stat-label">Tổng giao dịch</span>
                <strong className="history-stat-value">{history.length}</strong>
              </div>
              <div className="history-stat-box">
                <span className="history-stat-label">Gói đang hiệu lực</span>
                <strong className="history-stat-value is-emerald">{activeHistoryCount}</strong>
              </div>
              <div className="history-stat-box">
                <span className="history-stat-label">Tổng chi phí đã thanh toán</span>
                <strong className="history-stat-value">{formatCurrency(totalPaidAmount)} đ</strong>
              </div>
            </div>
          )}

          <div className="sub-history-container">
            {history.length === 0 ? (
              <div className="empty-history">
                <h3>Chưa có giao dịch mua gói nào</h3>
                <p>Hãy chọn một gói dịch vụ phù hợp để mở khóa tính năng tìm nhân sự tự động.</p>
                <button
                  type="button"
                  className="sub-cta-btn cta-featured empty-history-cta"
                  onClick={() => setActiveSubTab('plans')}
                >
                  Khám phá các gói dịch vụ
                </button>
              </div>
            ) : (
              <table className="sub-table">
                <thead>
                  <tr>
                    <th>Mã giao dịch</th>
                    <th>Gói dịch vụ</th>
                    <th>Số tiền</th>
                    <th>Cổng thanh toán</th>
                    <th>Số sự kiện</th>
                    <th>Thời gian mua</th>
                    <th>Trạng thái</th>
                  </tr>
                </thead>
                <tbody>
                  {history.map((item, idx) => (
                    <tr key={item.subscriptionId || idx}>
                      <td className="txn-ref-cell">
                        {item.transactionRef ||
                          (item.subscriptionId ? item.subscriptionId.substring(0, 8) : 'GÓI-CANI')}
                      </td>
                      <td>
                        <strong className="txn-plan-name">{item.planName}</strong>
                        <div className="txn-plan-type">
                          {{
                            INVITE_ONLY: 'Gói mời trực tiếp',
                            MATCHING_PLUS: 'Gói tìm nhân sự tự động',
                            ENTERPRISE: 'Gói doanh nghiệp',
                            FREE_TRIAL: 'Gói dùng thử',
                          }[item.planType] || 'Gói dịch vụ'}
                        </div>
                      </td>
                      <td className="txn-amount-cell">
                        {formatCurrency(item.price ?? item.amountPaid ?? 0)} đ
                      </td>
                      <td>
                        <span className="txn-gateway-pill">PayOS VietQR</span>
                      </td>
                      <td>
                        <span
                          className={`txn-quota-text ${
                            item.remainingEvents > 0 ? 'has-quota' : 'no-quota'
                          }`}
                        >
                          {item.remainingEvents} / {item.maxEvents || item.eventsQuota || 1} còn lại
                        </span>
                      </td>
                      <td className="txn-date-cell">
                        {formatDate(item.createdAt || item.startsAt || item.startDate)}
                      </td>
                      <td>
                        <span
                          className={`sub-status-pill ${
                            item.status === 'ACTIVE'
                              ? 'status-active'
                              : item.status === 'CONSUMED'
                              ? 'status-consumed'
                              : 'status-none'
                          }`}
                        >
                          {item.status === 'ACTIVE'
                            ? 'Đang hoạt động'
                            : item.status === 'CONSUMED'
                            ? 'Đã dùng hết'
                            : item.status === 'EXPIRED'
                            ? 'Hết hạn'
                            : item.status === 'PENDING'
                            ? 'Chờ thanh toán'
                            : item.status === 'CANCELLED'
                            ? 'Đã hủy'
                            : 'Không xác định'}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        </section>
      )}

      {/* MODAL VIETQR PAYOS TỰ ĐỘNG KHỚP TIỀN MBBANK */}
      <PayOSQrModal
        isOpen={Boolean(payOSModalData)}
        onClose={() => setPayOSModalData(null)}
        data={payOSModalData}
        onConfirm={handleConfirmPayOS}
      />
    </div>
  );
}
