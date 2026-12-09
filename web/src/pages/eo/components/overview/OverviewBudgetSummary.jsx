import { CheckCircle2, Clock, Info, TrendingUp, Wallet } from 'lucide-react';
import { formatCurrencyVnd } from './overviewHelpers';

export default function OverviewBudgetSummary({ summary, eventsCount }) {
  const {
    totalEstimatedBudget = 0,
    totalPaidAmount = 0,
    totalRemainingAmount = 0,
    totalRequired = 0,
    totalConfirmed = 0,
    overallFillRate = 0,
  } = summary || {};

  const items = [
    {
      key: 'estimated',
      label: 'Dự toán ngân sách nhân sự',
      value: formatCurrencyVnd(totalEstimatedBudget),
      sub: `Tổng thù lao dự kiến của ${eventsCount} sự kiện`,
      icon: Wallet,
      tone: 'primary',
    },
    {
      key: 'paid',
      label: 'Đã xác nhận đã chi trả',
      value: formatCurrencyVnd(totalPaidAmount),
      sub: 'Khoản đã khai báo và xác nhận thanh toán',
      icon: CheckCircle2,
      tone: 'success',
    },
    {
      key: 'outstanding',
      label: 'Chờ khai báo / đối soát',
      value: formatCurrencyVnd(totalRemainingAmount),
      sub: 'Phần dự toán chưa hoàn tất quyết toán',
      icon: Clock,
      tone: totalRemainingAmount > 0 ? 'warning' : 'neutral',
    },
    {
      key: 'fill',
      label: 'Tỷ lệ lấp đầy trung bình',
      value: `${overallFillRate}%`,
      sub: `${totalConfirmed}/${totalRequired} vị trí đã xác nhận`,
      icon: TrendingUp,
      tone: 'cyan',
    },
  ];

  return (
    <div className="eod-budget-wrap">
      <div className="eod-finance-grid">
        {items.map((item) => {
          const Icon = item.icon;
          return (
            <div key={item.key} className="eod-finance-card">
              <div className="eod-finance-top">
                <span className="eod-finance-label">{item.label}</span>
                <span className={`eod-finance-icon is-${item.tone}`} aria-hidden="true">
                  <Icon size={15} />
                </span>
              </div>
              <div className={`eod-finance-value is-${item.tone}`}>{item.value}</div>
              <div className="eod-finance-sub">{item.sub}</div>
            </div>
          );
        })}
      </div>

      <p className="eod-payment-disclaimer">
        <Info size={14} aria-hidden="true" />
        <span>
          CANi ghi nhận khai báo thanh toán và trạng thái đối soát giữa Ban Tổ Chức với nhân sự; nền tảng không trực tiếp chuyển hộ tiền lương.
        </span>
      </p>
    </div>
  );
}
