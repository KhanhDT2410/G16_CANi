import { useState, useEffect, useCallback } from 'react';
import { adminDashboardApi } from '../api/adminDashboardApi';
import { revenueApi } from '../../revenue-dashboard/api/revenueApi';
import { userManagementApi } from '../../admin-users';
import { showToast } from '../../../components/common/Toast';

const DEFAULT_REVENUE_METRICS = {
  totalPackageRevenue: 0,
  totalPackageSales: 0,
  totalPaymentVolume: 0,
  totalPaymentTransactions: 0,
  combinedVolume: 0,
  growthRate: 0,
};

/**
 * Hook quản lý trạng thái và dữ liệu thực tế cho Admin Dashboard (UC-86).
 * 100% dữ liệu truy vấn trực tiếp từ cơ sở dữ liệu qua REST API, không dùng mock fallback.
 */
export const useAdminDashboard = () => {
  const [metrics, setMetrics] = useState(null);
  const [activities, setActivities] = useState([]);
  const [activityPage, setActivityPage] = useState(0);
  const [activityTotalPages, setActivityTotalPages] = useState(0);
  const [activityTotalElements, setActivityTotalElements] = useState(0);
  const [activitiesLoading, setActivitiesLoading] = useState(false);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState(null);

  const enrichActivities = useCallback(async (rawList) => {
    const list = rawList || [];
    const missingUserIds = [
      ...new Set(
        list
          .filter((a) => a.entityType === 'USER' && !a.targetEntityName && a.entityId)
          .map((a) => a.entityId)
      ),
    ];
    if (missingUserIds.length === 0) return list;

    try {
      const userResults = await Promise.allSettled(
        missingUserIds.map((id) => userManagementApi.getUserById(id))
      );
      const userMap = {};
      missingUserIds.forEach((id, idx) => {
        const res = userResults[idx];
        if (res.status === 'fulfilled' && res.value) {
          userMap[id] = res.value;
        }
      });

      return list.map((a) => {
        if (a.entityType === 'USER' && !a.targetEntityName && a.entityId && userMap[a.entityId]) {
          return {
            ...a,
            targetEntityName: userMap[a.entityId].fullName,
            targetEntityEmail: userMap[a.entityId].email,
          };
        }
        return a;
      });
    } catch (lookupErr) {
      console.warn('Không thể tra cứu thông tin tên người dùng cho log:', lookupErr);
      return list;
    }
  }, []);

  const loadActivitiesPage = useCallback(
    async (targetPage = 0) => {
      setActivitiesLoading(true);
      try {
        const pageData = await adminDashboardApi.getActivities({ page: targetPage, size: 10 });
        const enriched = await enrichActivities(pageData?.content || []);
        setActivities(enriched);
        setActivityPage(pageData?.pageNumber ?? targetPage);
        setActivityTotalPages(pageData?.totalPages ?? 0);
        setActivityTotalElements(pageData?.totalElements ?? enriched.length);
      } catch (err) {
        showToast(err.response?.data?.message || err.message || 'Không thể tải nhật ký quản trị.', 'error');
      } finally {
        setActivitiesLoading(false);
      }
    },
    [enrichActivities]
  );

  const loadData = useCallback(
    async (isRefresh = false, targetPage = 0) => {
      if (isRefresh) {
        setRefreshing(true);
      } else {
        setLoading(true);
      }
      setError(null);

      try {
        // Gọi song song 3 API: chỉ số vận hành, nhật ký quản trị phân trang (10/trang) và tổng quan doanh thu
        const [metricsData, activitiesPageData, revenueData] = await Promise.all([
          adminDashboardApi.getMetrics(),
          adminDashboardApi.getActivities({ page: targetPage, size: 10 }),
          revenueApi.getRevenueSummary().catch((err) => {
            console.warn('Chưa có số liệu doanh thu từ API:', err?.response?.status || err.message);
            return null;
          }),
        ]);

        if (metricsData) {
          // Gắn số liệu doanh thu kỳ hiện tại vào object metrics
          if (revenueData?.currentPeriod) {
            metricsData.revenue = {
              totalPackageRevenue: revenueData.currentPeriod.totalPackageRevenue ?? 0,
              totalPackageSales: revenueData.currentPeriod.totalPackageSales ?? 0,
              totalPaymentVolume: revenueData.currentPeriod.totalPaymentVolume ?? 0,
              totalPaymentTransactions: revenueData.currentPeriod.totalPaymentTransactions ?? 0,
              combinedVolume: revenueData.currentPeriod.combinedVolume ?? 0,
              growthRate: revenueData.growth?.packageRevenueGrowthRate ?? 0,
            };
          } else {
            metricsData.revenue = DEFAULT_REVENUE_METRICS;
          }

          const enrichedActivities = await enrichActivities(activitiesPageData?.content || []);

          setMetrics(metricsData);
          setActivities(enrichedActivities);
          setActivityPage(activitiesPageData?.pageNumber ?? targetPage);
          setActivityTotalPages(activitiesPageData?.totalPages ?? 0);
          setActivityTotalElements(activitiesPageData?.totalElements ?? enrichedActivities.length);
          if (isRefresh) {
            showToast('Đã làm mới dữ liệu Bảng điều khiển!', 'success');
          }
        } else {
          throw new Error('Không nhận được dữ liệu hợp lệ từ máy chủ');
        }
      } catch (err) {
        const errorMsg = err.response?.data?.message || err.message || 'Lỗi khi tải dữ liệu Bảng điều khiển';
        console.error('Lỗi tải dữ liệu Bảng điều khiển:', err);
        setError(errorMsg);
        setMetrics(null);
        setActivities([]);
        if (isRefresh) {
          showToast(errorMsg, 'error');
        }
      } finally {
        setLoading(false);
        setRefreshing(false);
      }
    },
    [enrichActivities]
  );

  useEffect(() => {
    loadData(false, 0);
  }, [loadData]);

  const handleRefresh = () => {
    loadData(true, activityPage);
  };

  return {
    metrics,
    activities,
    activityPage,
    activityTotalPages,
    activityTotalElements,
    activitiesLoading,
    onActivityPageChange: loadActivitiesPage,
    loading,
    refreshing,
    error,
    refresh: handleRefresh,
  };
};
