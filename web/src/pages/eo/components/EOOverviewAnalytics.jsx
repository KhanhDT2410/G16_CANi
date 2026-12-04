import { useMemo } from 'react';
import { resolveEventEstimatedCost } from '../utils/eventHelpers';
import './EODashboard.css';

/**
 * EOOverviewAnalytics
 * Trung Tâm Báo Cáo Hiệu Quả Vận Hành & Ngân Sách Nhân Sự Sự Kiện (Executive Operations & Staffing Analytics)
 */
export default function EOOverviewAnalytics({ events = [], onSelectEvent }) {
  // 1. Lọc danh sách sự kiện chưa hủy
  const activeEvents = useMemo(() => {
    return (events || [])
      .filter((e) => e && e.status !== 'CANCELLED')
      .sort((a, b) => new Date(b.createdAt || b.eventDate || 0) - new Date(a.createdAt || a.eventDate || 0));
  }, [events]);

  // Format tiền tệ VNĐ
  const formatCurrency = (val) => new Intl.NumberFormat('vi-VN').format(Math.round(val || 0));

  // Format tiền tệ rút gọn cho trục biểu đồ (ví dụ: 15.5 Tr, 5 Tr)
  const formatShortCurrency = (val) => {
    if (!val || val === 0) return '0 đ';
    if (val >= 1000000) {
      const millions = val / 1000000;
      return `${millions % 1 === 0 ? millions : millions.toFixed(1)} Tr`;
    }
    if (val >= 1000) {
      return `${Math.round(val / 1000)}k`;
    }
    return `${val} đ`;
  };

  // 2. Tính toán ngân sách chi tiết dựa trên dữ liệu thật của từng sự kiện
  const eventsFinancialData = useMemo(() => {
    return activeEvents.map((evt) => {
      const shifts = evt.shifts || [];
      const totalReq = Number(evt.totalRequiredWorkers) || 0;
      const totalConf = Number(evt.totalConfirmedWorkers) || 0;
      const estimatedBudget = resolveEventEstimatedCost(evt);
      const paidAmount = evt.totalPaid ? Number(evt.totalPaid) : 0;
      const remainingAmount = Math.max(0, estimatedBudget - paidAmount);
      const fillRate = totalReq > 0 ? Math.round((totalConf / totalReq) * 100) : 0;

      return {
        event: evt,
        eventId: evt.eventId,
        name: evt.name || 'Sự kiện không tên',
        eventDate: evt.eventDate,
        venueAddress: evt.venueAddress,
        shiftsCount: evt.totalShifts ?? shifts.length,
        totalRequired: totalReq,
        totalConfirmed: totalConf,
        fillRate,
        estimatedBudget,
        paidAmount,
        remainingAmount,
      };
    });
  }, [activeEvents]);

  // 3. Tổng hợp toàn bộ chỉ số ngân sách nhân sự thực tế
  const totalSummary = useMemo(() => {
    const totalEstimatedBudget = eventsFinancialData.reduce((sum, item) => sum + item.estimatedBudget, 0);
    const totalPaidAmount = eventsFinancialData.reduce((sum, item) => sum + item.paidAmount, 0);
    const totalRemainingAmount = Math.max(0, totalEstimatedBudget - totalPaidAmount);
    const totalRequired = eventsFinancialData.reduce((sum, item) => sum + item.totalRequired, 0);
    const totalConfirmed = eventsFinancialData.reduce((sum, item) => sum + item.totalConfirmed, 0);
    const overallFillRate = totalRequired > 0 ? Math.round((totalConfirmed / totalRequired) * 100) : 0;

    return {
      totalEstimatedBudget,
      totalPaidAmount,
      totalRemainingAmount,
      totalRequired,
      totalConfirmed,
      overallFillRate,
    };
  }, [eventsFinancialData]);

  // 4. Cơ cấu chi phí nhân sự theo chuyên môn (Role Cost Allocation)
  const roleCostBreakdown = useMemo(() => {
    const map = {};
    activeEvents.forEach((evt) => {
      (evt.shifts || []).forEach((sh) => {
        if (sh.status === 'CANCELLED') return;
        const role = sh.jobType || 'Nhân sự tổng hợp';
        const req = Number(sh.requiredWorkers) || 0;
        const cost = Number(sh.totalCost);
        if (sh.totalCost == null || !Number.isFinite(cost)) return;

        if (!map[role]) {
          map[role] = { role, totalCost: 0, totalWorkers: 0 };
        }
        map[role].totalCost += cost;
        map[role].totalWorkers += req;
      });
    });

    const list = Object.values(map);
    if (list.length === 0) {
      return [];
    }

    const totalCalculatedCost = list.reduce((sum, item) => sum + item.totalCost, 0) || 1;
    const colors = ['#5B86E5', '#36D1DC', '#2857B8', '#10B981', '#0284C7', '#64748B'];

    return list.map((item, idx) => ({
      ...item,
      color: colors[idx % colors.length],
      percent: Math.round((item.totalCost / totalCalculatedCost) * 100),
    }));
  }, [activeEvents]);

  // 5. Tính toán trần trục Y cho Biểu đồ Cột Đứng
  const chartMax = useMemo(() => {
    const maxValue = eventsFinancialData.reduce(
      (max, item) => Math.max(max, item.estimatedBudget, item.paidAmount),
      0
    );
    if (!maxValue) return 0;
    const step = 10 ** Math.floor(Math.log10(maxValue)) / 2;
    return Math.ceil(maxValue / step) * step;
  }, [eventsFinancialData]);

  // Các mốc vạch trục Y: 100%, 75%, 50%, 25%, 0%
  const yAxisTicks = useMemo(() => {
    return [
      { percent: 100, val: chartMax },
      { percent: 75, val: chartMax * 0.75 },
      { percent: 50, val: chartMax * 0.5 },
      { percent: 25, val: chartMax * 0.25 },
      { percent: 0, val: 0 },
    ];
  }, [chartMax]);

  if (!activeEvents || activeEvents.length === 0 || eventsFinancialData.length === 0) {
    return (
      <div className="eod-empty-card animate-fade-in-up">
        <h4>Chưa Có Dữ Liệu Vận Hành &amp; Ngân Sách</h4>
        <p>
          Khi bạn tạo và xuất bản các sự kiện, hệ thống sẽ tự động tổng hợp chi phí nhân sự, tiến độ tuyển dụng và cơ cấu vị trí việc làm tại đây.
        </p>
      </div>
    );
  }

  return (
    <section aria-labelledby="eo-analytics-title" className="eod-analytics-section">
      <div className="eod-section-header">
        <h2 id="eo-analytics-title" className="eod-section-title">
          <span className="eod-section-accent" aria-hidden="true" />
          <span>Tình hình ngân sách &amp; chi trả</span>
        </h2>
      </div>

      {/* KHỐI 1: DẢI 4 CHỈ SỐ TÀI CHÍNH & LẤP ĐẦY THỰC TẾ */}
      <div className="eod-finance-grid">
        <div className="eod-finance-card">
          <span className="eod-finance-label">Dự Toán Ngân Sách</span>
          <span className="eod-finance-value">{formatCurrency(totalSummary.totalEstimatedBudget)} đ</span>
          <span className="eod-finance-sub">Quỹ lương dự kiến cho {activeEvents.length} sự kiện</span>
        </div>

        <div className="eod-finance-card">
          <span className="eod-finance-label">Đã Quyết Toán Chi Trả</span>
          <span className="eod-finance-value is-success">{formatCurrency(totalSummary.totalPaidAmount)} đ</span>
          <span className="eod-finance-sub">Tiền công đã thanh toán cho nhân sự</span>
        </div>

        <div className="eod-finance-card">
          <span className="eod-finance-label">Dự toán còn lại</span>
          <span className={`eod-finance-value ${totalSummary.totalRemainingAmount > 0 ? 'is-warning' : ''}`}>
            {formatCurrency(totalSummary.totalRemainingAmount)} đ
          </span>
          <span className="eod-finance-sub">Dự toán trừ tiền đã quyết toán</span>
        </div>

        <div className="eod-finance-card">
          <span className="eod-finance-label">Tỷ Lệ Lấp Đầy TB</span>
          <span className="eod-finance-value is-primary">{totalSummary.overallFillRate}%</span>
          <span className="eod-finance-sub">
            {totalSummary.totalConfirmed}/{totalSummary.totalRequired} nhân sự đã chốt
          </span>
        </div>
      </div>

      {/* KHỐI 2: BIỂU ĐỒ CỘT ĐỨNG & CƠ CẤU CHI PHÍ THEO VAI TRÒ */}
      <div className="eod-charts-grid">
        {/* CỘT TRÁI: BIỂU ĐỒ HÌNH CỘT ĐỨNG SO SÁNH DỰ TOÁN VS THỰC CHI */}
        <div className="eod-panel-card">
          <div className="eod-panel-head">
            <div>
              <h4 className="eod-panel-title">Biểu Đồ Ngân Sách &amp; Chi Trả Nhân Sự</h4>
              <p className="eod-panel-sub">Cột 1: Dự toán quỹ lương &bull; Cột 2: Đã quyết toán chi trả</p>
            </div>

            <div className="eod-chart-legend">
              <span className="eod-legend-item">
                <span className="eod-legend-dot is-budget" />
                <span>Dự toán</span>
              </span>
              <span className="eod-legend-item">
                <span className="eod-legend-dot is-paid" />
                <span>Đã chi trả</span>
              </span>
            </div>
          </div>

          {chartMax > 0 ? (
            <div className="eod-chart-canvas">
              <div className="eod-chart-gridlines">
                {yAxisTicks.map((tick, tIdx) => (
                  <div
                    key={tIdx}
                    className={`eod-chart-gridline ${tick.percent === 0 ? 'is-zero' : ''}`}
                    style={{ top: `${100 - tick.percent}%` }}
                  >
                    <span className="eod-chart-y-label">{formatShortCurrency(tick.val)}</span>
                  </div>
                ))}
              </div>

              <div className="eod-chart-bars-wrap">
                {eventsFinancialData.slice(0, 4).map((item) => {
                  const budgetHeightPercent = (item.estimatedBudget / chartMax) * 100;
                  const paidHeightPercent = (item.paidAmount / chartMax) * 100;

                  return (
                    <div key={item.eventId} className="eod-chart-group">
                      <div className="eod-chart-bars-pair">
                        <div
                          className="eod-bar-budget"
                          style={{ height: `${budgetHeightPercent}%` }}
                          title={`Dự toán: ${formatCurrency(item.estimatedBudget)} đ`}
                        />
                        <div
                          className="eod-bar-paid"
                          style={{ height: `${paidHeightPercent}%` }}
                          title={`Đã chi trả: ${formatCurrency(item.paidAmount)} đ`}
                        />
                      </div>

                      <div className="eod-chart-x-axis">
                        <span className="eod-chart-x-name" title={item.name}>
                          {item.name}
                        </span>
                        <span className={`eod-chart-x-badge ${item.fillRate >= 100 ? 'is-full' : 'is-partial'}`}>
                          {item.totalConfirmed}/{item.totalRequired} NS ({item.fillRate}%)
                        </span>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          ) : (
            <p className="eo-analytics-empty">Chưa có chi phí dự toán hoặc khoản chi trả.</p>
          )}
        </div>

        {/* CỘT PHẢI: Cơ Cấu Chi Phí Lương Theo Vị Trí Chuyên Môn */}
        <div className="eod-panel-card">
          <div className="eod-panel-head">
            <div>
              <h4 className="eod-panel-title">Cơ Cấu Chi Phí Lương Theo Vị Trí</h4>
              <p className="eod-panel-sub">Phân bổ quỹ lương theo từng nhóm chuyên môn ca làm</p>
            </div>
            <span className="eod-role-count-pill">{roleCostBreakdown.length} vị trí</span>
          </div>

          <div className="eod-role-list">
            {roleCostBreakdown.length === 0 ? (
              <p className="eo-analytics-empty">Chưa có dữ liệu phân bổ chi phí theo vị trí.</p>
            ) : (
              roleCostBreakdown.map((item, idx) => (
                <div key={idx} className="eod-role-item">
                  <div className="eod-role-row">
                    <span className="eod-role-name">
                      {item.role} <span className="eod-role-workers">({item.totalWorkers} người)</span>
                    </span>
                    <span className="eod-role-cost">
                      {formatCurrency(item.totalCost)} đ{' '}
                      <span className="eod-role-percent">({item.percent}%)</span>
                    </span>
                  </div>
                  <div className="eod-role-track">
                    <div
                      className="eod-role-fill"
                      style={{
                        width: `${Math.min(100, Math.max(6, item.percent))}%`,
                        backgroundColor: item.color || '#5B86E5',
                      }}
                    />
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      </div>

      {/* KHỐI 3: BẢNG QUY MÔ & TIẾN ĐỘ NGÂN SÁCH CÁC SỰ KIỆN ĐANG QUẢN LÝ */}
      <div className="eod-panel-card">
        <div className="eod-panel-head">
          <div>
            <h4 className="eod-panel-title">Quy Mô &amp; Tiến Độ Ngân Sách Các Sự Kiện Đang Quản Lý</h4>
            <p className="eod-panel-sub">
              Đối chiếu số ca, tiến độ lấp đầy nhân sự, dự toán quỹ lương và số tiền đã chi trả từng sự kiện
            </p>
          </div>
          <span style={{ fontSize: '0.78rem', color: '#64748b' }}>
            Hiển thị <strong>{eventsFinancialData.length}</strong> sự kiện
          </span>
        </div>

        <div className="eod-table-wrap">
          <table className="eod-table">
            <thead>
              <tr>
                <th>Tên Sự Kiện</th>
                <th>Thời Gian / Địa Điểm</th>
                <th style={{ textAlign: 'center' }}>Số Ca</th>
                <th>Lấp Đầy Nhân Sự</th>
                <th style={{ textAlign: 'right' }}>Dự Toán Quỹ Lương</th>
                <th style={{ textAlign: 'right' }}>Đã Quyết Toán</th>
                <th style={{ textAlign: 'right' }}>Cần Chi Trả</th>
                <th style={{ textAlign: 'center' }}>Thao Tác</th>
              </tr>
            </thead>
            <tbody>
              {eventsFinancialData.slice(0, 5).map((item) => (
                <tr key={item.eventId}>
                  <td style={{ fontWeight: 700, color: '#0b1b3d' }}>{item.name}</td>
                  <td style={{ color: '#475569', maxWidth: '210px', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                    <div>{item.eventDate ? new Date(item.eventDate).toLocaleDateString('vi-VN') : 'Chưa định ngày'}</div>
                    <div style={{ fontSize: '0.73rem', color: '#94a3b8' }}>{item.venueAddress || 'Chưa cập nhật địa chỉ'}</div>
                  </td>
                  <td style={{ textAlign: 'center' }}>
                    <span className="eod-shift-pill">{item.shiftsCount} ca</span>
                  </td>
                  <td className="eod-fill-cell">
                    <div className="eod-fill-meta">
                      <span style={{ fontWeight: 600, color: '#334155' }}>
                        {item.totalConfirmed}/{item.totalRequired} người
                      </span>
                      <span style={{ fontWeight: 700, color: item.fillRate >= 100 ? '#059669' : '#2857b8' }}>
                        {item.fillRate}%
                      </span>
                    </div>
                    <div className="eod-fill-track">
                      <div
                        className={`eod-fill-bar ${item.fillRate >= 100 ? 'is-full' : 'is-partial'}`}
                        style={{ width: `${Math.min(100, Math.max(5, item.fillRate))}%` }}
                      />
                    </div>
                  </td>
                  <td className="eod-table-num" style={{ color: '#0b1b3d' }}>
                    {formatCurrency(item.estimatedBudget)} đ
                  </td>
                  <td className="eod-table-num" style={{ color: '#059669' }}>
                    {formatCurrency(item.paidAmount)} đ
                  </td>
                  <td className="eod-table-num" style={{ color: item.remainingAmount > 0 ? '#b45309' : '#64748b' }}>
                    {formatCurrency(item.remainingAmount)} đ
                  </td>
                  <td style={{ textAlign: 'center' }}>
                    <button
                      type="button"
                      className="eod-btn-detail"
                      onClick={() => onSelectEvent?.(item.event)}
                    >
                      <span>Chi tiết</span>
                      <span aria-hidden="true">&rarr;</span>
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  );
}
