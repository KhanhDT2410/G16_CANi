export function isSubscriptionExpired(subscription, now = Date.now()) {
  if (!subscription?.subscriptionId) return false;
  if (subscription.status === 'EXPIRED' || subscription.isExpired || subscription.expired) {
    return true;
  }
  const expiresAt = Date.parse(subscription.expiresAt || subscription.endDate);
  return Number.isFinite(expiresAt) && expiresAt <= now;
}

export function isSubscriptionActive(subscription, now = Date.now()) {
  return Boolean(subscription?.subscriptionId) &&
    subscription.status === 'ACTIVE' &&
    !isSubscriptionExpired(subscription, now);
}

export function getFreeTrialNote(current, history, now = Date.now()) {
  const subscriptions = [current, ...history].filter((item) => item?.subscriptionId);
  const active = subscriptions.filter((item) => isSubscriptionActive(item, now));
  const hasPaidPlan = active.some(({ planType }) =>
    planType && planType !== 'FREE_TRIAL' && planType !== 'INVITE_ONLY'
  );
  if (hasPaidPlan) return 'Gói trả phí đang còn hiệu lực';

  const activeTrial = active.find((item) => item.planType === 'FREE_TRIAL');
  if (activeTrial) {
    return activeTrial.remainingEvents > 0
      ? 'Đang sử dụng gói dùng thử'
      : 'Đã sử dụng hết lượt trải nghiệm';
  }

  return subscriptions.some((item) => item.planType === 'FREE_TRIAL')
    ? 'Đã kích hoạt gói dùng thử trước đây'
    : null;
}

const POOLED_SUFFIX_REGEX = /\s*\(\d+\s*gói\s*cộng\s*dồn\)/gi;

export function formatSubscriptionPlanDisplay(subscription, history = [], now = Date.now()) {
  const rawName = String(subscription?.planName || '').trim();
  const isPooledByName = POOLED_SUFFIX_REGEX.test(rawName);
  const activeCount = Array.isArray(history)
    ? history.filter((item) => isSubscriptionActive(item, now)).length
    : 0;
  const isPooled = isPooledByName || activeCount > 1;

  if (isPooled) {
    return 'Gói tuyển dụng tổng hợp';
  }

  const withoutPoolSuffix = rawName.replace(POOLED_SUFFIX_REGEX, '').trim();
  if (!withoutPoolSuffix) {
    return 'Chưa có gói dịch vụ';
  }
  return withoutPoolSuffix.replace(/\s*\([^)]*\)\s*/g, ' ').replace(/\s{2,}/g, ' ').trim();
}
