import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  detectRegionFromAddress,
  resolveWageRegionInfo,
  validateShiftWageAgainstFloor,
} from '../src/pages/eo/utils/shiftValidation.js';

describe('Wage Region Resolution & Floor Validation (34 provinces NĐ 293/2025)', () => {
  it('Sử dụng kết quả API backend (apiResolvedRegion) làm chuẩn cho xã ngoại thành & tỉnh sáp nhập', () => {
    const canGioApi = {
      regionCode: 'REGION_2',
      regionLabel: 'Vùng II (TP. Hồ Chí Minh)',
      legalFloorHourly: 22700,
      matchedArea: 'can gio',
      resolved: true,
    };

    const info = resolveWageRegionInfo('Xã Cần Giờ, TP. Hồ Chí Minh', null, null, true, canGioApi);
    assert.equal(info.regionCode, 'REGION_2');
    assert.equal(info.wage, 22700);
    assert.equal(info.matchedArea, 'can gio');

    const valid23k = validateShiftWageAgainstFloor({
      hourlyWage: 23000,
      resolvedRegion: canGioApi,
      venueAddress: 'Xã Cần Giờ, TP. Hồ Chí Minh',
    });
    assert.equal(valid23k.isValid, true);

    const invalid22k = validateShiftWageAgainstFloor({
      hourlyWage: 22000,
      resolvedRegion: canGioApi,
      venueAddress: 'Xã Cần Giờ, TP. Hồ Chí Minh',
    });
    assert.equal(invalid22k.isValid, false);
    assert.match(invalid22k.error, /22\.700/);
  });

  it('Không chặn nhầm xã ngoại thành Vùng II/III khi offline hoặc API đang debounce', () => {
    // Trước khi apiResolvedRegion về tới nơi, client thấy "TP. Hồ Chí Minh" nhưng biết minPossibleWage = 22.700
    const checkCanGioOffline = validateShiftWageAgainstFloor({
      hourlyWage: 23000,
      resolvedRegion: null,
      benchmark: null,
      venueAddress: 'Xã Cần Giờ, TP. Hồ Chí Minh',
    });
    assert.equal(checkCanGioOffline.isValid, true);

    // Nhưng vẫn chặn nếu dưới sàn thấp nhất của TP.HCM (22.700)
    const checkBelow22700 = validateShiftWageAgainstFloor({
      hourlyWage: 22000,
      resolvedRegion: null,
      benchmark: null,
      venueAddress: 'Xã Cần Giờ, TP. Hồ Chí Minh',
    });
    assert.equal(checkBelow22700.isValid, false);
  });

  it('Hỗ trợ fallback tỉnh cũ (63 tỉnh) & không chặn nhầm Vùng II/III/IV khi hook không có venueAddress', () => {
    const haGiang = detectRegionFromAddress('Xã Mèo Vạc, Tỉnh Hà Giang');
    assert.equal(haGiang.resolved, true);
    assert.equal(haGiang.regionCode, 'REGION_4');
    assert.equal(haGiang.wage, 17800);

    const shortHcm = detectRegionFromAddress('Quận 1, HCM');
    assert.equal(shortHcm.resolved, true);
    assert.equal(shortHcm.regionCode, 'REGION_1');

    // Khi useShifts.js chỉ có hourlyWage (không truyền venueAddress/city), client không ép Vùng I 25.500 làm kẹt ca Vùng IV 18.000
    const genericHookCheck = validateShiftWageAgainstFloor({ hourlyWage: 18000 });
    assert.equal(genericHookCheck.isValid, true);

    const belowNationalFloor = validateShiftWageAgainstFloor({ hourlyWage: 17000 });
    assert.equal(belowNationalFloor.isValid, false);
  });
});
