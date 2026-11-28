import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { API_BASE_URL, resolveApiBaseUrl } from '../src/config/env.js';
import { resolveAssetUrl } from '../src/utils/assetUrl.js';
import { resolveAssetUrl as resolveShiftAssetUrl } from '../src/features/admin-shifts/utils/shiftModalHelpers.js';
import { resolveAssetUrl as resolveTicketAssetUrl } from '../src/features/support-tickets/utils/resolveAssetUrl.js';
import { resolveAssetUrl as resolveEoAssetUrl } from '../src/pages/eo/utils/resolveAssetUrl.js';

describe('resolveApiBaseUrl', () => {
  it('ném lỗi khi production thiếu VITE_API_BASE_URL', () => {
    assert.throws(
      () => resolveApiBaseUrl({ rawUrl: '', isProd: true }),
      /Thiếu biến môi trường VITE_API_BASE_URL cho bản dựng production\./
    );
    assert.throws(
      () => resolveApiBaseUrl({ rawUrl: '   ', isProd: true }),
      /Thiếu biến môi trường VITE_API_BASE_URL cho bản dựng production\./
    );
  });

  it('ném lỗi khi production trỏ về localhost hoặc 127.0.0.1', () => {
    assert.throws(
      () => resolveApiBaseUrl({ rawUrl: 'http://localhost:8080', isProd: true }),
      /VITE_API_BASE_URL ở môi trường production không được trỏ về localhost\./
    );
    assert.throws(
      () => resolveApiBaseUrl({ rawUrl: 'http://127.0.0.1:8080/', isProd: true }),
      /VITE_API_BASE_URL ở môi trường production không được trỏ về localhost\./
    );
  });

  it('trim và bỏ dấu / cuối ở production URL hợp lệ', () => {
    assert.equal(
      resolveApiBaseUrl({ rawUrl: '  https://api.cani.vn/  ', isProd: true }),
      'https://api.cani.vn'
    );
  });

  it('fallback về http://localhost:8080 khi ở dev/test và rawUrl rỗng', () => {
    assert.equal(resolveApiBaseUrl({ rawUrl: '', isProd: false }), 'http://localhost:8080');
    assert.equal(API_BASE_URL, 'http://localhost:8080');
  });
});

describe('resolveAssetUrl', () => {
  it('xử lý đường dẫn tương đối /api/...', () => {
    assert.equal(
      resolveAssetUrl('/api/v1/x', 'https://api.cani.vn/'),
      'https://api.cani.vn/api/v1/x'
    );
  });

  it('xử lý đường dẫn tương đối không bắt đầu bằng /api/', () => {
    assert.equal(
      resolveAssetUrl('uploads/y.png', 'https://api.cani.vn'),
      'https://api.cani.vn/uploads/y.png'
    );
    assert.equal(
      resolveAssetUrl('/uploads/y.png', 'https://api.cani.vn'),
      'https://api.cani.vn/uploads/y.png'
    );
  });

  it('giữ nguyên URL tuyệt đối, blob URI và data URI', () => {
    assert.equal(
      resolveAssetUrl('https://cdn.cani.vn/a.png', 'https://api.cani.vn'),
      'https://cdn.cani.vn/a.png'
    );
    assert.equal(
      resolveAssetUrl('data:image/png;base64,AAA', 'https://api.cani.vn'),
      'data:image/png;base64,AAA'
    );
    assert.equal(
      resolveAssetUrl('blob:https://cani.vn/123', 'https://api.cani.vn'),
      'blob:https://cani.vn/123'
    );
  });

  it('trả về chuỗi rỗng với giá trị trống và re-export thống nhất', () => {
    assert.equal(resolveAssetUrl(''), '');
    assert.equal(resolveAssetUrl(null), '');
    assert.equal(resolveShiftAssetUrl, resolveAssetUrl);
    assert.equal(resolveTicketAssetUrl, resolveAssetUrl);
    assert.equal(resolveEoAssetUrl, resolveAssetUrl);
  });
});
