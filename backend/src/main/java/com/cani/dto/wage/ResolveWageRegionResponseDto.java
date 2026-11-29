package com.cani.dto.wage;

import com.cani.entity.enums.City;
import com.cani.entity.enums.WageRegionCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResolveWageRegionResponseDto {
    private WageRegionCode regionCode;
    private String regionName;
    private String regionLabel;
    private City legacyCity;
    private String provinceName;
    private String matchedArea;
    private BigDecimal legalFloorHourly;
    private String decree;
    private boolean resolved;
}
