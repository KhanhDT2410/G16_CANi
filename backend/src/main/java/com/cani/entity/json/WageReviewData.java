package com.cani.entity.json;

import com.cani.entity.enums.WageReviewStatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
@JsonIgnoreProperties(ignoreUnknown = true)
public class WageReviewData {

    @Builder.Default
    private Integer schemaVersion = 1;

    private UUID requestId;

    private WageReviewStatus status;

    private UUID requestedBy;

    private Instant requestedAt;

    private String explanation;

    /**
     * Proposed hourly wage when modifying an already ACTIVE shift;
     * keeps shifts.hourly_wage untouched until Admin approves.
     */
    private BigDecimal pendingHourlyWage;

    private WageReviewSnapshot snapshot;

    private UUID reviewedBy;

    private Instant reviewedAt;

    private String reviewNote;
}
