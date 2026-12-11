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
      label: 'Dự toán nhân sự',
      value: formatCurrencyVnd(totalEstimatedBudget),
      sub: `${eventsCount} sự kiện đang hoạt động`,
      icon: Wallet,
      tone: 'primary',
    },
    {
      key: 'paid',
      label: 'Đã xác nhận trả',
      value: formatCurrencyVnd(totalPaidAmount),
      sub: '',
      icon: CheckCircle2,
      tone: 'success',
    },
    {
      key: 'outstanding',
      label: 'Chờ thanh toán',
      value: formatCurrencyVnd(totalRemainingAmount),
      sub: '',
      icon: Clock,
      tone: totalRemainingAmount > 0 ? 'warning' : 'neutral',
    },
    {
      key: 'fill',
      label: 'Tỷ lệ lấp đầy',
      value: `${overallFillRate}%`,
      sub: `${totalConfirmed}/${totalRequired} vị trí`,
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
              {item.sub && <div className="eod-finance-sub">{item.sub}</div>}
            </div>
          );
        })}
      </div>

      <p className="eod-payment-disclaimer">
        <Info size={14} aria-hidden="true" />
        <span>CANi chỉ ghi nhận xác nhận thanh toán giữa hai bên, không trực tiếp chuyển lương.</span>
      </p>
    </div>
  );
}
