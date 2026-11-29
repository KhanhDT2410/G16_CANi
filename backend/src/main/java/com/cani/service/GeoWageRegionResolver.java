package com.cani.service;

import com.cani.entity.enums.City;
import com.cani.entity.enums.WageRegionCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Phân giải địa bàn sự kiện toàn quốc cho 34 tỉnh/thành theo Phụ lục Nghị định
 * 293/2025/NĐ-CP
 * (tầng Tỉnh -> Phường/Xã/Đặc khu). Dùng chung cho WageRecommendationService và
 * EoEventService.
 */
@Slf4j
@Component
public class GeoWageRegionResolver {

    public record ResolvedRegion(
            WageRegionCode regionCode,
            String regionLabel,
            City legacyCity,
            String provinceName,
            String matchedArea,
            boolean resolved) {
    }

    @Data
    private static class RegionDataset {
        private String decree;
        private List<ProvinceRule> provinces = List.of();
    }

    @Data
    private static class ProvinceRule {
        private String code;
        private String name;
        private String displayLabel;
        private String legacyCity;
        private String defaultRegion;
        private List<String> aliases = List.of();
        private Map<String, String> aliasRegionHints = Map.of();
        private Map<String, List<String>> areas = Map.of();
    }

    private static final RegionDataset DATASET = loadDataset();

    private static RegionDataset loadDataset() {
        try (InputStream is = new ClassPathResource("data/decree-293-regions.json").getInputStream()) {
            return new ObjectMapper().readValue(is, RegionDataset.class);
        } catch (Exception e) {
            log.warn("Không thể nạp data/decree-293-regions.json, dùng fallback tối giản: {}", e.getMessage());
            return new RegionDataset();
        }
    }

    public ResolvedRegion resolve(
            WageRegionCode explicitRegion,
            City legacyCity,
            String address,
            Double lat,
            Double lng) {
        if (explicitRegion != null) {
            City mappedCity = explicitRegion == WageRegionCode.REGION_2 ? City.DANANG : City.TP_HCM;
            return new ResolvedRegion(
                    explicitRegion,
                    explicitRegion.getDisplayName(),
                    mappedCity,
                    null,
                    null,
                    true);
        }

        String normAddress = JobTierClassifier.normalizeAscii(address);
        List<String> segments = splitAddressSegments(normAddress);
        ProvinceMatch provinceMatch = findProvince(normAddress, segments, lat, lng);

        if (provinceMatch != null) {
            ProvinceRule province = provinceMatch.province();
            List<String> candidateSegments = extractCandidateAreaSegments(segments, provinceMatch);
            AreaMatch areaMatch = findAreaInProvince(province, candidateSegments);
            if (areaMatch != null) {
                WageRegionCode code = areaMatch.regionCode();
                String label = buildRegionLabel(code, province.getDisplayLabel());
                return new ResolvedRegion(
                        code,
                        label,
                        parseLegacyCity(province.getLegacyCity(), code),
                        province.getName(),
                        areaMatch.areaName(),
                        true);
            }

            // Nếu khớp theo tên tỉnh cũ (alias) có gợi ý vùng riêng (VD: Quảng Nam -> Vùng
            // III, Bình Phước -> Vùng II)
            if (provinceMatch.matchedAlias() != null && province.getAliasRegionHints() != null) {
                String hinted = province.getAliasRegionHints().get(provinceMatch.matchedAlias());
                if (hinted != null) {
                    WageRegionCode code = WageRegionCode.valueOf(hinted);
                    return new ResolvedRegion(
                            code,
                            buildRegionLabel(code, province.getDisplayLabel()),
                            parseLegacyCity(province.getLegacyCity(), code),
                            province.getName(),
                            null,
                            true);
                }
            }

            WageRegionCode defaultCode = WageRegionCode.valueOf(province.getDefaultRegion());
            return new ResolvedRegion(
                    defaultCode,
                    buildRegionLabel(defaultCode, province.getDisplayLabel()),
                    parseLegacyCity(province.getLegacyCity(), defaultCode),
                    province.getName(),
                    null,
                    true);
        }

        // Fallback khi địa chỉ không chứa tên tỉnh nhưng có tọa độ GPS ở các đô thị lớn
        if (lat != null && lng != null && (lat != 0 || lng != 0)) {
            if (lat >= 20.5 && lat <= 21.45 && lng >= 105.2 && lng <= 106.1) {
                return new ResolvedRegion(WageRegionCode.REGION_1, "Vùng I (Hà Nội)", City.HANOI, "TP. Hà Nội", null,
                        true);
            }
            if (lat >= 15.8 && lat <= 16.35 && lng >= 107.8 && lng <= 108.4) {
                return new ResolvedRegion(WageRegionCode.REGION_2, "Vùng II (Đà Nẵng)", City.DANANG, "TP. Đà Nẵng",
                        null, true);
            }
            if (lat >= 10.3 && lat <= 11.2 && lng >= 106.3 && lng <= 107.15) {
                return new ResolvedRegion(WageRegionCode.REGION_1, "Vùng I (TP. Hồ Chí Minh)", City.TP_HCM,
                        "TP. Hồ Chí Minh", null, true);
            }
            if (lat >= 20.7 && lat <= 21.05 && lng >= 106.5 && lng <= 107.0) {
                return new ResolvedRegion(WageRegionCode.REGION_1, "Vùng I (Hải Phòng)", City.HANOI, "TP. Hải Phòng",
                        null, true);
            }
            if (lat >= 9.9 && lat <= 10.2 && lng >= 105.5 && lng <= 105.9) {
                return new ResolvedRegion(WageRegionCode.REGION_2, "Vùng II (Cần Thơ)", City.DANANG, "TP. Cần Thơ",
                        null, true);
            }
        }

        if (legacyCity == City.DANANG) {
            return new ResolvedRegion(WageRegionCode.REGION_2, "Vùng II (Đà Nẵng)", City.DANANG, "TP. Đà Nẵng", null,
                    true);
        }
        if (legacyCity == City.HANOI) {
            return new ResolvedRegion(WageRegionCode.REGION_1, "Vùng I (Hà Nội)", City.HANOI, "TP. Hà Nội", null, true);
        }

        return new ResolvedRegion(
                WageRegionCode.REGION_1,
                "Vùng I (TP. Hồ Chí Minh)",
                City.TP_HCM,
                null,
                null,
                false);
    }


    private record ProvinceMatch(ProvinceRule province, String matchedAlias, int matchedSegmentIndex) {
    }

    private record AreaMatch(WageRegionCode regionCode, String areaName) {
    }


    private List<String> splitAddressSegments(String normAddress) {
        if (normAddress == null || normAddress.isBlank()) {
            return List.of();
        }
        String[] parts = normAddress.split("[,;\n]+");
        List<String> segments = new ArrayList<>(parts.length);
        for (String part : parts) {
            String cleaned = part.replaceAll("[^a-z0-9]+", " ").trim();
            if (!cleaned.isEmpty()) {
                segments.add(cleaned);
            }
        }
        return segments;
    }


    private boolean isCountryOrPostalSegment(String seg) {
        if ("viet nam".equals(seg) || "vietnam".equals(seg) || "vn".equals(seg)) {
            return true;
        }
        return seg.matches("\\d{4,6}");
    }

    private ProvinceMatch findProvince(String normAddress, List<String> segments, Double lat, Double lng) {
        // 1. Địa chỉ tiếng Việt đặt Tỉnh/Thành ở phân đoạn cuối (từ phải sang trái) -> ưu tiên quét phải-sang-trái
        //    để tránh tên đường/xã trùng tên tỉnh khác (VD: "Xã Hòa Bình, Cà Mau" hay "Xã Phù Yên, Sơn La") cướp tỉnh.
        for (int i = segments.size() - 1; i >= 0; i--) {
            String seg = segments.get(i);
            if (isCountryOrPostalSegment(seg)) continue;
            ProvinceMatch segMatch = findBestProvinceInSegment(seg, i);
            if (segMatch != null) {
                return segMatch;
            }
        }

        // 2. Fallback toàn chuỗi khi địa chỉ không ngăn cách bằng dấu phẩy
        if (!normAddress.isEmpty()) {
            ProvinceMatch fullMatch = findBestProvinceInSegment(normAddress.replaceAll("[^a-z0-9]+", " ").trim(), -1);
            if (fullMatch != null) {
                return fullMatch;
            }
        }

        if (lat != null && lng != null && (lat != 0 || lng != 0)) {
            if (lat >= 20.5 && lat <= 21.45 && lng >= 105.2 && lng <= 106.1) {
                return findByCode("HN").map(p -> new ProvinceMatch(p, null, -1)).orElse(null);
            }
            if (lat >= 15.8 && lat <= 16.35 && lng >= 107.8 && lng <= 108.4) {
                return findByCode("DN").map(p -> new ProvinceMatch(p, null, -1)).orElse(null);
            }
            if (lat >= 10.3 && lat <= 11.2 && lng >= 106.3 && lng <= 107.15) {
                return findByCode("HCM").map(p -> new ProvinceMatch(p, null, -1)).orElse(null);
            }
        }
        return null;
    }

    private ProvinceMatch findBestProvinceInSegment(String cleanSegment, int segmentIndex) {
        if (cleanSegment.isEmpty()) return null;
        String padded = " " + cleanSegment + " ";
        ProvinceMatch best = null;
        int bestLen = -1;

        for (ProvinceRule province : DATASET.getProvinces()) {
            for (String alias : province.getAliases()) {
                String cleanAlias = alias.replaceAll("[^a-z0-9]+", " ").trim();
                if (cleanAlias.isEmpty()) continue;
                if (padded.contains(" " + cleanAlias + " ") && cleanAlias.length() > bestLen) {
                    bestLen = cleanAlias.length();
                    best = new ProvinceMatch(province, alias, segmentIndex);
                }
            }
        }
        return best;
    }

    private List<String> extractCandidateAreaSegments(List<String> segments, ProvinceMatch provinceMatch) {
        if (segments.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (int i = 0; i < segments.size(); i++) {
            String seg = segments.get(i);
            if (isCountryOrPostalSegment(seg)) continue;
            if (i == provinceMatch.matchedSegmentIndex() && provinceMatch.matchedAlias() != null) {
                // Loại bỏ đúng phần tên tỉnh khỏi segment tỉnh để tránh "Tỉnh Lào Cai" tự khớp thành "Phường Lào Cai"
                String cleanAlias = provinceMatch.matchedAlias().replaceAll("[^a-z0-9]+", " ").trim();
                String withoutProvince = (" " + seg + " ")
                        .replace(" " + cleanAlias + " ", " ")
                        .trim();
                String stripped = stripAdminPrefixes(withoutProvince);
                if (!stripped.isEmpty()) {
                    result.add(withoutProvince);
                }
                continue;
            }
            result.add(seg);
        }
        return result;
    }

    private Optional<ProvinceRule> findByCode(String code) {
        return DATASET.getProvinces().stream()
                .filter(p -> code.equalsIgnoreCase(p.getCode()))
                .findFirst();
    }


    private AreaMatch findAreaInProvince(ProvinceRule province, List<String> candidateSegments) {
        if (candidateSegments.isEmpty() || province.getAreas() == null || province.getAreas().isEmpty()) {
            return null;
        }

        List<String> paddedRawSegments = new ArrayList<>(candidateSegments.size());
        List<String> paddedStrippedSegments = new ArrayList<>(candidateSegments.size());
        for (String seg : candidateSegments) {
            paddedRawSegments.add(" " + seg + " ");
            String stripped = stripAdminPrefixes(seg);
            paddedStrippedSegments.add(stripped.isEmpty() ? "" : " " + stripped + " ");
        }

        AreaMatch bestMatch = null;
        int bestScore = -1;

        // Duyệt từ Vùng I -> IV theo quy tắc NĐ 293: địa bàn giao thoa/nhập mới lấy mức cao hơn
        List<WageRegionCode> orderedRegions = List.of(
                WageRegionCode.REGION_1,
                WageRegionCode.REGION_2,
                WageRegionCode.REGION_3,
                WageRegionCode.REGION_4
        );
        for (WageRegionCode regionCode : orderedRegions) {
            List<String> areaNames = province.getAreas().get(regionCode.name());
            if (areaNames == null || areaNames.isEmpty()) continue;

            List<String> sortedByLen = areaNames.stream()
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .toList();

            for (String area : sortedByLen) {
                String cleanArea = area.replaceAll("[^a-z0-9]+", " ").trim();
                if (cleanArea.isEmpty()) continue;
                String needle = " " + cleanArea + " ";
                int areaScore = -1;
                for (int s = 0; s < candidateSegments.size(); s++) {
                    String rawPadded = paddedRawSegments.get(s);
                    String strippedPadded = paddedStrippedSegments.get(s);
                    if (!rawPadded.contains(needle) && !strippedPadded.contains(needle)) {
                        continue;
                    }
                    boolean exactUnit = strippedPadded.trim().equals(cleanArea)
                            || hasAdminPrefixBefore(rawPadded, cleanArea);
                    int candidateScore = (exactUnit ? 1000 : 0) + cleanArea.length();
                    if (candidateScore > areaScore) {
                        areaScore = candidateScore;
                    }
                }
                if (areaScore > bestScore) {
                    bestScore = areaScore;
                    bestMatch = new AreaMatch(regionCode, area);
                }
            }
        }
        return bestMatch;
    }

    private boolean hasAdminPrefixBefore(String paddedSegment, String cleanArea) {
        return paddedSegment.contains(" phuong " + cleanArea + " ")
                || paddedSegment.contains(" xa " + cleanArea + " ")
                || paddedSegment.contains(" thi tran " + cleanArea + " ")
                || paddedSegment.contains(" dac khu " + cleanArea + " ")
                || paddedSegment.contains(" quan " + cleanArea + " ")
                || paddedSegment.contains(" huyen " + cleanArea + " ")
                || paddedSegment.contains(" thi xa " + cleanArea + " ")
                || paddedSegment.contains(" tp " + cleanArea + " ")
                || paddedSegment.contains(" thanh pho " + cleanArea + " ");
    }

    private String stripAdminPrefixes(String normAddress) {
        return normAddress
                .replaceAll("\\b(phuong|xa|thi tran|dac khu|quan|huyen|thi xa|thanh pho|tinh|tp)\\b", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String toTokenPadded(String text) {
        return " " + text.replaceAll("[^a-z0-9]+", " ").trim() + " ";
    }

    private String buildRegionLabel(WageRegionCode code, String displayLabel) {
        if (displayLabel == null || displayLabel.isBlank()) {
            return code.getDisplayName();
        }
        if ("TP. Hồ Chí Minh".equals(displayLabel) || "Hà Nội".equals(displayLabel) || "Đà Nẵng".equals(displayLabel)) {
            return code.getDisplayName() + " (" + displayLabel + ")";
        }
        return code.getDisplayName() + " (" + displayLabel + ")";
    }

    private City parseLegacyCity(String legacyCity, WageRegionCode regionCode) {
        if (legacyCity != null && !legacyCity.isBlank()) {
            try {
                return City.valueOf(legacyCity);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return regionCode == WageRegionCode.REGION_2 ? City.DANANG : City.TP_HCM;
    }
}
