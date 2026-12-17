import { useState, useEffect, useCallback } from 'react';
import { adminDashboardApi } from '../../../features/admin-dashboard/api/adminDashboardApi';
import { supportTicketApi } from '../../../features/support-tickets/api/supportTicketApi';
import { disputeApi } from '../../../features/disputes/api/disputeApi';
import { rsAppealApi } from '../../../features/rs-appeals/api/rsAppealApi';
import { hasDisputeUnread } from '../../../features/disputes/types/dispute.constants';

const INITIAL_COUNTS = {
  pendingVerifications: 0,
  pendingRsAppeals: 0,
  openTickets: 0,
  slaRiskTickets: 0,
  actionableDisputes: 0,
};

/**
 * Hook tổng hợp số lượng việc cần xử lý / thông báo mới cho các mục trên AdminSidebar.
 * Polling định kỳ mỗi 25s và tự làm mới khi có tương tác.
 */
export function useAdminSidebarAlerts({ isAdmin = true } = {}) {
  const [counts, setCounts] = useState(INITIAL_COUNTS);

  const fetchAlerts = useCallback(async () => {
    const [metricsRes, ticketQueueRes, disputeQueueRes, rsAppealsRes] = await Promise.allSettled([
      isAdmin ? Promise.resolve().then(() => adminDashboardApi.getMetrics()) : Promise.resolve(null),
      Promise.resolve().then(() => supportTicketApi.getQueue()),
      Promise.resolve().then(() => disputeApi.getDisputeQueue()),
      Promise.resolve().then(() => rsAppealApi.getAdminAppeals({ status: 'SUBMITTED', page: 0, size: 1 })),
    ]);

    const pendingVerifications =
      isAdmin && metricsRes.status === 'fulfilled'
        ? Number(metricsRes.value?.verifications?.totalPendingCount || 0)
        : 0;

    const ticketQueue =
      ticketQueueRes.status === 'fulfilled' && Array.isArray(ticketQueueRes.value)
        ? ticketQueueRes.value
        : [];
    const openTickets = ticketQueue.filter((t) => t.status === 'OPEN').length;
    const slaRiskTickets = ticketQueue.filter((t) => Boolean(t.slaAtRisk)).length;

    const disputeQueue =
      disputeQueueRes.status === 'fulfilled' && Array.isArray(disputeQueueRes.value)
        ? disputeQueueRes.value
        : [];
    const actionableDisputes = disputeQueue.filter(
      (d) =>
        d.status === 'OPEN' ||
        (isAdmin && d.status === 'ESCALATED') ||
        hasDisputeUnread(d, true)
    ).length;

    const pendingRsAppeals =
      rsAppealsRes.status === 'fulfilled'
        ? Number(rsAppealsRes.value?.totalElements || 0)
        : 0;

    setCounts({
      pendingVerifications,
      pendingRsAppeals,
      openTickets,
      slaRiskTickets,
      actionableDisputes,
    });
  }, [isAdmin]);

  useEffect(() => {
    fetchAlerts();
    const intervalId = setInterval(fetchAlerts, 25000);

    const handleRefresh = () => fetchAlerts();
    window.addEventListener('cani_staff_chat_refresh', handleRefresh);
    window.addEventListener('cani_appeal_reviewed', handleRefresh);
    window.addEventListener('cani_appeal_submitted', handleRefresh);

    return () => {
      clearInterval(intervalId);
      window.removeEventListener('cani_staff_chat_refresh', handleRefresh);
      window.removeEventListener('cani_appeal_reviewed', handleRefresh);
      window.removeEventListener('cani_appeal_submitted', handleRefresh);
    };
  }, [fetchAlerts]);

  return counts;
}

export default useAdminSidebarAlerts;
