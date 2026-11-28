export { resolveAssetUrl } from '../../../utils/assetUrl.js';

/**
 * Tạo URL VietQR Napas 247 chuẩn từ thông tin tài khoản của Worker.
 */
export function buildWorkerVietQrUrl(item, overrideAmount) {
  const bankCode = item?.bankCode ? String(item.bankCode).trim().toUpperCase() : '';
  const accountNumber = item?.bankAccountNumber
    ? String(item.bankAccountNumber).replace(/\s+/g, '')
    : '';
  const accountName = (item?.bankAccountName || item?.workerName || '').trim().toUpperCase();
  const amount = Number(overrideAmount ?? item?.declaredAmount ?? item?.agreedWage ?? item?.agreedAmount ?? 0);

  if (item?.vietQrUrl && overrideAmount == null) {
    return item.vietQrUrl;
  }
  if (item?.workerVietQrUrl && overrideAmount == null) {
    return item.workerVietQrUrl;
  }
  if (!bankCode || !accountNumber) {
    return item?.vietQrUrl || item?.workerVietQrUrl || '';
  }

  const params = [];
  if (Number.isFinite(amount) && amount > 0) {
    params.push(`amount=${Math.round(amount)}`);
  }
  if (accountName) {
    params.push(`accountName=${encodeURIComponent(accountName)}`);
  }
  return `https://img.vietqr.io/image/${bankCode}-${accountNumber}-compact2.png${params.length ? '?' + params.join('&') : ''}`;
}
