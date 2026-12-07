package com.cani.controller;

import com.cani.dto.response.ApiResponse;
import com.cani.dto.wage.ResolveWageRegionResponseDto;
import com.cani.dto.wage.WageRecommendationRequestDto;
import com.cani.dto.wage.WageRecommendationResponseDto;
import com.cani.entity.WageRegion;
import com.cani.repository.WageRegionRepository;
import com.cani.service.GeoWageRegionResolver;
import com.cani.service.WageRecommendationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@Slf4j
@RestController
@RequestMapping("/api/v1/wage-recommendations")
@RequiredArgsConstructor
@Tag(
        name = "Wage Recommendation",
        description = "Đề xuất mức thù lao & phân giải vùng lương theo NĐ 293/2025/NĐ-CP (UC-28)"
)
public class WageRecommendationController {

    private static final String DECREE_LABEL =
            "Nghị định 293/2025/NĐ-CP (hiệu lực từ 01/01/2026)";

    private final WageRecommendationService wageRecommendationService;
    private final GeoWageRegionResolver geoWageRegionResolver;
    private final WageRegionRepository wageRegionRepository;

    @Operation(
            summary = "Gợi ý mức thù lao ca làm",
            description = "Tính toán và khuyến nghị mức thù lao theo mô hình Region x JobTier (Bảng A) "
                    + "và tỷ trọng khung giờ thực tế."
    )
    @PreAuthorize("hasAnyRole('EVENT_ORGANIZER', 'ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<WageRecommendationResponseDto>> recommendWage(
            @Valid @RequestBody WageRecommendationRequestDto request
    ) {
        WageRecommendationResponseDto response = wageRecommendationService.recommendWage(request);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Tính toán mức thù lao khuyến nghị thành công"
                )
        );
    }

    @Operation(
            summary = "Phân giải vùng lương tối thiểu theo địa chỉ/tọa độ",
            description = "Tra cứu vùng lương (Vùng I–IV) và sàn tối thiểu giờ theo Phụ lục 34 tỉnh/thành "
                    + "của Nghị định 293/2025/NĐ-CP."
    )
    @PreAuthorize("hasAnyRole('EVENT_ORGANIZER', 'ADMIN')")
    @GetMapping("/resolve-region")
    public ResponseEntity<ApiResponse<ResolveWageRegionResponseDto>> resolveRegion(
            @RequestParam(required = false, defaultValue = "") String address,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng
    ) {
        GeoWageRegionResolver.ResolvedRegion resolved =
                geoWageRegionResolver.resolve(null, null, address, lat, lng);
        WageRegion storedRegion = wageRegionRepository.findById(resolved.regionCode()).orElse(null);

        BigDecimal floor = storedRegion != null
                ? storedRegion.getLegalFloorHourly()
                : resolved.regionCode().getDefaultStatutoryFloor();
        String regionName = storedRegion != null
                ? storedRegion.getName()
                : resolved.regionCode().getDisplayName();

        ResolveWageRegionResponseDto dto = ResolveWageRegionResponseDto.builder()
                .regionCode(resolved.regionCode())
                .regionName(regionName)
                .regionLabel(resolved.regionLabel())
                .legacyCity(resolved.legacyCity())
                .provinceName(resolved.provinceName())
                .matchedArea(resolved.matchedArea())
                .legalFloorHourly(floor)
                .decree(DECREE_LABEL)
                .resolved(resolved.resolved())
                .build();

        return ResponseEntity.ok(
                ApiResponse.ok(
                        dto,
                        "Phân giải vùng lương thành công"
                )
        );
    }
}
