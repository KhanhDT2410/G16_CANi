package com.cani.dto.dispute;

import com.cani.entity.enums.DisputeDecisionLevel;
import com.cani.entity.enums.DisputeEvidenceType;
import com.cani.entity.enums.DisputeOutcome;
import com.cani.entity.enums.DisputeStatus;
import com.cani.entity.enums.DisputeType;
import com.cani.entity.enums.PaymentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Chi tiết một tranh chấp (SRS UC-97/104) — trả về cho hai bên liên quan, CC và Admin.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DisputeDetailResponseDto {

    private UUID id;
    private UUID assignmentId;
    private UUID complainantId;
    private UUID respondentId;
    private UUID assignedTo;
    private String assignedToName;
    private String complainantName;
    private String complainantRole;
    private String complainantPhone;
    private String respondentName;
    private String respondentRole;
    private String respondentPhone;
    private String eventName;
    private String jobType;
    private Instant shiftStartTime;
    private Instant shiftEndTime;
    private String shiftLocation;
    private DisputeType type;
    private String title;
    private String description;
    private DisputeStatus status;
    private DisputeOutcome outcome;
    private Instant slaDeadline;
    private String resolution;
    private String decisionRationale;
    private String escalationReason;
    private Instant escalatedAt;
    private String finalDecisionRationale;
    private DisputeOutcome finalOutcome;
    private BigDecimal adjustedAmount;
    private Instant finalDecidedAt;
    private Boolean rsPenaltyApplied;
    private Long eoStrikeCount90d;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant resolvedAt;

    private Integer unreadCount;
    private Integer workerUnreadCount;
    private Integer eoUnreadCount;
    private String lastMessageSenderParty;
    private Instant lastMessageAt;

    private List<EvidenceDto> evidences;
    private List<ShiftProofDto> shiftProofs;
    private List<DecisionDto> decisions;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DecisionDto {
        private UUID id;
        private DisputeDecisionLevel decisionLevel;
        private UUID decidedBy;
        private String decidedByName;
        private String deciderRole;
        private DisputeOutcome outcome;
        private DisputeOutcome effectiveOutcome;
        private BigDecimal adjustedAmount;
        private String rationale;
        private String penaltyWaiverReason;
        private PaymentStatus paymentStatusBefore;
        private PaymentStatus paymentStatusAfter;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EvidenceDto {
        private UUID id;
        private UUID party;
        private DisputeEvidenceType fileType;
        private String fileUrl;
        private String label;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShiftProofDto {
        private String id;
        private String source;
        private String sourceLabel;
        private UUID submittedById;
        private String submittedByName;
        private String submittedByRole;
        private String fileUrl;
        private String title;
        private String note;
        private Instant submittedAt;
    }
}
