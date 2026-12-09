import { AlertCircle, AlertTriangle, ArrowRight, Clock3, CreditCard } from 'lucide-react';

export default function EOOperationalAlerts({
  alerts = [],
  onSelectEvent,
  onNavigatePayments,
}) {
  if (!alerts || alerts.length === 0) return null;

  const renderIcon = (alert) => {
    if (alert.actionType === 'payments') return <CreditCard size={16} />;
    if (alert.id === 'starting-soon') return <Clock3 size={16} />;
    if (alert.severity === 'high') return <AlertTriangle size={16} />;
    return <AlertCircle size={16} />;
  };

  const handleAction = (alert) => {
    if (alert.actionType === 'payments') {
      onNavigatePayments?.();
      return;
    }
    if (alert.targetEvent) {
      onSelectEvent?.(alert.targetEvent);
    }
  };

  return (
    <section className="eod-alerts-panel" aria-label="Cảnh báo vận hành">
      <div className="eod-alerts-header">
        <div className="eod-alerts-title-wrap">
          <AlertTriangle size={16} className="eod-alerts-head-icon" aria-hidden="true" />
          <h2 className="eod-alerts-title">Cảnh báo cần xử lý</h2>
        </div>
        <span className="eod-alerts-count">{alerts.length} mục</span>
      </div>

      <div className="eod-alerts-list">
        {alerts.map((alert) => (
          <div key={alert.id} className={`eod-alert-row is-${alert.severity}`}>
            <div className="eod-alert-left">
              <span className={`eod-alert-badge is-${alert.severity}`} aria-hidden="true">
                {renderIcon(alert)}
              </span>
              <div className="eod-alert-copy">
                <div className="eod-alert-title-row">
                  <span className="eod-alert-row-title">{alert.title}</span>
                  <span className={`eod-severity-tag is-${alert.severity}`}>
                    {alert.severity === 'high' ? 'Ưu tiên cao' : 'Cần theo dõi'}
                  </span>
                </div>
                <p className="eod-alert-detail">{alert.detail}</p>
              </div>
            </div>

            <button
              type="button"
              className="eod-alert-action"
              onClick={() => handleAction(alert)}
            >
              <span>{alert.actionLabel}</span>
              <ArrowRight size={14} />
            </button>
          </div>
        ))}
      </div>
    </section>
  );
}
