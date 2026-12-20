package com.cani.entity.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class WageReviewSnapshot {
    private BigDecimal offeredHourlyWage;
    private BigDecimal minimumWage;
    private BigDecimal suggestedWage;
    private BigDecimal maximumRecommendedWage;
    private BigDecimal thresholdMultiplier;
    private BigDecimal warningThreshold;
    private BigDecimal ratio;
    private String regionCode;
    private String jobTier;
    private String jobRole;
    private Instant startTime;
    private Instant endTime;
    private String location;
    private Instant calculatedAt;
}
