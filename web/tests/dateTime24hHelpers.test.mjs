import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  HOURS_24,
  MINUTES_5_STEP,
  MINUTES_60,
  buildDateTime24hValue,
  extractDateOnly,
  parseDateTime24hParts,
} from '../src/components/common/dateTime24hHelpers.js';

describe('DateTime24hInput helpers', () => {
  it('cung cấp đủ 24 giờ (00..23), 60 phút và lưới bước 5 phút', () => {
    assert.equal(HOURS_24.length, 24);
    assert.equal(HOURS_24[0], '00');
    assert.equal(HOURS_24[23], '23');
    assert.equal(MINUTES_60.length, 60);
    assert.equal(MINUTES_60[0], '00');
    assert.equal(MINUTES_60[59], '59');
    assert.deepEqual(MINUTES_5_STEP, ['00', '05', '10', '15', '20', '25', '30', '35', '40', '45', '50', '55']);
  });

  it('tách và ghép chuẩn định dạng 24h YYYY-MM-DDTHH:mm', () => {
    const parts = parseDateTime24hParts('2026-12-16T23:20');
    assert.deepEqual(parts, { datePart: '2026-12-16', hour: '23', minute: '20' });
    assert.equal(buildDateTime24hValue(parts.datePart, parts.hour, parts.minute), '2026-12-16T23:20');
  });

  it('xử lý chuỗi rỗng và trích xuất min/max datePart chính xác', () => {
    assert.deepEqual(parseDateTime24hParts(''), { datePart: '', hour: '08', minute: '00' });
    assert.equal(buildDateTime24hValue('', '23', '20'), '');
    assert.equal(extractDateOnly('2026-12-16T23:20'), '2026-12-16');
    assert.equal(extractDateOnly(''), undefined);
  });
});
