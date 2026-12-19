import { Activity, Calendar, CheckCircle2, Clock, Info } from 'lucide-react';
import { formatCurrencyVnd } from './overviewHelpers';

export default function OverviewBudgetSummary({
  totalEvents = 0,
  completedEventsCount = 0,
  draftEventsCount = 0,
  activeEventsCount = 0,
  confirmedPaidInRange = 0,
  windowLabel = '',
  pendingPaymentsCount = 0,
  onOpenActiveEvents,
  onOpenPayments,
}) {
  const eventBreakdownParts = [];
  if (completedEventsCount > 0) eventBreakdownParts.push(`${completedEventsCount} đã kết thúc`);
  if (draftEventsCount > 0) eventBreakdownParts.push(`${draftEventsCount} bản nháp`);

  const items = [
    {
      key: 'total-events',
      label: 'Tổng sự kiện',
      value: String(totalEvents),
      sub: eventBreakdownParts.length > 0 ? eventBreakdownParts.join(' • ') : 'Không gồm sự kiện đã hủy',
      icon: Calendar,
      tone: 'primary',
    },
    {
      key: 'active-events',
      label: 'Sự kiện đang hoạt động',
      value: String(activeEventsCount),
      sub: 'Đang tuyển, chờ hoặc đang diễn ra',
      icon: Activity,
      tone: 'cyan',
      onClick: onOpenActiveEvents,
    },
    {
      key: 'confirmed-paid',
      label: 'Đã xác nhận thanh toán',
      value: formatCurrencyVnd(confirmedPaidInRange),
      sub: windowLabel ? `Trong ${windowLabel.toLowerCase()}` : '',
      icon: CheckCircle2,
      tone: 'success',
    },
    {
      key: 'pending-payments',
      label: 'Khoản chờ thanh toán',
      value: String(pendingPaymentsCount),
      sub: pendingPaymentsCount > 0 ? 'Cần xử lý hoặc chờ nhân sự xác nhận' : 'Không còn khoản tồn đọng',
      icon: Clock,
      tone: pendingPaymentsCount > 0 ? 'warning' : 'neutral',
      onClick: onOpenPayments,
    },
  ];

  return (
    <div className="eod-budget-wrap">
      <div className="eod-finance-grid">
        {items.map((item) => {
          const Icon = item.icon;
          const isInteractive = Boolean(item.onClick);
          return (
            <div
              key={item.key}
              className={`eod-finance-card ${isInteractive ? 'is-interactive' : ''}`}
              role={isInteractive ? 'button' : undefined}
              tabIndex={isInteractive ? 0 : undefined}
              onClick={item.onClick}
              onKeyDown={
                isInteractive
                  ? (e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        item.onClick();
                      }
                    }
                  : undefined
              }
            >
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
