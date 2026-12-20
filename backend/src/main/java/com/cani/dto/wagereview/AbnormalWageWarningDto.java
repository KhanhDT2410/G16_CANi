package com.cani.dto.wagereview;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AbnormalWageWarningDto {
    private String code;
    private BigDecimal offeredWage;
    private BigDecimal minimumWage;
    private BigDecimal suggestedWage;
    private BigDecimal maximumRecommendedWage;
    private BigDecimal threshold;
    private BigDecimal multiplier;
    private BigDecimal ratio;
    private String regionCode;
    private String jobTier;
    private String jobRole;
    private List<BulkShiftWarningItem> abnormalShifts;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BulkShiftWarningItem {
        private Integer slotIndex;
        private Instant startTime;
        private Instant endTime;
        private BigDecimal offeredWage;
        private BigDecimal minimumWage;
        private BigDecimal suggestedWage;
        private BigDecimal maximumRecommendedWage;
        private BigDecimal threshold;
        private BigDecimal multiplier;
        private BigDecimal ratio;
    }
}
