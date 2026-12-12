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
      label: 'Chi phí nhân sự dự kiến',
      value: formatCurrencyVnd(totalEstimatedBudget),
      sub: `${eventsCount} sự kiện đang hoạt động`,
      icon: Wallet,
      tone: 'primary',
    },
    {
      key: 'paid',
      label: 'Đã xác nhận thanh toán',
      value: formatCurrencyVnd(totalPaidAmount),
      sub: '',
      icon: CheckCircle2,
      tone: 'success',
    },
    {
      key: 'outstanding',
      label: 'Chi phí dự kiến còn lại',
      value: formatCurrencyVnd(totalRemainingAmount),
      sub: 'Chi phí dự kiến trừ số tiền đã trả',
      icon: Clock,
      tone: totalRemainingAmount > 0 ? 'warning' : 'neutral',
    },
    {
      key: 'fill',
      label: 'Vị trí đã có người',
      value: `${overallFillRate}%`,
      sub: `${totalConfirmed}/${totalRequired} vị trí cần tuyển`,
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
        <span>Ban tổ chức trả tiền trực tiếp cho nhân sự. CANi ghi nhận xác nhận của hai bên.</span>
      </p>
    </div>
  );
}
