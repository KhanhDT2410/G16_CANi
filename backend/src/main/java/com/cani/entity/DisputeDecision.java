package com.cani.entity;

import com.cani.entity.enums.DisputeDecisionLevel;
import com.cani.entity.enums.DisputeOutcome;
import com.cani.entity.enums.PaymentStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Lịch sử phán quyết tranh chấp (append-only, không ghi đè quyết định Level-1 khi Admin xét Level-2).
 */
@Entity
@Table(name = "dispute_decisions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DisputeDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID decisionId;

    @Column(name = "dispute_id", nullable = false)
    private UUID disputeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision_level", nullable = false, length = 20)
    private DisputeDecisionLevel decisionLevel;

    @Column(name = "decided_by", nullable = false)
    private UUID decidedBy;

    @Column(name = "decider_role", nullable = false, length = 30)
    private String deciderRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 30)
    private DisputeOutcome outcome;

    /**
     * Kết quả hiệu lực thực tế sau khi phân giải UPHOLD (chỉ nhận EO_FAULT, WORKER_FAULT, PARTIAL, UNVERIFIED).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "effective_outcome", nullable = false, length = 30)
    private DisputeOutcome effectiveOutcome;

    @Column(name = "adjusted_amount", precision = 15, scale = 2)
    private BigDecimal adjustedAmount;

    @Column(name = "rationale", nullable = false, columnDefinition = "TEXT")
    private String rationale;

    @Column(name = "penalty_waiver_reason", length = 500)
    private String penaltyWaiverReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status_before", length = 40)
    private PaymentStatus paymentStatusBefore;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status_after", length = 40)
    private PaymentStatus paymentStatusAfter;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;
}
