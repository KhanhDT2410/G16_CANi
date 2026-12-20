package com.cani.dto.wagereview;

import com.cani.entity.enums.WageReviewStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShiftWageReviewSummaryDto {
    private UUID requestId;
    private WageReviewStatus status;
    private BigDecimal pendingHourlyWage;
    private BigDecimal offeredHourlyWage;
    private BigDecimal minimumWage;
    private BigDecimal suggestedWage;
    private BigDecimal maximumRecommendedWage;
    private BigDecimal warningThreshold;
    private BigDecimal deviationRatio;
    private String explanation;
    private String reviewNote;
    private Instant requestedAt;
    private Instant reviewedAt;
}
