package com.cani.service;

import com.cani.entity.enums.City;
import com.cani.entity.enums.WageRegionCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeoWageRegionResolverTest {

    private final GeoWageRegionResolver resolver = new GeoWageRegionResolver();

    @Test
    @DisplayName("Normal - Phân giải chính xác 4 vùng toàn quốc theo địa chỉ 34 tỉnh/thành")
    void resolve_DetectsAllFourRegionsFromAddress() {
        var hanoi = resolver.resolve(null, null, "Trung tâm Hội nghị Quốc gia, Nam Từ Liêm, Hà Nội", null, null);
        assertEquals(WageRegionCode.REGION_1, hanoi.regionCode());
        assertEquals("Vùng I (Hà Nội)", hanoi.regionLabel());
        assertTrue(hanoi.resolved());

        var danang = resolver.resolve(null, null, "Cung thể thao Tiên Sơn, Hải Châu, Đà Nẵng", null, null);
        assertEquals(WageRegionCode.REGION_2, danang.regionCode());
        assertEquals("Vùng II (Đà Nẵng)", danang.regionLabel());
        assertTrue(danang.resolved());

        var namCan = resolver.resolve(null, null, "Xã Năm Căn, Tỉnh Cà Mau", null, null);
        assertEquals(WageRegionCode.REGION_3, namCan.regionCode());
        assertEquals("Vùng III (Cà Mau)", namCan.regionLabel());
        assertTrue(namCan.resolved());

        var meoVac = resolver.resolve(null, null, "Xã Mèo Vạc, Tỉnh Tuyên Quang", null, null);
        assertEquals(WageRegionCode.REGION_4, meoVac.regionCode());
        assertEquals("Vùng IV (Tuyên Quang)", meoVac.regionLabel());
        assertTrue(meoVac.resolved());
    }

    @Test
    @DisplayName("Normal - Phân tách chính xác xã/đặc khu ngoại thành Vùng II trong TP lớn Vùng I")
    void resolve_DistinguishesOuterRegion2CommunesAndSpecialZonesInTier1Cities() {
        var canGio = resolver.resolve(null, null, "Xã Cần Giờ, TP. Hồ Chí Minh", null, null);
        assertEquals(WageRegionCode.REGION_2, canGio.regionCode());
        assertEquals("Vùng II (TP. Hồ Chí Minh)", canGio.regionLabel());

        var conDao = resolver.resolve(null, null, "Đặc khu Côn Đảo, TP. Hồ Chí Minh", null, null);
        assertEquals(WageRegionCode.REGION_2, conDao.regionCode());
        assertEquals("Vùng II (TP. Hồ Chí Minh)", conDao.regionLabel());

        var huongSon = resolver.resolve(null, null, "Chùa Hương, Xã Hương Sơn, Hà Nội", null, null);
        assertEquals(WageRegionCode.REGION_2, huongSon.regionCode());
        assertEquals("Vùng II (Hà Nội)", huongSon.regionLabel());

        var catHai = resolver.resolve(null, null, "Đặc khu Cát Hải, TP. Hải Phòng", null, null);
        assertEquals(WageRegionCode.REGION_1, catHai.regionCode());
        assertEquals("Vùng I (Hải Phòng)", catHai.regionLabel());

        var bachLongVi = resolver.resolve(null, null, "Đặc khu Bạch Long Vĩ, TP. Hải Phòng", null, null);
        assertEquals(WageRegionCode.REGION_2, bachLongVi.regionCode());
        assertEquals("Vùng II (Hải Phòng)", bachLongVi.regionLabel());
    }

    @Test
    @DisplayName("Normal - Chống đụng độ tên phường/xã xuyên tỉnh & hỗ trợ địa danh sáp nhập 34 tỉnh")
    void resolve_PreventsCrossProvinceCollisionAndSupportsMergedProvinces() {
        // Phường Phú Thọ thuộc Thủ Dầu Một (TP.HCM sau sáp nhập), không bị nhận nhầm
        // sang tỉnh Phú Thọ (Vùng II/III)
        var phuThoWardInHcm = resolver.resolve(null, null, "Phường Phú Thọ, Thủ Dầu Một, TP. Hồ Chí Minh", null, null);
        assertEquals(WageRegionCode.REGION_1, phuThoWardInHcm.regionCode());
        assertEquals("TP. Hồ Chí Minh", phuThoWardInHcm.provinceName());

        // Quảng trường 26/3, phường Hà Giang 1 thuộc tỉnh Tuyên Quang (sau sáp nhập Hà
        // Giang -> Tuyên Quang) = Vùng III
        var haGiangWard = resolver.resolve(null, null, "Phường Hà Giang 1, Tỉnh Tuyên Quang", null, null);
        assertEquals(WageRegionCode.REGION_3, haGiangWard.regionCode());
        assertEquals("Tỉnh Tuyên Quang", haGiangWard.provinceName());

        // Cà Mau (trước đây TP. Cà Mau là Vùng III, theo NĐ 293/2025 phường An
        // Xuyên/TP. Cà Mau lên Vùng II)
        var caMauUrban = resolver.resolve(null, null, "Phường An Xuyên, Tỉnh Cà Mau", null, null);
        assertEquals(WageRegionCode.REGION_2, caMauUrban.regionCode());

        // Gia Nghĩa (Đắk Nông sáp nhập vào Lâm Đồng) = phường Bắc Gia Nghĩa Vùng III
        var giaNghia = resolver.resolve(null, null, "Phường Bắc Gia Nghĩa, Tỉnh Lâm Đồng", null, null);
        assertEquals(WageRegionCode.REGION_3, giaNghia.regionCode());

        // Quy Nhơn (Bình Định sáp nhập vào Gia Lai) = Vùng III
        var quyNhon = resolver.resolve(null, null, "Phường Quy Nhơn, Tỉnh Gia Lai", null, null);
        assertEquals(WageRegionCode.REGION_3, quyNhon.regionCode());

        // Địa chỉ viết tắt HCM & chống ghép sai tiền tố hành chính
        var shortHcm = resolver.resolve(null, null, "Quận 1, HCM", null, null);
        assertEquals(WageRegionCode.REGION_1, shortHcm.regionCode());

        var haiHung = resolver.resolve(null, null, "Trung tâm Sự kiện, Xã Hải Hưng, TP. Hải Phòng", null, null);
        assertEquals(WageRegionCode.REGION_2, haiHung.regionCode());
    }

    @Test
    @DisplayName("Boundary - Ưu tiên explicitRegion và tọa độ GPS trước fallback mặc định")
    void resolve_PrefersExplicitAndGpsCoordinates() {
        var explicit = resolver.resolve(WageRegionCode.REGION_3, City.TP_HCM, "Quận 1, TP.HCM", 10.77, 106.70);
        assertEquals(WageRegionCode.REGION_3, explicit.regionCode());
        assertTrue(explicit.resolved());

        var gpsDaNang = resolver.resolve(null, null, null, 16.0321, 108.2154);
        assertEquals(WageRegionCode.REGION_2, gpsDaNang.regionCode());
        assertTrue(gpsDaNang.resolved());

        var fallback = resolver.resolve(null, null, null, null, null);
        assertEquals(WageRegionCode.REGION_1, fallback.regionCode());
        assertEquals("Vùng I (TP. Hồ Chí Minh)", fallback.regionLabel());
        assertFalse(fallback.resolved());
    }

    @Test
    @DisplayName("Exhaustive - Kiểm chứng chéo toàn bộ 34 tỉnh/thành & mọi phường/xã/đặc khu trong decree-293-regions.json")
    void resolve_ExhaustiveVerificationAcrossAll34ProvincesAndAreas() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root;
        try (InputStream is = new ClassPathResource("data/decree-293-regions.json").getInputStream()) {
            root = mapper.readTree(is);
        }

        JsonNode provinces = root.get("provinces");
        assertNotNull(provinces);
        assertEquals(34, provinces.size(), "Phải đủ đúng 34 tỉnh/thành theo NĐ 293/2025/NĐ-CP");

        List<String> mismatches = new ArrayList<>();
        int areaAssertions = 0;

        for (JsonNode p : provinces) {
            String provinceName = p.get("name").asText();
            JsonNode areas = p.get("areas");
            if (areas == null || !areas.isObject())
                continue;

            for (WageRegionCode expectedRegion : List.of(
                    WageRegionCode.REGION_1,
                    WageRegionCode.REGION_2,
                    WageRegionCode.REGION_3,
                    WageRegionCode.REGION_4)) {
                JsonNode list = areas.get(expectedRegion.name());
                if (list == null || !list.isArray())
                    continue;
                for (JsonNode areaNode : list) {
                    String areaToken = areaNode.asText();
                    String address = "Phường/Xã " + areaToken + ", " + provinceName;
                    var resolved = resolver.resolve(null, null, address, null, null);
                    areaAssertions++;
                    if (!resolved.resolved() || !provinceName.equals(resolved.provinceName())) {
                        mismatches.add(
                                provinceName + " / " + areaToken + " -> wrong province=" + resolved.provinceName());
                    } else if (expectedRegion != resolved.regionCode()) {
                        mismatches.add(provinceName + " / " + areaToken + " expected=" + expectedRegion
                                + " actual=" + resolved.regionCode() + " (matchedArea=" + resolved.matchedArea() + ")");
                    }
                }
            }
        }

        assertTrue(areaAssertions > 900, "Phải kiểm tra > 900 đơn vị hành chính, thực tế: " + areaAssertions);
        assertTrue(mismatches.isEmpty(), "Phát hiện địa bàn phân giải lệch: " + String.join("; ", mismatches));
    }
}
