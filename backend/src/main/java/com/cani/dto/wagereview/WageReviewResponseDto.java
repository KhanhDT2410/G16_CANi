package com.cani.dto.wagereview;

import com.cani.entity.enums.EventStatus;
import com.cani.entity.enums.ShiftStatus;
import com.cani.entity.enums.VerificationStatus;
import com.cani.entity.enums.WageReviewStatus;
import com.cani.entity.json.WageReviewSnapshot;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WageReviewResponseDto {
    private UUID shiftId;
    private UUID requestId;
    private WageReviewStatus status;

    // Organizer Information (Section A)
    private UUID organizerId;
    private UUID organizerUserId;
    private String organizerName;
    private String organizationName;
    private VerificationStatus organizerVerificationStatus;

    // Event Information (Section B)
    private UUID eventId;
    private String eventName;
    private String eventDescription;
    private String eventLocation;
    private LocalDate eventDate;
    private EventStatus eventStatus;

    // Shift Information (Section C)
    private String jobTitle;
    private String jobDescription;
    private Instant startTime;
    private Instant endTime;
    private Integer requiredWorkers;
    private BigDecimal currentHourlyWage;
    private BigDecimal pendingHourlyWage;
    private BigDecimal allowance;
    private BigDecimal estimatedCost;
    private ShiftStatus shiftStatus;

    // Wage Comparison (Section D - from Snapshot)
    private BigDecimal offeredHourlyWage;
    private BigDecimal minimumWage;
    private BigDecimal suggestedWage;
    private BigDecimal maximumRecommendedWage;
    private BigDecimal warningThreshold;
    private BigDecimal thresholdMultiplier;
    private BigDecimal deviationRatio;
    private String regionCode;
    private String jobTier;
    private WageReviewSnapshot snapshot;

    // Organizer Explanation (Section E)
    private String explanation;
    private UUID requestedBy;
    private Instant submittedAt;

    // Admin Decision (Section F)
    private UUID reviewedBy;
    private String reviewerName;
    private Instant reviewedAt;
    private String reviewNote;
}
