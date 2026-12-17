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
